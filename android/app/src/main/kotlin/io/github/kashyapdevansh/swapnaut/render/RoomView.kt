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
import io.github.kashyapdevansh.swapnaut.core.Desk
import io.github.kashyapdevansh.swapnaut.core.HandPointer
import io.github.kashyapdevansh.swapnaut.core.PageTouch
import io.github.kashyapdevansh.swapnaut.core.WebWindow
import io.github.kashyapdevansh.swapnaut.track.HandModel
import io.github.kashyapdevansh.swapnaut.track.RoomCamera
import io.github.kashyapdevansh.swapnaut.web.WebPage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** The place on the screen the room is drawn on, and the thread that draws it: 60 frames a second. */
@SuppressLint("ViewConstructor")
class RoomView(context: Context, private val vr: Boolean, private val pattern: Boolean, private val head: HeadTrack, private val roomCamera: RoomCamera, private val page: WebPage, private val useGpu: Boolean, private val onFail: () -> Unit) : SurfaceView(context), SurfaceHolder.Callback {
    private val thread = HandlerThread("draw", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY).also { it.start() }
    private val gl = Handler(thread.looper)
    private val fresh = AtomicBoolean(false)     // the camera has a new picture
    private val power = context.getSystemService(PowerManager::class.java)
    private val bar = BarDrawing(context)
    private val freshPage = AtomicBoolean(false)
    @Volatile private var hands: HandModel? = null
    @Volatile private var handsFail = false

    // Below: only on the drawing thread
    private var egl: Egl? = null
    private var renderer: RoomRenderer? = null
    private val desk: Desk = Desk(if (vr) WebWindow(1.0, 2.0) else WebWindow(0.64, 2.0), object : Desk.Out {
        override fun page(a: PageTouch.Action, u: Double, v: Double, t: Long) { val up = t - SystemClock.elapsedRealtime() + SystemClock.uptimeMillis(); post { page.touch(a, u, v, up) } }
        override fun back() { post { page.back() } }
        override fun reload() { post { page.reload() } }
        override fun buzz() = tick.buzz()
        override fun turned(e: HandPointer.Event, late: Long) { pinches.append(if (e == HandPointer.Event.DOWN) " [" else " ]").append(late); if (e != HandPointer.Event.DOWN) pinches.append('~').append(desk.moved.toInt()) }
    })
    private val tick = Tick(context)
    private var view: ViewSetup? = null; private var paper: Surface? = null
    private var barState = 0; private var handWait = 0.0; private var handChange = 0.0; private var handPainted = 0L; private var handResults = 0L; private var handSpent = 0.0; private var pageCount = 0L
    private val pinches = StringBuilder()     // for the numbers: the gap between the tips at each look in mm; [ closed, ] opened, and how many ms after it happened
    private var ticking = false
    private var last = 0L
    private var frames = 0; private var late = 0; private var ages = 0L; private var work = 0L; private var since = 0L; private var pictures = 0L

    @Volatile private var note: String? = null
    @Volatile private var turned = 90

    init { holder.addCallback(this) }

    @Volatile private var site = ""
    @Volatile private var title = ""
    @Volatile private var loading = true
    fun setNote(text: String?) { note = text }
    fun setPage(title: String, site: String, loading: Boolean) { this.title = title; this.site = site; this.loading = loading }
    fun toFront() { gl.post { desk.toFront() } }
    /** A finger on the screen, in pixels: it presses what it's on; beside the window it brings everything back in front. */
    fun finger(e: HandPointer.Event?, x: Float, y: Float) { gl.post { view?.let { val t = DoubleArray(2); it.tangents(0, 2.0 * x / width - 1, 2.0 * y / height - 1, t); desk.finger(e, t[0], t[1]) } } }
    fun setTurned(degrees: Int) { turned = degrees }

