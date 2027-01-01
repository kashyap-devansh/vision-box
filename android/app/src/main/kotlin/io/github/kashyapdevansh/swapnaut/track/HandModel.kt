package io.github.kashyapdevansh.swapnaut.track

import android.content.Context
import android.graphics.ImageFormat
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PerformanceHintManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.google.mediapipe.framework.image.ByteBufferImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.components.containers.Landmark
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import io.github.kashyapdevansh.swapnaut.core.Clock
import io.github.kashyapdevansh.swapnaut.core.HandLook
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference

/* Finds your hand in small camera pictures, on a thread of its own: always the newest picture, the ones missed meanwhile are
   dropped. Pictures are looked at in memory and thrown away. */
class HandModel(private val context: Context, private val camera: RoomCamera.Choice, private val gpuFirst: Boolean, private val onState: (Boolean) -> Unit) {
    /** The newest result, until someone takes it. */
    val latest = AtomicReference<HandLook?>()
    @Volatile var rotation = 90
    @Volatile var toMiddle = 0L
    /** Look for a second hand too: slower, because the whole picture is searched each time one is missing. */
    @Volatile var both = false
    /** For the numbers: results so far, ms each took altogether, and which chip. */
    @Volatile var results = 0L; private set
    @Volatile var spent = 0.0; private set
    /** ms from a picture being taken to its arrival here, and for changing its colours, altogether. */
    @Volatile var waited = 0.0; private set
    @Volatile var changed = 0.0; private set
    @Volatile var painted = 0L; private set
    @Volatile var chip = ""; private set

    private val thread = HandlerThread("hands", Process.THREAD_PRIORITY_DISPLAY).also { it.start() }
    private val handler = Handler(thread.looper)
    private val reader = ImageReader.newInstance(camera.small.width, camera.small.height, ImageFormat.YUV_420_888, 3)
    val surface: Surface get() = reader.surface

