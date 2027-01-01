package io.github.kashyapdevansh.swapnaut.track

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import io.github.kashyapdevansh.swapnaut.core.CameraAngle
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** The back camera, into a texture. Opened again by itself when another app gives it back. */
class RoomCamera(private val context: Context, private val onState: (State) -> Unit) {
    enum class State { RUNNING, NONE, BUSY, BLOCKED, FAILED }

    private val manager = context.getSystemService(CameraManager::class.java)
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var on = false
    // Below: only touched on the camera's thread
    private var device: CameraDevice? = null
    private var target: Surface? = null
    private var hands: Surface? = null
    private var opening = false
    /** Cameras we left and that aren't quite closed yet: before that none is opened. current: the one that's open, or being opened. */
    private var late = 0; private var current: Opened? = null; private var free = false
    private var texture: SurfaceTexture? = null
    /** Says where the phone is in the room; null: nobody does. The camera is shared with it, and it then gives the small pictures for the hands. */
    @Volatile var track: RoomTrack? = null; private set
    @Volatile private var wanted = false; private var refused = false
    /** This phone can't give the hands a picture of their own beside the tracking: they get the tracking's. */
    private var tight = false; private var came: () -> Long = { 1 }
    private fun tighter(why: String) { Log.w(TAG, "Hands: the tracking's picture ($why)"); tight = true; again() }
    fun walks(on: Boolean) { if (on == wanted) return; wanted = on; handler?.post { if (on != (track != null)) again() } }
    /** Closed and opened anew, with or without it. */
    private fun again() { leave(); handler?.post { choice?.id?.let(::open) } }
    /** It says it runs, but no picture comes. */
    fun retry() { handler?.post { if (target != null && late == 0) { Log.w(TAG, "No pictures: opened anew"); again() } } }
    private fun leave(then: () -> Unit = {}) {
        val d = device; val o = current; val t = track; val was = opening; track = null; device = null; opening = false; current = null
        // (still being opened: it says so later, and is closed then)
        if (o != null && (was || d != null)) { late++; o.gone = true; if (d != null) return o.shut(d, then) } else if (t != null) { t.end(); t.close() }
        then()
    }
    /** It doesn't work on this phone: on without it. */
    private fun without(why: String) { Log.w(TAG, "Tracking off: $why"); refused = true; again() }
    /** How sharp the picture is: 0 as usual, 1 sharper, 2 4K. */
    @Volatile private var level = 0
    fun sharp(n: Int) {
        if (n == level) return
        level = n
        // On from the camera that is open, with pictures of the other size
        handler?.post { resize(); if (track != null) return@post again(); val d = device; val to = target; if (d != null && to != null) try { session(d, to) } catch (e: CameraAccessException) { failed(e) } catch (e: IllegalStateException) { failed(e) } }
    }
    private fun resize() { val s = choice?.sizes?.get(level) ?: return; texture?.setDefaultBufferSize(s.width, s.height); Log.i(TAG, "Room picture ${s.width} x ${s.height}") }

    /** The camera to use, its picture's size and its angle. Null: this phone has no back camera. */
    class Choice(val id: String, val sizes: List<Size>, val small: Size, val angle: CameraAngle, val orientation: Int) { fun fromEyes() = Choice(id, sizes, small, angle.fromEyes(), orientation) }
    val choice: Choice? by lazy { try { choose() } catch (e: CameraAccessException) { Log.w(TAG, "No camera list", e); null } }

    /** From the time stamped on a picture to when its middle was taken: rows are taken one after the other. */
    @Volatile var toMiddle = 15_000_000L; private set

