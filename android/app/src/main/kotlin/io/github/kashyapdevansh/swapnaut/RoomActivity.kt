package io.github.kashyapdevansh.swapnaut

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.format.Formatter
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import android.widget.Toast
import io.github.kashyapdevansh.swapnaut.core.App
import io.github.kashyapdevansh.swapnaut.core.Choice
import io.github.kashyapdevansh.swapnaut.core.Desk
import io.github.kashyapdevansh.swapnaut.core.Field
import io.github.kashyapdevansh.swapnaut.core.HandPointer
import io.github.kashyapdevansh.swapnaut.core.Keyboard
import io.github.kashyapdevansh.swapnaut.core.Lens
import io.github.kashyapdevansh.swapnaut.core.Panel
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
            store.lens ?: Lens.MONSTER, intent.getBooleanExtra(FIT, false), greeting, store.settings) {
            Toast.makeText(this, R.string.cant_draw, Toast.LENGTH_LONG).show(); finish()
        }
        sites = store.sites; view.setSites(sites); if (!intent.hasExtra(OPEN)) view.placeKeys(store.keys(vr))
        if (intent.hasExtra(SHARP)) view.tried = intent.getIntExtra(SHARP, 0)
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
        pages[id] = WebPage(this, WebWindow.W, WebWindow.H, home, url, store.desktop(WebPage.site(url)), if (vr) WebPage.BOX_LETTERS else 100, object : WebPage.Out {
            override fun info(title: String, site: String, loading: Boolean) = view.setPage(id, title, site, loading)
            override fun sign(url: String, icon: Bitmap) { for (s in sites) if (WebPage.site(s.url) == WebPage.site(url)) store.setSign(s.url, icon); icons[WebPage.site(url)] = icon }
            override fun download(url: String, agent: String, about: String?, kind: String?, size: Long) = wantsToSave(url, agent, about, kind, size)
            override fun choose(params: WebChromeClient.FileChooserParams, chosen: ValueCallback<Array<Uri>>) = chooseFile(params, chosen)
            override fun field(f: Field?, n: Int, tapped: Boolean) = view.setField(id, f, n, tapped)
        })
        apps[id] = app; view.open(id, app, place)
    }
    override fun open(app: App) = open(app.url, if (app.id == App.YOUTUBE) store.video ?: app.url else app.url, app.id)
    private val apps = HashMap<Int, String?>(); private var awake = emptySet<Int>()
    private val store by lazy { Store(this) }
    private var greeted = false
    /** What was open the last time comes back now. */
    override fun welcomed() { greeted = true; store.welcomed = true; if (store.settings.on(Choice.KEEP)) store.windows().forEach { (url, app, place) -> open(App.ALL.find { it.id == app }?.url ?: url, url, app, place) } }
    override fun changed(s: Settings) { store.settings = s }
    private var sites = emptyList<App>(); private val icons = HashMap<String, Bitmap>()
    private fun keepSites(all: List<App>) { sites = all; store.sites = all; view.setSites(all) }
    override fun sign(app: App) = store.signOf(app.url)
    override fun about(id: Int): Panel.Site? { val p = pages[id] ?: return null; return Panel.Site(id, WebPage.site(p.url), sites.any { it.url == p.url }, sites.size >= App.MOST, p.large) }
    override fun site(i: Panel.Item, id: Int) {
        val p = pages[id] ?: return; val url = p.url; val host = WebPage.site(url)
        when (i) {
            Panel.Item.KEEP -> if (sites.any { it.url == url }) keepSites(sites.filter { it.url != url }) else if (sites.size < App.MOST) { keepSites(sites + App.own(p.name.ifBlank { host }.take(60), url)); icons[host]?.let { store.setSign(url, it) } }
            Panel.Item.DESKTOP -> { store.desktop(host, !p.large); p.asDesktop(!p.large) }
            Panel.Item.HOME -> p.home()
            else -> Unit
        }
    }
    /** Cookies, sign-ins and all that websites have kept. The user's own list, the box and the settings stay. */
    override fun clear() {
        CookieManager.getInstance().run { removeAllCookies(null); flush() }; WebStorage.getInstance().deleteAllData(); WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
        if (pages.isEmpty()) WebView(this).run { clearCache(true); destroy() } else pages.values.forEach { it.forget() }
        store.forget()
    }

    // A website wants to keep a file on the phone: the user is asked, each time
    private var saving: DownloadManager.Request? = null
    private fun wantsToSave(url: String, agent: String, about: String?, kind: String?, size: Long) {
        if (!url.startsWith("https://")) return view.say(R.string.save_not)
        val name = URLUtil.guessFileName(url, about, kind); val host = WebPage.site(url)
        saving = DownloadManager.Request(Uri.parse(url)).setTitle(name).setMimeType(kind).addRequestHeader("User-Agent", agent).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).apply {
            CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
            // (before Android 10 the shared folder needs a permission of its own: then into the app's)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name) else setDestinationInExternalFilesDir(this@RoomActivity, Environment.DIRECTORY_DOWNLOADS, name)
        }
        view.ask(getString(R.string.save_ask, host), if (size > 0) "$name  ·  ${Formatter.formatShortFileSize(this, size)}" else name)
    }
    override fun answer(yes: Boolean) {
        val r = saving ?: return; saving = null; if (!yes) return
        try { getSystemService(DownloadManager::class.java).enqueue(r); view.say(R.string.save_on) } catch (e: IllegalStateException) { Log.w("Swapnaut", "Download", e); view.say(R.string.save_not) } catch (e: IllegalArgumentException) { Log.w("Swapnaut", "Download", e); view.say(R.string.save_not) }
    }

    // A website wants a file: the phone's own chooser, which needs the screen
    private var chosen: ValueCallback<Array<Uri>>? = null
    private fun chooseFile(params: WebChromeClient.FileChooserParams, to: ValueCallback<Array<Uri>>): Boolean {
        chosen?.onReceiveValue(null); chosen = null
        if (vr) { view.say(R.string.choose_in_hand); return false }
        chosen = to
        return try { @Suppress("DEPRECATION") startActivityForResult(params.createIntent(), FILE); true } catch (_: ActivityNotFoundException) { chosen = null; false }
    }
    @Deprecated("The plain Activity has no other way")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(code, result, data)
        if (code == FILE) { chosen?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data)); chosen = null }
    }

    // Speaking in place of typing: only with the recognizer that works on the phone itself, so no voice goes anywhere
    private var ear: SpeechRecognizer? = null; private var wanted: Boolean? = null
    override fun listen(on: Boolean, hindi: Boolean) {
        if (!on) { ear?.stopListening(); return }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) return deaf(R.string.voice_none)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            if (vr) return deaf(R.string.voice_in_hand)
            wanted = hindi; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MICROPHONE); return
        }
        val how = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (hindi) "hi-IN" else "en-IN")
        ear?.destroy(); ear = SpeechRecognizer.createOnDeviceSpeechRecognizer(this).also { e ->
            e.setRecognitionListener(object : RecognitionListener {
                override fun onResults(r: Bundle?) { view.heard(r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()) }
                override fun onError(code: Int) {
                    Log.i("Swapnaut", "voice: $code")
                    if (code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { e.triggerModelDownload(how); deaf(R.string.voice_load) }
                    else deaf(if (code == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) R.string.voice_none else R.string.voice_not)
                }
                override fun onReadyForSpeech(b: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(v: Float) = Unit
                override fun onBufferReceived(b: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(b: Bundle?) = Unit
                override fun onEvent(t: Int, b: Bundle?) = Unit
            })
            e.startListening(how)
        }
    }
    // (tests over the cable change nothing of the user's)
    override fun placed(p: Keyboard.Place?) { if (!intent.hasExtra(OPEN)) store.keys(vr, p) }
    private fun deaf(why: Int) { view.heard(null); view.say(why) }
    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results); val hindi = wanted ?: return; wanted = null
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) listen(true, hindi) else deaf(R.string.voice_refused)
    }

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
    override fun onPause() { super.onPause(); front = false; if (ear != null) { ear?.destroy(); ear = null; view.heard(null) }; view.quiet(true); pages.values.forEach { it.pause() }; if (next == null) keep() }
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

    companion object { const val VR = "vr"; const val PATTERN = "pattern"; const val CPU = "cpu"; const val SHARP = "sharp"; const val OPEN = "open"; const val FIT = "fit"; const val WELCOME = "welcome"; const val UPRIGHT = "upright"; const val SETTINGS = "settings"; const val REST = "rest"; private const val NEXT = "next"; private const val FILE = 7; private const val MICROPHONE = 8
        private const val PRESS = 600 }      // longer is a hand holding the phone
}
