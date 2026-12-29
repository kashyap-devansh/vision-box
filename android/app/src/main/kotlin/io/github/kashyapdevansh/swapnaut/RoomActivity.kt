package io.github.kashyapdevansh.swapnaut

import android.annotation.SuppressLint
import android.app.Activity
import android.hardware.display.DisplayManager
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import io.github.kashyapdevansh.swapnaut.core.App
import io.github.kashyapdevansh.swapnaut.core.Choice
import io.github.kashyapdevansh.swapnaut.core.Desk
import io.github.kashyapdevansh.swapnaut.core.HandPointer
import io.github.kashyapdevansh.swapnaut.core.Lens
import io.github.kashyapdevansh.swapnaut.core.Settings
import io.github.kashyapdevansh.swapnaut.core.HeadTrack
import io.github.kashyapdevansh.swapnaut.core.WebWindow
import io.github.kashyapdevansh.swapnaut.render.RoomView
import io.github.kashyapdevansh.swapnaut.track.HeadSensor
import io.github.kashyapdevansh.swapnaut.track.RoomCamera
import io.github.kashyapdevansh.swapnaut.web.WebPage

/** Your room, for both eyes or in the hand. Only opened once the camera is allowed. */
class RoomActivity : Activity(), DisplayManager.DisplayListener, RoomView.Pages {
    private lateinit var view: RoomView
    private val pages = HashMap<Int, WebPage>(); private var numbers = 0
    private lateinit var sensor: HeadSensor
    private var vr = false; private val greeting by lazy { intent.getBooleanExtra(WELCOME, false) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        state?.getBundle(NEXT)?.let { intent.putExtras(it); intent.removeExtra(SETTINGS); intent.removeExtra(OPEN) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        vr = intent.getBooleanExtra(VR, false)
        val head = HeadTrack()
        sensor = HeadSensor(this, head)
        view = RoomView(this, vr, intent.getBooleanExtra(PATTERN, false), head, RoomCamera(this, ::cameraSays), this, !intent.getBooleanExtra(CPU, false),
            store.lens ?: Lens(), intent.getBooleanExtra(FIT, false), greeting, store.settings) {
            Toast.makeText(this, R.string.cant_draw, Toast.LENGTH_LONG).show(); finish()
        }
        if (!sensor.available) view.setNote(getString(R.string.no_gyro))
        view.motion = sensor::report
        setContentView(view)
        if (intent.getBooleanExtra(SETTINGS, false)) view.showPanel()
        if (intent.getBooleanExtra(REST, false)) view.restSoon()
        // For tests over the cable: several at once
        val urls = intent.getStringArrayExtra(OPEN)
        if (urls != null) urls.forEach { open(it, it, null) }
        else if (!greeting) {
            // As you left it, the one you used first. The menu only comes when it's asked for: the first times we say how
            val there = if (store.settings.on(Choice.KEEP)) store.windows() else emptyList()
            there.forEach { (url, app, place) -> open(App.ALL.find { it.id == app }?.url ?: url, url, app, place) }
            if (there.isEmpty() && !intent.getBooleanExtra(FIT, false) && store.hint()) Toast.makeText(this, R.string.show_palm, Toast.LENGTH_LONG).show()
        }
    }

    /** A website in a window of its own. */
    private fun open(home: String, url: String, app: String?, place: Desk.Place? = null) {
        val id = ++numbers
        pages[id] = WebPage(this, WebWindow.W, WebWindow.H, home, url) { title, site, loading -> view.setPage(id, title, site, loading) }
        apps[id] = app; view.open(id, app, place)
    }
    override fun open(app: App) = open(app.url, if (app.id == App.YOUTUBE) store.video ?: app.url else app.url, app.id)
    private val apps = HashMap<Int, String?>(); private var awake = emptySet<Int>()
    private val store by lazy { Store(this) }
    private var greeted = false
    /** What was open the last time comes back now. */
    override fun welcomed() { greeted = true; store.welcomed = true; if (store.settings.on(Choice.KEEP)) store.windows().forEach { (url, app, place) -> open(App.ALL.find { it.id == app }?.url ?: url, url, app, place) } }
    override fun changed(s: Settings) { store.settings = s }
    /** The room is built anew for it, once what's open is safely kept. */
    override fun again(fit: Boolean) { next = Bundle().apply { putBoolean(FIT, fit); putBoolean(WELCOME, !fit); putBoolean(VR, vr || fit) }; keep { if (!isDestroyed) recreate() } }
    private var next: Bundle? = null
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); next?.let { out.putBundle(NEXT, it) } }
    private fun keep(then: () -> Unit = {}) {
        if (intent.hasExtra(OPEN) || greeting && !greeted) return then()
        view.places { all -> store.windows(all.asReversed().mapNotNull { p -> pages[p.id]?.let { Triple(it.url, apps[p.id], p) } }); then() }
    }
    override fun fitted(l: Lens) { store.lens = l; Log.i("Swapnaut", "box: apart %.1f mm, askew %.1f mm, bent %.2f".format(java.util.Locale.ROOT, l.apart * 1000, l.tilt * 1000, l.bend)) }
    override val last get() = if (store.video != null) store.title else null
    override val still get() = store.still
    // (called from the drawing thread)
    override fun seen(id: Int, still: Bitmap) { store.still = still; view.post { store.keep(pages[id]?.url ?: return@post, pages[id]?.name ?: "") } }
    override fun awake(ids: Set<Int>) { awake = ids; if (front) pages.forEach { (id, p) -> if (id in ids) p.resume() else p.sleep() } }
    private var front = false
    override fun get(id: Int) = pages[id]
    override fun closed(id: Int) { apps.remove(id); pages.remove(id)?.close() }
    override fun away() = pages.values.forEach { it.attach(null) }

    // (called from the camera's thread)
    private fun cameraSays(s: RoomCamera.State) = view.setNote(when (s) {
        RoomCamera.State.RUNNING -> if (sensor.available) null else getString(R.string.no_gyro)
        RoomCamera.State.NONE -> getString(R.string.camera_none)
        RoomCamera.State.BUSY -> getString(R.string.camera_busy)
        RoomCamera.State.BLOCKED -> getString(R.string.camera_blocked)
        RoomCamera.State.FAILED -> getString(R.string.camera_failed)
    })

    override fun onStart() {
        super.onStart()
        if (intent.getBooleanExtra(PATTERN, false) && intent.getBooleanExtra(UPRIGHT, false)) sensor.hold(90) else sensor.start()
        getSystemService(DisplayManager::class.java).registerDisplayListener(this, null); turned()
    }

    override fun onStop() {
        super.onStop()
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(this)
        sensor.stop()
    }

    override fun onResume() { super.onResume(); front = true; view.quiet(false); pages.forEach { (id, p) -> if (awake.isEmpty() || id in awake) p.resume() else p.sleep() } }
    override fun onPause() { super.onPause(); front = false; view.quiet(true); pages.values.forEach { it.pause() }; if (next == null) keep() }
    override fun onDestroy() { super.onDestroy(); pages.values.forEach { it.close() }; view.end() }

    // Turned over from one side to the other: the size stays the same, so only the display tells
    private fun turned() {
        @Suppress("DEPRECATION") val r = windowManager.defaultDisplay.rotation
        view.setTurned(r * 90)
    }
    override fun onDisplayChanged(id: Int) = turned()
    override fun onDisplayAdded(id: Int) = Unit
    override fun onDisplayRemoved(id: Int) = Unit

    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) window.hideBars() }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (vr) { if (e.actionMasked == MotionEvent.ACTION_UP && e.eventTime - e.downTime < PRESS) view.button(); return true }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> view.finger(HandPointer.Event.DOWN, e.x, e.y)
            MotionEvent.ACTION_MOVE -> view.finger(null, e.x, e.y)
            MotionEvent.ACTION_UP -> view.finger(HandPointer.Event.UP, e.x, e.y)
            MotionEvent.ACTION_CANCEL -> view.finger(HandPointer.Event.CANCEL, e.x, e.y)
        }
        return true
    }

    // In the box nothing can tap the screen, but the volume buttons can be reached
    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (!vr || (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN)) return super.onKeyDown(code, e)
        if (e.repeatCount == 0) if (code == KeyEvent.KEYCODE_VOLUME_UP) view.toggleMenu() else view.toFront()
        return true
    }

    companion object { const val VR = "vr"; const val PATTERN = "pattern"; const val CPU = "cpu"; const val OPEN = "open"; const val FIT = "fit"; const val WELCOME = "welcome"; const val UPRIGHT = "upright"; const val SETTINGS = "settings"; const val REST = "rest"; private const val NEXT = "next"
        private const val PRESS = 600 }      // longer is a hand holding the phone
}
