package io.github.kashyapdevansh.swapnaut.render

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.RequiresApi
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.CameraAngle
import io.github.kashyapdevansh.swapnaut.core.HeadTrack
import io.github.kashyapdevansh.swapnaut.core.Lens
import io.github.kashyapdevansh.swapnaut.core.ViewSetup
import io.github.kashyapdevansh.swapnaut.track.RoomCamera
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** The place on the screen the room is drawn on, and the thread that draws it: 60 frames a second. */
@SuppressLint("ViewConstructor")
class RoomView(context: Context, private val vr: Boolean, private val pattern: Boolean, private val head: HeadTrack, private val roomCamera: RoomCamera, private val onFail: () -> Unit) : SurfaceView(context), SurfaceHolder.Callback {
    private val thread = HandlerThread("draw", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY).also { it.start() }
    private val gl = Handler(thread.looper)
    private val fresh = AtomicBoolean(false)     // the camera has a new picture
    private val power = context.getSystemService(PowerManager::class.java)
    private val panel = Panel(context)

    // Below: only on the drawing thread
    private var egl: Egl? = null
    private var renderer: RoomRenderer? = null
    private var ticking = false
    private var last = 0L
    private var frames = 0; private var late = 0; private var ages = 0L; private var work = 0L; private var since = 0L; private var pictures = 0L

    @Volatile private var note: String? = null
    @Volatile private var turned = 90

    init { holder.addCallback(this) }

    fun setNote(text: String?) { note = text; gl.post { since = 0 } }
    fun toFront() { gl.post { renderer?.toFront() } }
    fun setTurned(degrees: Int) { turned = degrees }

    override fun surfaceCreated(h: SurfaceHolder) = Unit

    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) {
        val surface = h.surface
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
        gl.post { open(surface, w, height) }
    }

    /** Waits: after this the surface is gone, and drawing on it would crash. */
    override fun surfaceDestroyed(h: SurfaceHolder) {
        roomCamera.stop()
        val done = CountDownLatch(1); gl.post { close(); done.countDown() }; done.await(2, TimeUnit.SECONDS)
    }

    fun end() { thread.quitSafely() }

    private fun open(surface: Surface, w: Int, h: Int) {
        close()
        if (!surface.isValid || w < h) return      // (for a moment upright while the phone turns the screen: the right size follows)
        try {
            egl = Egl(surface)
            val m = resources.displayMetrics
            fun metres(px: Int, dpi: Float) = px / (if (dpi in 200f..800f) dpi else m.densityDpi.toFloat()) * 0.0254
            val angle = roomCamera.choice?.angle
            val setup = ViewSetup(vr, metres(w, m.xdpi), metres(h, m.ydpi), Lens(), if (angle != null) minOf(angle.top, -angle.bottom) * HAND else 0.57)
            val r = RoomRenderer(setup, angle, head, w, h, pattern).also { renderer = it }
            r.camera.setOnFrameAvailableListener({ fresh.set(true) }, gl)
            fresh.set(false); since = 0; pictures = 0
            if (!pattern) roomCamera.start(r.camera)
            if (!ticking) { ticking = true; next() }
        } catch (e: IllegalStateException) { Log.e(TAG, "Drawing can't start", e); close(); post(onFail) }
    }

    private fun close() {
        roomCamera.stop()
        renderer?.close(); renderer = null
        egl?.close(); egl = null
    }

    private fun next() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Exact.next(this) else Choreographer.getInstance().postFrameCallback { t -> tick(t, t + 2 * REFRESH) }
    }

    /** Android 13 and newer say when a frame will really be seen. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Exact {
        fun next(v: RoomView) = Choreographer.getInstance().postVsyncCallback { d -> v.tick(d.frameTimeNanos, d.preferredFrameTimeline.expectedPresentationTimeNanos) }
    }

    /** Times here are by the clock that stands still in sleep (System.nanoTime). */
    private fun tick(frame: Long, seen: Long) {
        val r = renderer; val e = egl
        if (r == null || e == null) { ticking = false; return }
        next()
        if (frame - last < REFRESH * 3 / 4) return       // a screen of 90 or 120: every second one is enough, and cooler
        if (last != 0L && frame - last > REFRESH * 3 / 2) late++
        last = frame
        val t0 = System.nanoTime()
        r.rotation = turned; r.toMiddle = roomCamera.toMiddle
        if (since == 0L || t0 - since > SECOND) report(r, t0)
        r.draw(seen + SystemClock.elapsedRealtimeNanos() - t0, fresh.getAndSet(false))
        work += System.nanoTime() - t0
        if (!e.show()) { Log.w(TAG, "Drawing lost: starting again"); val s = holder.surface; val w = width; val h = height; gl.post { open(s, w, h) } }
        frames++; ages += r.pictureAge
    }

    private fun report(r: RoomRenderer, t: Long) {
        val s = (t - since) / 1e9; val counted = since != 0L && frames > 0
        val fps = if (counted) frames / s else 0.0; val age = if (counted) ages / frames / 1e6 else 0.0
        r.setPanel(panel.draw(vr, note, if (counted) context.getString(R.string.numbers, fps, age) else ""))
        if (counted) {
            val heat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) power.currentThermalStatus else 0
            Log.i(TAG, "fps %.1f late %d camera %.1f age %.0f ms cpu %.2f ms heat %d readings %d".format(java.util.Locale.ROOT, fps, late, (r.pictures - pictures) / s, age, work / frames / 1e6, heat, head.readings))
        }
        since = t; frames = 0; late = 0; ages = 0; work = 0; pictures = r.pictures
    }

    private companion object {
        const val TAG = "Swapnaut"; const val REFRESH = 16_666_667L; const val SECOND = 1_000_000_000L
        const val HAND = 0.92      // in the hand a bit less than the whole camera picture is shown: spare edge for turning
    }
}
