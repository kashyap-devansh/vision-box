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
import com.google.ar.core.ArCoreApk
import com.google.ar.core.exceptions.UnavailableException
import io.github.kashyapdevansh.swapnaut.core.App
import io.github.kashyapdevansh.swapnaut.core.Choice

/** The start screen: full screen, landscape, the screen stays on. */
class MainActivity : Activity() {
    private var vr = true; private var fit = false; private var welcome = false; private var choose = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        vr = state?.getBoolean(RoomActivity.VR) ?: true; ArCoreApk.getInstance().checkAvailability(this)      // (the first answer takes a while)
        setContentView(R.layout.main)
        findViewById<TextView>(R.id.version).text = version()
        findViewById<View>(R.id.about).setOnClickListener { about() }
        findViewById<View>(R.id.box).setOnClickListener { fit = false; if (store.safe) calls { hush { over { enter(true) } } } else safety { calls { hush { over { enter(true) } } } } }
        findViewById<View>(R.id.sites).setOnClickListener { sites() }
        findViewById<View>(R.id.welcome).setOnClickListener { welcome = true; fit = false; enter(false) }
        findViewById<View>(R.id.fit).setOnClickListener { fit = true; enter(true) }
        findViewById<View>(R.id.choose).setOnClickListener { choose = true; fit = false; welcome = false; enter(false) }
        findViewById<View>(R.id.hand).setOnClickListener { fit = false; enter(false) }
        // For tests over the cable: straight in, with a drawn grid in place of the camera. Anybody can start this page: what comes with it only counts then
        if (!Tests.on) intent.replaceExtras(null as Bundle?)
        fit = intent.getBooleanExtra(RoomActivity.FIT, false); welcome = intent.getBooleanExtra(RoomActivity.WELCOME, false); choose = intent.getBooleanExtra(RoomActivity.SETTINGS, false)
        if (state == null && intent.getBooleanExtra(TEST, false)) enter(intent.getBooleanExtra(RoomActivity.VR, true))
        if (state == null && intent.hasExtra(RoomActivity.PATTERN)) open(intent.getBooleanExtra(RoomActivity.VR, true), true)
    }

    private val store by lazy { Store(this) }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putBoolean(RoomActivity.VR, vr) }

    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) window.hideBars() }

    private fun enter(vr: Boolean) {
        this.vr = vr
        if (vr && !fit && walks()) return
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open(vr, false)
        else requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == CALLS) return hush { over { enter(true) } }      // (whatever the answer was)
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
            .putExtra(RoomActivity.THIN, intent.getBooleanExtra(RoomActivity.THIN, false)).putExtra(RoomActivity.CPU, intent.getBooleanExtra(RoomActivity.CPU, false)).apply { intent.getStringExtra(RoomActivity.CALL)?.let { putExtra(RoomActivity.CALL, it) }; if (intent.hasExtra(RoomActivity.SHARP)) putExtra(RoomActivity.SHARP, intent.getIntExtra(RoomActivity.SHARP, 0).coerceIn(0, 2)); intent.getStringArrayExtra(RoomActivity.OPEN)?.let { putExtra(RoomActivity.OPEN, it) } })

    /** Before the box goes on for the first time. */
    private fun safety(then: () -> Unit) {
        val d = Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen); d.setContentView(R.layout.safety); d.window?.hideBars()
        d.findViewById<View>(R.id.ready).setOnClickListener { store.safe = true; d.dismiss(); then() }
        d.show()
    }

    /** Once, while the screen can still be tapped: may calls be answered in the box? */
    private fun calls(then: () -> Unit) {
        // (who allowed calls before they could be made here: Android asks at most twice, and mostly not at all)
        if (store.settings.on(Choice.CALLS) && Calls.allowed(this) && checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), CALLS)
        if (store.askedCalls || !store.settings.on(Choice.CALLS) || Calls.allowed(this) || !Calls.possible(this)) return then()
        AlertDialog.Builder(this).setTitle(R.string.call_ask).setMessage(R.string.call_ask_why).setPositiveButton(R.string.call_ask_yes) { _, _ -> store.askedCalls = true; requestPermissions(Calls.NEEDS, CALLS) }
            .setNegativeButton(R.string.call_ask_no) { _, _ -> store.askedCalls = true; then() }.show()
    }

    /** Once too: may the phone's own banner stay away? For that a switch in the phone's settings is needed. */
    private fun hush(then: () -> Unit) {
        if (store.askedHush || !Hush.POSSIBLE || !store.settings.on(Choice.CALLS) || !store.settings.on(Choice.HUSH) || !Calls.allowed(this) || Hush(this).allowed) return then()
        AlertDialog.Builder(this).setTitle(R.string.hush_ask).setMessage(R.string.hush_ask_why).setPositiveButton(R.string.hush_ask_yes) { _, _ -> store.askedHush = true
            try { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) } catch (_: android.content.ActivityNotFoundException) { then() } }
            .setNegativeButton(R.string.call_ask_no) { _, _ -> store.askedHush = true; then() }.show()
    }
    /** And once: may we come back before the phone's own call screen? */
    private fun over(then: () -> Unit) {
        if (store.askedOver || !store.settings.on(Choice.CALLS) || !Calls.allowed(this) || Settings.canDrawOverlays(this)) return then()
        AlertDialog.Builder(this).setTitle(R.string.over_ask).setMessage(R.string.over_ask_why).setPositiveButton(R.string.hush_ask_yes) { _, _ -> store.askedOver = true
            try { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", packageName, null))) } catch (_: android.content.ActivityNotFoundException) { then() } }
            .setNegativeButton(R.string.call_ask_no) { _, _ -> store.askedOver = true; then() }.show()
    }
    /** Once: what tells the app where you are in the room comes from the Play Store, if it isn't there yet. True: the user is being asked. */
    private fun walks(): Boolean {
        if (store.askedWalks && store.toldWalks || !store.settings.on(Choice.STAY)) return false
        val a = ArCoreApk.getInstance().checkAvailability(this); 
        // (already on the phone: then only what it is, once, before it's used)
        if ((a == ArCoreApk.Availability.SUPPORTED_INSTALLED || a.isUnknown) && !store.toldWalks && !intent.hasExtra(TEST)) { links(AlertDialog.Builder(this).setTitle(R.string.walk_told).setMessage(arcore(R.string.walk_told_why)).setOnCancelListener { }
            .setNegativeButton(R.string.walk_told_no) { _, _ -> store.toldWalks = true; store.settings = store.settings.with(Choice.STAY, 0); enter(vr) }.setPositiveButton(R.string.walk_told_yes) { _, _ -> store.toldWalks = true; enter(vr) }.show()); return true }
        if (a != ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED && a != ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD) return false
        fun on() { store.askedWalks = true; enter(vr) }
        if (store.askedWalks) return false
        links(AlertDialog.Builder(this).setTitle(R.string.walk_ask).setMessage(arcore(R.string.walk_ask_why)).setOnCancelListener { }.setNegativeButton(R.string.call_ask_no) { _, _ -> on() }
            .setPositiveButton(R.string.walk_ask_yes) { _, _ -> store.askedWalks = true; store.toldWalks = true; try { if (ArCoreApk.getInstance().requestInstall(this, true) == ArCoreApk.InstallStatus.INSTALLED) enter(vr) } catch (_: UnavailableException) { enter(vr) } }.show())
        return true
    }
    /** Google's own words about it, with the links that belong to them. */
    private fun arcore(before: Int) = android.text.SpannableStringBuilder(getString(before)).append("\n\n").append(android.text.Html.fromHtml(getString(R.string.arcore_is), android.text.Html.FROM_HTML_MODE_COMPACT))
    private fun links(d: AlertDialog) { d.findViewById<android.widget.TextView>(android.R.id.message)?.movementMethod = android.text.method.LinkMovementMethod.getInstance() }
    /** Here no room is on the screen: calls come as always, whatever happened before. */
    override fun onResume() { super.onResume(); Hush(this).off() }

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
        links(AlertDialog.Builder(this)
            .setTitle(R.string.about)
            .setMessage(android.text.SpannableStringBuilder(version() + "\n\n" + getString(R.string.about_safe_is) + "\n\n").append(android.text.Html.fromHtml(getString(R.string.arcore_is), android.text.Html.FROM_HTML_MODE_COMPACT)).append("\n\n" + credits))
            .setPositiveButton(R.string.close, null)
            .show())
    }

    private companion object { const val CAMERA = 1; const val CALLS = 2; const val TEST = "test" }
}