    /** A picture in the model's colours. Three of them go round: one being filled, one waiting, one being looked at. */
    private class Shot(size: Int) { val rgba: ByteBuffer = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()); var taken = 0L; var rotation = 0; var over = false }
    private val spare = ConcurrentLinkedQueue<Shot>(); private val waiting = AtomicReference<Shot?>()
    // Below: only on the pictures' thread
    private val painter = HandlerThread("pictures", Process.THREAD_PRIORITY_DISPLAY).also { it.start() }
    private val given = Handler(painter.looper)
    private val colours = IntArray(camera.small.width * camera.small.height)

    // Below: only on the hands' thread
    @Volatile private var model: HandLandmarker? = null; private var pair: HandLandmarker? = null
    private val w = camera.small.width; private val h = camera.small.height
    private var ys = ByteArray(0); private var us = ByteArray(0); private var vs = ByteArray(0)
    private var lastMs = 0L; private var errors = 0

    init {
        handler.post { if (!load(gpuFirst) && !(gpuFirst && load(false)) && !gone) onState(false) }
        handler.post(::loadPair)
        repeat(3) { spare.add(Shot(w * h)) }
        reader.setOnImageAvailableListener({ r -> r.acquireLatestImage()?.use { came++; take(it, it.timestamp) } }, Handler(painter.looper))
    }

    /** A picture from somebody else who has the camera (see RoomTrack). It's closed here. */
    fun give(image: Image, t: Long) { if (image.width != w || image.height != h || !given.post { image.use { take(it, t) } }) image.close() }
    /** So many pictures of its own it has had. */
    @Volatile var came = 0L; private set

    private fun load(gpu: Boolean): Boolean = try {
        val before = threads(); model = make(gpu, 1); hurry(threads() - before)
        chip = if (gpu) "gpu" else "cpu"; errors = 0; onState(true); true
    } catch (e: RuntimeException) { failed(gpu, e) } catch (e: LinkageError) { failed(gpu, e) }     // (its C++ part or a class is missing)

    /** The one for two hands. It looks at an empty picture first: the first time takes long. Without it there's just no resizing by hand. */
    private fun loadPair() {
        if (model == null || gone) return
        val t = System.nanoTime(); val shot = Shot(w * h)
        try { pair = make(chip == "gpu", 2).also { lastMs++; it.detectForVideo(ByteBufferImageBuilder(shot.rgba, w, h, MPImage.IMAGE_FORMAT_RGBA).build(), lastMs) } } catch (e: RuntimeException) { if (!gone) Log.w(TAG, "No second hand", e) }
        Log.i(TAG, "two hands ready: %.0f ms".format(java.util.Locale.ROOT, (System.nanoTime() - t) / 1e6))
    }

    // Android is told that a hand has to be found within a camera picture's time, and how long it took: it then keeps these threads on quick cores
    // while the tracking works beside them. The model's own threads are those that came with it
    private var hint: AutoCloseable? = null; private var told: ((Long) -> Unit)? = null
    private fun threads() = java.io.File("/proc/self/task").list()?.mapNotNull { it.toIntOrNull() }?.toSet().orEmpty()
    private fun hurry(new: Set<Int>) {
        if (!hurried || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || hint != null) return
        val m = context.getSystemService(PerformanceHintManager::class.java) ?: return; val ids = (new + Process.myTid()).take(30).toIntArray()
        try { val s = m.createHintSession(ids, NEEDS) ?: return; told = { s.reportActualWorkDuration(it) }; hint = AutoCloseable { s.close() }; Log.i(TAG, "hands: ${ids.size} threads hurried") } catch (e: RuntimeException) { Log.w(TAG, "No hints", e) }
    }

    /** One at a time in the whole app, also when the room is opened again while the last one is still being made: two at once
     *  ended the app (a bus error in the model's own part for the graphics chip, leaving and coming back quickly; 1 January 2027). */
    private fun make(gpu: Boolean, hands: Int): HandLandmarker = synchronized(ONE) {
        if (gone) throw IllegalStateException("closed meanwhile")
        val base = BaseOptions.builder().setModelAssetPath("hand_landmarker.task").setDelegate(if (gpu) Delegate.GPU else Delegate.CPU).build()
        HandLandmarker.createFromOptions(context, HandLandmarker.HandLandmarkerOptions.builder().setBaseOptions(base).setRunningMode(RunningMode.VIDEO)
            .setNumHands(hands).setMinHandDetectionConfidence(0.5f).setMinHandPresenceConfidence(0.5f).setMinTrackingConfidence(0.5f).build())
    }

    @Volatile private var gone = false
    private fun failed(gpu: Boolean, e: Throwable): Boolean { if (gone) return false; Log.w(TAG, "Hand model on ${if (gpu) "GPU" else "CPU"}", e); return false }

    /** stamp: when it was taken, by the camera's clock. */
    private fun take(image: Image, stamp: Long) {
        if (model == null) return
        val shot = spare.poll() ?: return; val t0 = System.nanoTime()
        shot.taken = Clock.toReal(stamp, SystemClock.elapsedRealtimeNanos(), t0) + toMiddle
        waited += (SystemClock.elapsedRealtimeNanos() - shot.taken) / 1e6
        shot.rotation = rotation; shot.over = (camera.orientation - shot.rotation + 360) % 360 == 180      // upside down for the model otherwise
        convert(image, shot.over, shot.rgba); changed += (System.nanoTime() - t0) / 1e6; painted++
        waiting.getAndSet(shot)?.let(spare::add)        // (one nobody looked at: this is newer)
        handler.post { waiting.getAndSet(null)?.let { look(it); spare.add(it) } }
    }

    private fun look(shot: Shot) {
        val two = if (both) pair else null; val m = two ?: model ?: return
        val t0 = System.nanoTime(); val taken = shot.taken; val turned = shot.rotation; val over = shot.over
        val ms = maxOf(taken / 1_000_000, lastMs + 1); lastMs = ms
        val r = try { m.detectForVideo(ByteBufferImageBuilder(shot.rgba, w, h, MPImage.IMAGE_FORMAT_RGBA).build(), ms) } catch (e: RuntimeException) {
            Log.w(TAG, "Hand model", e)
            if (two != null) { pair = null; try { two.close() } catch (x: RuntimeException) { Log.w(TAG, x) }; return }
            if (++errors > 5) { model = null; try { m.close() } catch (x: RuntimeException) { Log.w(TAG, x) }; if (!load(false)) onState(false) }
            return
        }
        var first: HandLook? = null
        for (n in r.landmarks().indices.reversed()) hand(r.landmarks()[n], r.worldLandmarks().getOrNull(n), taken, turned, over, first, r.handedness().getOrNull(n)?.firstOrNull()?.categoryName() == "Left")?.let { first = it }
        latest.set(first ?: HandLook(taken, null, null, turned))
        results++; val ns = System.nanoTime() - t0; spent += ns / 1e6; told?.invoke(maxOf(1L, ns))
    }

    /** left: as the model says. (Its papers speak of pictures in a mirror; tried on the phone, its "Left" is a left hand here.) */
    private fun hand(found: List<NormalizedLandmark>, shape: List<Landmark>?, taken: Long, turned: Int, over: Boolean, second: HandLook?, left: Boolean): HandLook? {
        if (shape == null || found.size < 21 || shape.size < 21) return null
        val p = DoubleArray(42); val s = DoubleArray(63); var top = 1f; var bottom = 0f; var cut = false
        for (i in 0..20) {
            val l = found[i]; val x = l.x().toDouble(); val y = l.y().toDouble()
            camera.angle.onScreen(if (over) 1 - x else x, if (over) 1 - y else y, camera.orientation, turned, p, i * 2)
            s[i * 3] = shape[i].x().toDouble(); s[i * 3 + 1] = shape[i].y().toDouble(); s[i * 3 + 2] = shape[i].z().toDouble()
            top = minOf(top, l.y()); bottom = maxOf(bottom, l.y())
            if ((i == 4 || i == 8) && (x < EDGE || x > 1 - EDGE || y < EDGE || y > 1 - EDGE)) cut = true
        }
        return HandLook(taken, p, s, turned, cut, (bottom - top).toDouble(), second, left)
    }

    /** The camera's brightness and colour planes as ordinary red, green, blue; turned over if need be. */
    private fun convert(image: Image, over: Boolean, rgba: ByteBuffer) {
        val (py, pu, pv) = image.planes
        ys = bytes(py.buffer, ys); us = bytes(pu.buffer, us); vs = bytes(pv.buffer, vs)
        val ry = py.rowStride; val sy = py.pixelStride; val rc = pu.rowStride; val sc = pu.pixelStride; val last = w * h - 1
        var k = 0
        for (j in 0 until h) {
            var a = j * ry; val c0 = (j shr 1) * rc
            for (i in 0 until w) {
                val l = ys[a].toInt() and 255; val c = c0 + (i shr 1) * sc; a += sy
                val u = (us[c].toInt() and 255) - 128; val v = (vs[c].toInt() and 255) - 128
                var r = l + ((359 * v) shr 8); var g = l - ((88 * u + 183 * v) shr 8); var b = l + ((454 * u) shr 8)
                r = if (r < 0) 0 else if (r > 255) 255 else r; g = if (g < 0) 0 else if (g > 255) 255 else g; b = if (b < 0) 0 else if (b > 255) 255 else b
                colours[if (over) last - k else k] = (255 shl 24) or (b shl 16) or (g shl 8) or r
                k++
            }
        }
        rgba.rewind(); rgba.asIntBuffer().put(colours)
    }

    private fun bytes(b: ByteBuffer, old: ByteArray): ByteArray { val n = b.remaining(); val a = if (old.size >= n) old else ByteArray(n); b.get(a, 0, n); return a }

    /** The camera must have stopped writing before. */
    fun close() {
        gone = true; reader.setOnImageAvailableListener(null, null); painter.quitSafely(); painter.join(1000)
        handler.post { told = null; hint?.close(); hint = null; reader.close(); for (m in listOf(model, pair)) try { m?.close() } catch (e: RuntimeException) { Log.w(TAG, e) }; model = null; pair = null }
        thread.quitSafely(); thread.join(2000)
    }

    private companion object { val ONE = Any(); const val TAG = "Swapnaut"; const val EDGE = 0.015; const val NEEDS = 20_000_000L }
    /** For tests: off, to compare. */
    object Test { @Volatile var hurried = true }
    private val hurried get() = Test.hurried
}
