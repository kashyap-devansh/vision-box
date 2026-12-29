package io.github.kashyapdevansh.swapnaut

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.TextView

/** The start screen: full screen, landscape, the screen stays on. */
class MainActivity : Activity() {
    private var vr = true

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        vr = state?.getBoolean(RoomActivity.VR) ?: true
        setContentView(R.layout.main)
        findViewById<TextView>(R.id.version).text = version()
        findViewById<View>(R.id.about).setOnClickListener { about() }
        findViewById<View>(R.id.box).setOnClickListener { enter(true) }
        findViewById<View>(R.id.hand).setOnClickListener { enter(false) }
        // For tests over the cable: straight in, with a drawn grid in place of the camera
        if (state == null && intent.getBooleanExtra(TEST, false)) enter(intent.getBooleanExtra(RoomActivity.VR, true))
        if (state == null && intent.hasExtra(RoomActivity.PATTERN)) open(intent.getBooleanExtra(RoomActivity.VR, true), true)
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putBoolean(RoomActivity.VR, vr) }

    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) window.hideBars() }

    private fun enter(vr: Boolean) {
        this.vr = vr
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open(vr, false)
        else requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code != CAMERA || results.isEmpty()) return
        if (results[0] == PackageManager.PERMISSION_GRANTED) return open(vr, false)
        val dialog = AlertDialog.Builder(this).setMessage(R.string.camera_why).setNegativeButton(R.string.close, null)
        // Refused for good: Android won't ask again, only its settings can change it
        if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) dialog.setPositiveButton(R.string.again) { _, _ -> enter(vr) }
        else dialog.setPositiveButton(R.string.settings) { _, _ -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
        dialog.show()
    }

    private fun open(vr: Boolean, pattern: Boolean) =
        startActivity(Intent(this, RoomActivity::class.java).putExtra(RoomActivity.VR, vr).putExtra(RoomActivity.PATTERN, pattern)
            .putExtra(RoomActivity.CPU, intent.getBooleanExtra(RoomActivity.CPU, false)).apply { intent.getStringArrayExtra(RoomActivity.OPEN)?.let { putExtra(RoomActivity.OPEN, it) } })

    private fun version() = getString(R.string.version, BuildConfig.VERSION_NAME, BuildConfig.COMMIT)

    private fun about() {
        val credits = assets.open("CREDITS.md").bufferedReader().use { it.readText() }
        AlertDialog.Builder(this)
            .setTitle(R.string.about)
            .setMessage(version() + "\n\n" + credits)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    private companion object { const val CAMERA = 1; const val TEST = "test" }
}