    private fun choose(): Choice? {
        for (id in manager.cameraIdList) {
            val c = manager.getCameraCharacteristics(id)
            if (c[CameraCharacteristics.LENS_FACING] != CameraMetadata.LENS_FACING_BACK) continue
            val sizes = c[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]?.getOutputSizes(SurfaceTexture::class.java) ?: continue
            // The sensor's whole height (4:3): most room. About 1440 x 1080 as usual: not hot. Then those to choose in the settings, up to 4K.
            val whole = sizes.filter { it.width * 3 == it.height * 4 }.ifEmpty { sizes.toList() }
            val size = whole.minByOrNull { abs(it.height - 1080) } ?: continue
            val same = whole.filter { it.width * size.height == it.height * size.width && it.width <= 3840 }.ifEmpty { listOf(size) }
            val all = listOf(size, same.minBy { abs(it.height - 1920) }, same.minBy { abs(it.height - 2880) })
            // For the hand model: the same view, small
            val shape = size.width.toDouble() / size.height
            val small = c[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]?.getOutputSizes(ImageFormat.YUV_420_888)?.filter { abs(it.width.toDouble() / it.height - shape) < 0.02 && it.width % 2 == 0 }?.minByOrNull { abs(it.height - 480) } ?: size
            return Choice(id, all, small, angle(c, size), c[CameraCharacteristics.SENSOR_ORIENTATION] ?: 90)
        }
        return null
    }

