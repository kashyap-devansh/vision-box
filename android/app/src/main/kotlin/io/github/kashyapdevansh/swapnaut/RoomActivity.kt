package io.github.kashyapdevansh.swapnaut

import android.annotation.SuppressLint
import android.app.Activity
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import io.github.kashyapdevansh.swapnaut.core.HandPointer
import io.github.kashyapdevansh.swapnaut.core.HeadTrack
import io.github.kashyapdevansh.swapnaut.core.WebWindow
import io.github.kashyapdevansh.swapnaut.render.RoomView
import io.github.kashyapdevansh.swapnaut.track.HeadSensor
import io.github.kashyapdevansh.swapnaut.track.RoomCamera
import io.github.kashyapdevansh.swapnaut.web.WebPage

/** Your room, for both eyes or in the hand. Only opened once the camera is allowed. */
class RoomActivity : Activity(), DisplayManager.DisplayListener {
    private lateinit var view: RoomView
    private lateinit var page: WebPage
    private lateinit var sensor: HeadSensor
    private var vr = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        vr = intent.getBooleanExtra(VR, false)
        val head = HeadTrack()
        sensor = HeadSensor(this, head)
        page = WebPage(this, WebWindow.W, WebWindow.H, HOME) { title, site, loading -> view.setPage(title, site, loading) }
        view = RoomView(this, vr, intent.getBooleanExtra(PATTERN, false), head, RoomCamera(this, ::cameraSays), page, !intent.getBooleanExtra(CPU, false)) {
            Toast.makeText(this, R.string.cant_draw, Toast.LENGTH_LONG).show(); finish()
        }
        if (!sensor.available) view.setNote(getString(R.string.no_gyro))
        setContentView(view)
    }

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
        sensor.start()
        getSystemService(DisplayManager::class.java).registerDisplayListener(this, null); turned()
    }

    override fun onStop() {
        super.onStop()
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(this)
        sensor.stop()
    }

    override fun onResume() { super.onResume(); page.resume() }
    override fun onPause() { super.onPause(); page.pause() }
    override fun onDestroy() { super.onDestroy(); page.close(); view.end() }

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
        if (vr) { if (e.actionMasked == MotionEvent.ACTION_UP) view.toFront(); return true }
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
        if (e.repeatCount == 0) view.toFront()
        return true
    }

    companion object { const val VR = "vr"; const val PATTERN = "pattern"; const val CPU = "cpu"; private const val HOME = "https://m.youtube.com/" }
}
