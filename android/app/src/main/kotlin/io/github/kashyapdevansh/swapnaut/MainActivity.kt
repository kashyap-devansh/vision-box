package io.github.kashyapdevansh.swapnaut

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import io.github.kashyapdevansh.swapnaut.core.App

/** The start screen: full screen, landscape, the screen stays on. */
class MainActivity : Activity() {
    private var vr = true; private var fit = false; private var welcome = false; private var choose = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        vr = state?.getBoolean(RoomActivity.VR) ?: true
        setContentView(R.layout.main)
        findViewById<TextView>(R.id.version).text = version()
        findViewById<View>(R.id.about).setOnClickListener { about() }
        findViewById<View>(R.id.box).setOnClickListener { fit = store.lens == null; if (store.safe) enter(true) else safety { enter(true) } }
        findViewById<View>(R.id.sites).setOnClickListener { sites() }
        findViewById<View>(R.id.welcome).setOnClickListener { welcome = true; fit = false; enter(false) }
        findViewById<View>(R.id.fit).setOnClickListener { fit = true; enter(true) }
        findViewById<View>(R.id.choose).setOnClickListener { choose = true; fit = false; welcome = false; enter(false) }
        findViewById<View>(R.id.hand).setOnClickListener { fit = false; enter(false) }
        // For tests over the cable: straight in, with a drawn grid in place of the camera
        fit = intent.getBooleanExtra(RoomActivity.FIT, false); welcome = intent.getBooleanExtra(RoomActivity.WELCOME, false); choose = intent.getBooleanExtra(RoomActivity.SETTINGS, false)
        if (state == null && intent.getBooleanExtra(TEST, false)) enter(intent.getBooleanExtra(RoomActivity.VR, true))
        if (state == null && intent.hasExtra(RoomActivity.PATTERN)) open(intent.getBooleanExtra(RoomActivity.VR, true), true)
    }

    private val store by lazy { Store(this) }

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
        startActivity(Intent(this, RoomActivity::class.java).putExtra(RoomActivity.VR, vr).putExtra(RoomActivity.PATTERN, pattern).putExtra(RoomActivity.FIT, fit).putExtra(RoomActivity.UPRIGHT, intent.getBooleanExtra(RoomActivity.UPRIGHT, false)).putExtra(RoomActivity.WELCOME, welcome || !store.welcomed && !pattern && !choose).putExtra(RoomActivity.SETTINGS, choose).putExtra(RoomActivity.REST, pattern && intent.getBooleanExtra(RoomActivity.REST, false)).also { welcome = false; choose = false }
            .putExtra(RoomActivity.CPU, intent.getBooleanExtra(RoomActivity.CPU, false)).apply { if (intent.hasExtra(RoomActivity.SHARP)) putExtra(RoomActivity.SHARP, intent.getIntExtra(RoomActivity.SHARP, 0).coerceIn(0, 2)); intent.getStringArrayExtra(RoomActivity.OPEN)?.let { putExtra(RoomActivity.OPEN, it) } })

    /** Before the box goes on for the first time. */
    private fun safety(then: () -> Unit) {
        val d = Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen); d.setContentView(R.layout.safety); d.window?.hideBars()
        d.findViewById<View>(R.id.ready).setOnClickListener { store.safe = true; d.dismiss(); then() }
        d.show()
    }

    /** The user's own websites: with the phone in the hand an address can be typed. */
    private fun sites() {
        val all = store.sites
        val box = EditText(this).apply { setHint(R.string.own_hint); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; isSingleLine = true; setTextColor(getColor(R.color.text)) }
        AlertDialog.Builder(this).setTitle(R.string.own).setView(box).setItems(all.map { getString(R.string.own_remove, it.name) }.toTypedArray()) { _, i -> store.sites = all - all[i]; sites() }
            .setPositiveButton(R.string.own_add) { _, _ ->
                val url = App.address(box.text.toString())
                if (url == null) Toast.makeText(this, R.string.own_wrong, Toast.LENGTH_LONG).show()
                else if (all.size >= App.MOST) Toast.makeText(this, R.string.site_full, Toast.LENGTH_LONG).show()
                else if (all.none { it.url == url }) store.sites = all + App.own(url.removePrefix("https://").removePrefix("www.").trimEnd('/').take(60), url)
                sites()
            }.setNegativeButton(R.string.close, null).show()
    }

    private fun version() = getString(R.string.version, BuildConfig.VERSION_NAME, BuildConfig.COMMIT)

    private fun about() {
        val credits = assets.open("CREDITS.md").bufferedReader().use { it.readText() }
        AlertDialog.Builder(this)
            .setTitle(R.string.about)
            .setMessage(version() + "\n\n" + getString(R.string.about_safe_is) + "\n\n" + credits)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    private companion object { const val CAMERA = 1; const val TEST = "test" }
}