    private fun angle(c: CameraCharacteristics, size: Size): CameraAngle {
        val px = c[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE]!!
        val w = px.width().toDouble(); val h = px.height().toDouble()
        val shape = size.width.toDouble() / size.height; val turned = c[CameraCharacteristics.SENSOR_ORIENTATION] ?: 90
        val k = c[CameraCharacteristics.LENS_INTRINSIC_CALIBRATION]
        if (k != null && k.size >= 4 && k[0] > w / 4 && k[1] > w / 4 && abs(k[2] / w - 0.5) < 0.1 && abs(k[3] / h - 0.5) < 0.1)
            return CameraAngle.of(k[0].toDouble(), k[1].toDouble(), k[2].toDouble(), k[3].toDouble(), w, h, turned, shape)
        val mm = c[CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE]; val f = c[CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.firstOrNull()
        val fx = if (mm != null && f != null && mm.width > 0) f / mm.width * w else 0.8 * w   // (0.8: a usual phone, 64° across)
        return CameraAngle.of(fx, fx, w / 2, h / 2, w, h, turned, shape)
    }

    /* One thread for as long as the room is there. It used to end with every stop(): a camera that was just being opened then had
       nobody to tell, stayed open, and was "in use" for us too from then on (leaving and coming back quickly; 1 January 2027). */
    @Synchronized fun start(texture: SurfaceTexture, forHands: Surface?, came: () -> Long = { 1 }) {
        this.came = came
        if (choice == null) return onState(State.NONE)
        if (on) return
        on = true
        val h = handler ?: Handler(HandlerThread("camera").also { it.start(); thread = it }.looper).also { handler = it }
        h.post {
            this.texture = texture; resize()
            target = Surface(texture); hands = forHands
            manager.registerAvailabilityCallback(available, h)   // (says at once whether it's free: that opens it)
        }
    }

    /** Waits until the camera is let go of, so the next app (or we, coming back) can have it. */
    @Synchronized fun stop() {
        val h = handler; if (!on || h == null) return
        on = false; val done = CountDownLatch(1)
        h.post { manager.unregisterAvailabilityCallback(available); val to = target; target = null; hands = null; texture = null; leave { to?.release(); done.countDown() } }
        if (!done.await(1500, TimeUnit.MILLISECONDS)) Log.w(TAG, "The camera takes long to stop")
    }
    /** The room is gone for good. (A camera still being opened gets the time to say so.) */
    @Synchronized fun end() { stop(); val t = thread; handler?.postDelayed({ t?.quit() }, 5000); thread = null; handler = null }

    private val available = object : CameraManager.AvailabilityCallback() {
        override fun onCameraAvailable(id: String) { if (id == choice?.id) { free = true; open(id) } }
        override fun onCameraUnavailable(id: String) { if (id == choice?.id) { free = false; if (device == null && !opening && late == 0) onState(State.BUSY) } }
    }

    @SuppressLint("MissingPermission")   // the room is only opened with the permission given; taken away later: caught
    private fun open(id: String) {
        if (device != null || opening || late > 0 || target == null) return
        opening = true
        if (wanted && !refused && track == null) track = choice?.let { RoomTrack.make(context, id, it.small) }?.also { t -> val h = handler; t.onBroken = { h?.post { if (track === t) without("it broke off") } } }
        try { val t = track; val opened = Opened(t); current = opened; manager.openCamera(id, if (t != null) t.camera.createARDeviceStateCallback(opened, handler) else opened, handler) } catch (e: CameraAccessException) { failed(e) } catch (e: SecurityException) { opening = false; onState(State.BLOCKED); Log.w(TAG, e) }
    }

    private fun failed(e: Exception) { opening = false; Log.w(TAG, "Camera", e); onState(State.FAILED) }

    /* One opening of the camera, from asking for it until it's closed. The tracking hears from the camera too, to the very end: it
       may only be thrown away after that (else it ends the app), and the next one only begins then. */
    private inner class Opened(private val with: RoomTrack?) : CameraDevice.StateCallback() {
        /** We have left it. */
        var gone = false; private var shutting = false; private var over = false
        /** Streams that haven't said yet that they're closed: some say so well after the camera did. */
        private var streams = 0; private var closed = false; private var stream: CameraCaptureSession? = null
        /** It runs. Left meanwhile: closed at once. */
        fun runs(s: CameraCaptureSession) { if (shutting) close(s) else stream = s }
        // (never left to the garbage collector: that closes it at any time, and tells a tracking that's gone. That ended the app)
        private fun close(s: CameraCaptureSession) { try { s.close() } catch (e: RuntimeException) { Log.w(TAG, e) } }
        fun begun() { streams++ }
        fun ended() { streams--; if (streams <= 0) { letGo?.invoke(); if (closed) finish() } }
        /** Closes the camera, once. */
        private var letGo: (() -> Unit)? = null
        /** then: the camera is let go of. */
        fun shut(d: CameraDevice, then: () -> Unit = {}) {
            if (shutting) return then(); shutting = true; with?.end()
            letGo = { letGo = null; d.close(); then() }
            // (its last pictures come first: with the camera closed right behind it, it would never say that it's closed)
            val s = stream; stream = null; if (s != null && streams > 0) { close(s); handler?.postDelayed({ letGo?.invoke() }, 700) } else letGo?.invoke()
            handler?.postDelayed({ if (!over) { Log.w(TAG, "The camera never said it's closed ($closed, $streams)"); finish() } }, 4000)
        }
        // (a tracking whose streams may still speak to it is rather left lying than thrown away)
        private fun finish() { if (over) return; over = true; if (streams <= 0) with?.close() else with?.let(LYING::add); late--; if (free) choice?.id?.let(::open) }
        override fun onClosed(d: CameraDevice) { closed = true; if (streams <= 0) finish() }
        /** It's no good any more. */
        private fun lose(d: CameraDevice) { if (gone) return shut(d); gone = true; late++; opening = false; device = null; track = null; current = null; shut(d) }

        override fun onOpened(d: CameraDevice) {
            val to = target; if (gone || to == null) { Log.i(TAG, "A camera opened too late: closed"); return lose(d) }
            opening = false; device = d
            try { session(d, to) } catch (e: CameraAccessException) { failed(e) } catch (e: IllegalStateException) { failed(e) }
        }
        override fun onDisconnected(d: CameraDevice) { val was = gone; lose(d); if (!was) onState(State.BUSY) }
        override fun onError(d: CameraDevice, error: Int) {
            val was = gone; lose(d); if (was) return; Log.w(TAG, "Camera error $error")
            if (with != null && error != ERROR_CAMERA_IN_USE && error != ERROR_CAMERA_DISABLED) { Log.w(TAG, "Tracking off: error $error"); refused = true; return }
            onState(when (error) { ERROR_CAMERA_IN_USE, ERROR_MAX_CAMERAS_IN_USE -> State.BUSY; ERROR_CAMERA_DISABLED -> State.BLOCKED; else -> State.FAILED })
        }
    }

    private fun session(d: CameraDevice, to: Surface) {
        track?.let { return shared(d, to, it) }
        val outs = listOfNotNull(to, hands).map { OutputConfiguration(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) for (o in outs) o.timestampBase = OutputConfiguration.TIMESTAMP_BASE_SENSOR   // the same clock as the motion sensors
        val h = handler ?: return
        d.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outs, { h.post(it) }, object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(s: CameraCaptureSession) {
                if (device !== d) return
                try { s.setRepeatingRequest(request(d, to), times, h); onState(State.RUNNING) } catch (e: CameraAccessException) { failed(e) } catch (e: IllegalStateException) { Log.i(TAG, "Closed while starting", e) }
            }
            override fun onConfigureFailed(s: CameraCaptureSession) {
                Log.w(TAG, "Session refused")
                // Too much for this phone: one less
                if (level > 0) sharp(level - 1) else onState(State.FAILED)
            }
        }))
    }

    /** Its surfaces and ours in one. Once it runs the camera is its to lead; our picture of the room comes along. */
    private fun shared(d: CameraDevice, to: Surface, t: RoomTrack) {
        val h = handler ?: return; val id = d.id
        try {
            val small = hands.takeIf { !tight }; t.lends = small == null; val own = listOfNotNull(to, small); t.camera.setAppSurfaces(id, own); val all = t.camera.arCoreSurfaces + own
            val outs = all.map { OutputConfiguration(it) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) for (o in outs.takeLast(own.size)) o.timestampBase = OutputConfiguration.TIMESTAMP_BASE_SENSOR
            val o = current; o?.begun()
            val states = t.camera.createARSessionStateCallback(object : CameraCaptureSession.StateCallback() {
                private var ended = false
                private fun end() { if (!ended) { ended = true; h.post { o?.ended() } } }
                override fun onClosed(s: CameraCaptureSession) = end()
                override fun onConfigured(s: CameraCaptureSession) {
                    o?.runs(s)
                    if (device !== d || track !== t) return
                    try { s.setRepeatingRequest(request(d, all), times, h) } catch (e: CameraAccessException) { failed(e) } catch (e: IllegalStateException) { Log.i(TAG, "Closed while starting", e) }
                }
                override fun onActive(s: CameraCaptureSession) {
                    if (device !== d || track !== t) return
                    if (!t.begin()) return without("not resumed"); t.camera.setCaptureCallback(times, h); onState(State.RUNNING)
                    if (small != null) { val n = came(); h.postDelayed({ if (track === t) if (came() == n) tighter("none came") else Log.i(TAG, "Hands: a picture of their own") }, 2500) }
                }
                override fun onConfigureFailed(s: CameraCaptureSession) { end(); if (track === t) if (small != null) tighter("too many streams") else if (level > 0) sharp(level - 1) else without("streams refused") }
            }, h)
            d.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outs, { h.post(it) }, states))
        } catch (e: IllegalArgumentException) { Log.w(TAG, e); without("surfaces") }
    }

    private fun request(d: CameraDevice, to: Surface) = request(d, listOfNotNull(to, hands))
    private fun request(d: CameraDevice, all: List<Surface>): CaptureRequest {
        val c = manager.getCameraCharacteristics(d.id)
        fun has(k: CameraCharacteristics.Key<IntArray>, v: Int) = c[k]?.contains(v) == true
        return d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            all.forEach(::addTarget)
            set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, rate(c[CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]))
            if (has(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            // (Off altogether was tried: not a millisecond sooner.) Making the picture prettier takes time, and it is shown small and through lenses
            if (has(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES, CameraMetadata.NOISE_REDUCTION_MODE_FAST)) set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_FAST)
            if (has(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES, CameraMetadata.EDGE_MODE_FAST)) set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_FAST)
            // Both would move the picture on their own, away from where the phone points
            set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF)
            if (has(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF)) set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF)
        }.build()
    }

    /** A steady 30 where there is one: a slower one in the dark would smear and come late. */
    private fun rate(all: Array<Range<Int>>?): Range<Int>? = all?.filter { it.upper <= 30 }?.maxWithOrNull(compareBy({ it.upper }, { it.lower })) ?: all?.firstOrNull()

    private val times = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
            val e = result[CaptureResult.SENSOR_EXPOSURE_TIME] ?: return; val rows = result[CaptureResult.SENSOR_ROLLING_SHUTTER_SKEW] ?: 0L
            toMiddle = ((e + rows) / 2).coerceIn(0L, 60_000_000L)
        }
    }

    private companion object { private val LYING = ArrayList<RoomTrack>(); const val TAG = "Swapnaut" }
}