    override fun surfaceCreated(h: SurfaceHolder) = Unit

    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) {
        val surface = h.surface
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
        gl.post { open(surface, w, height) }
    }

    /** Waits: after this the surface is gone, and drawing on it would crash. */
    override fun surfaceDestroyed(h: SurfaceHolder) {
        page.attach(null)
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
            val r = RoomRenderer(setup, angle, head, desk, w, h, pattern).also { renderer = it }; view = setup
            r.camera.setOnFrameAvailableListener({ fresh.set(true) }, gl)
            r.page.setOnFrameAvailableListener({ freshPage.set(true) }, gl)
            fresh.set(false); freshPage.set(false); since = 0; pictures = 0; pageCount = 0; barState = 0
            val sheet = Surface(r.page).also { paper = it }; post { if (sheet.isValid) page.attach(sheet) }
            val camera = roomCamera.choice
            if (!pattern) {
                if (camera != null) hands = HandModel(context, camera, useGpu) { ok -> handsFail = !ok }
                handResults = 0; handSpent = 0.0; handWait = 0.0; handChange = 0.0; handPainted = 0L
                roomCamera.start(r.camera, hands?.surface)
            }
            if (!ticking) { ticking = true; next() }
        } catch (e: IllegalStateException) { Log.e(TAG, "Drawing can't start", e); close(); post(onFail) }
    }

    private fun close() {
        roomCamera.stop()
        hands?.close(); hands = null
        paper?.release(); paper = null
        renderer?.close(); renderer = null; view = null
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
        r.busy = loading; r.rotation = turned; r.toMiddle = roomCamera.toMiddle
        hands?.let { it.rotation = turned; it.toMiddle = roomCamera.toMiddle }
        if (since == 0L || t0 - since > SECOND) report(r, t0)
        drawBar(r)
        val look = hands?.latest?.getAndSet(null)
        r.draw(seen + SystemClock.elapsedRealtimeNanos() - t0, fresh.getAndSet(false), freshPage.getAndSet(false), look)
        if (look != null && desk.hand.visible) pinches.append(' ').append((desk.hand.gap * 1000).toInt())
        work += System.nanoTime() - t0
        if (!e.show()) { Log.w(TAG, "Drawing lost: starting again"); val s = holder.surface; val w = width; val h = height; gl.post { open(s, w, h) } }
        frames++; ages += r.pictureAge
    }

    /** Drawn again only when something on it changed. */
    private fun drawBar(r: RoomRenderer) {
        val n = note ?: if (handsFail) context.getString(R.string.hands_failed) else if (desk.hand.tooClose) context.getString(R.string.too_close) else null
        val s = site; val t = title
        val state = (s.hashCode() * 31 + n.hashCode()) * 31 + t.hashCode() + 1
        if (state == barState) return
        barState = state; r.setBar(bar.draw(t, s, n))
    }

    private fun report(r: RoomRenderer, t: Long) {
        val s = (t - since) / 1e9
        val m = hands; val found = m?.results ?: 0L; val spent = m?.spent ?: 0.0
        if (since != 0L && frames > 0) {
            val shots = maxOf(1L, (m?.painted ?: 0L) - handPainted)
            val fps = frames / s; val looks = found - handResults; val each = if (looks > 0) (spent - handSpent) / looks else 0.0
            val heat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) power.currentThermalStatus else 0
            Log.i(TAG, "fps %.1f late %d camera %.1f age %.0f ms cpu %.2f ms hands %.1f/s %.1f ms (picture %.0f, colours %.1f) %s page %.1f heat %d state %s %s gaps%s".format(java.util.Locale.ROOT, fps, late, (r.pictures - pictures) / s, ages / frames / 1e6, work / frames / 1e6,
                looks / s, each, ((m?.waited ?: 0.0) - handWait) / shots, ((m?.changed ?: 0.0) - handChange) / shots, m?.chip ?: "-", (r.pages - pageCount) / s, heat, if (desk.cursor) if (desk.closed) "closed" else "open" else "none", desk.over, pinches))
        }
        pinches.setLength(0); since = t; frames = 0; late = 0; ages = 0; work = 0; pictures = r.pictures; pageCount = r.pages; handResults = found; handSpent = spent; handWait = m?.waited ?: 0.0; handChange = m?.changed ?: 0.0; handPainted = m?.painted ?: 0L
    }

    private companion object {
        const val TAG = "Swapnaut"; const val REFRESH = 16_666_667L; const val SECOND = 1_000_000_000L
        const val HAND = 0.92      // in the hand a bit less than the whole camera picture is shown: spare edge for turning
    }
}
