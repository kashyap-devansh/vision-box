package io.github.kashyapdevansh.swapnaut

import io.github.kashyapdevansh.swapnaut.core.Hold
import android.os.SystemClock
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.text.format.Formatter
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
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
import io.github.kashyapdevansh.swapnaut.core.Call
import io.github.kashyapdevansh.swapnaut.core.Choice
import io.github.kashyapdevansh.swapnaut.core.Cut
import io.github.kashyapdevansh.swapnaut.core.Desk
import io.github.kashyapdevansh.swapnaut.core.Dialer
import io.github.kashyapdevansh.swapnaut.core.Person
import io.github.kashyapdevansh.swapnaut.core.Recent
import io.github.kashyapdevansh.swapnaut.core.Field
import io.github.kashyapdevansh.swapnaut.core.HandPointer
import io.github.kashyapdevansh.swapnaut.core.Keyboard
import io.github.kashyapdevansh.swapnaut.core.Lens
import io.github.kashyapdevansh.swapnaut.core.Panel
import io.github.kashyapdevansh.swapnaut.core.Seat
import io.github.kashyapdevansh.swapnaut.core.Settings
import io.github.kashyapdevansh.swapnaut.core.HeadTrack
import io.github.kashyapdevansh.swapnaut.core.WebWindow
import io.github.kashyapdevansh.swapnaut.gallery.GalleryPage
import io.github.kashyapdevansh.swapnaut.gallery.Photos
import io.github.kashyapdevansh.swapnaut.render.RoomView
import io.github.kashyapdevansh.swapnaut.track.HeadSensor
import io.github.kashyapdevansh.swapnaut.track.RoomCamera
import io.github.kashyapdevansh.swapnaut.web.Page
import io.github.kashyapdevansh.swapnaut.web.WebPage
import java.io.File

/** Your room, for both eyes or in the hand. Only opened once the camera is allowed. */
class RoomActivity : Activity(), DisplayManager.DisplayListener, RoomView.Pages {
    private lateinit var view: RoomView
    private val pages = HashMap<Int, Page>(); private var numbers = 0
    private lateinit var sensor: HeadSensor
    private var vr = false; private val greeting by lazy { intent.getBooleanExtra(WELCOME, false) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // If something fails, the phone must ring again as always
        val before = Thread.getDefaultUncaughtExceptionHandler(); val held = hush; if (before !is Fails) Thread.setDefaultUncaughtExceptionHandler(Fails(held, before))
        state?.getBundle(NEXT)?.let { intent.putExtras(it); intent.removeExtra(SETTINGS); intent.removeExtra(OPEN) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        vr = intent.getBooleanExtra(VR, false)
        // (tests over the cable may ask for one of the three looks; nothing of it is kept)
        val looks = store.settings.let { s -> intent.getStringExtra(CALL)?.firstOrNull { it in '0'..'2' }?.digitToInt()?.let { s.with(Choice.RING, it).with(Choice.TALK, it) } ?: s }.let { if (intent.getBooleanExtra(THIN, false)) it.with(Choice.STYLE, 1) else it }
        val head = HeadTrack()
        sensor = HeadSensor(this, head)
        view = RoomView(this, vr, intent.getBooleanExtra(PATTERN, false), head, RoomCamera(this, ::cameraSays), this, !intent.getBooleanExtra(CPU, false),
            store.lens ?: Lens.MONSTER, intent.getBooleanExtra(FIT, false), greeting, looks) {
            Toast.makeText(this, R.string.cant_draw, Toast.LENGTH_LONG).show(); finish()
        }
        sites = store.sites; view.setSites(sites); view.setUses(store.uses); if (!intent.hasExtra(OPEN)) view.placeKeys(store.keys(vr))
        if (intent.getStringExtra(CALL)?.startsWith("still") == true) view.still = true      // (without the tracking, to compare; still-idle: and Android isn't told to hurry)
        io.github.kashyapdevansh.swapnaut.render.Hurry.wanted = intent.getStringExtra(CALL)?.endsWith("idle") != true
        io.github.kashyapdevansh.swapnaut.track.HandModel.Test.hurried = intent.getStringExtra(CALL) != "calm"
        if (intent.getStringExtra(CALL) == "slip") view.postDelayed({ sensor.nudge(Math.toRadians(4.0)) }, 12_000)      // (our direction is wrong all at once: is it put right?)
        if (intent.hasExtra(SHARP)) view.tried = intent.getIntExtra(SHARP, 0)
        if (intent.getStringExtra(CALL) == "still-freeze") { view.postDelayed({ view.frozen = true }, 9000); view.postDelayed({ view.frozen = false }, 23_000) }
        view.leaving = { hold.far(SystemClock.uptimeMillis()) }
        if (!sensor.available) view.setNote(getString(R.string.no_gyro))
        view.motion = sensor::report; view.nudge = sensor::nudge
        setContentView(view)
        if (intent.getBooleanExtra(REST, false)) view.restSoon()
        val test = intent.getStringExtra(CALL)?.takeIf { !it.startsWith("still") && it != "calm" && it != "slip" }; if (test?.startsWith("page") == true || testDial || test == "hear" || test == "sims" || test?.startsWith("back") == true || test?.startsWith("cinema") == true || pretends || test?.startsWith("menu") == true || test?.startsWith("dino") == true) Unit else if (test != null) { view.setCall(if (test.startsWith("talk")) Call.State.TALKING else Call.State.RINGING, "Asha Verma", "+91 98765 43210"); if (test.endsWith("face")) view.setFace(testFace()) } else if (store.settings.on(Choice.CALLS) && calls.allowed) calls.start()
        // For tests over the cable: several at once
        val urls = intent.getStringArrayExtra(OPEN)
        if (urls != null) urls.forEach { open(it, it, null) }
        else if (!greeting) {
            // As you left it, the one you used first. The menu only comes when it's asked for: the first times we say how
            val there = if (store.settings.on(Choice.KEEP)) store.windows() else emptyList()
            there.forEach { (url, app, place) -> open(App.ALL.find { it.id == app }?.url ?: url, url, app, place) }
            if (there.isEmpty() && !intent.getBooleanExtra(FIT, false) && store.hint()) Toast.makeText(this, R.string.show_palm, Toast.LENGTH_LONG).show()
        }
        // (last: a window that opens closes the settings)
        if (intent.getBooleanExtra(SETTINGS, false)) view.showPanel(if (intent.getStringExtra(CALL)?.startsWith("page") == true) Panel.Page.entries.find { it.name.lowercase() == intent.getStringExtra(CALL)!!.substringAfter('-', "") } ?: Panel.Page.CALLS else null)
        if (test?.startsWith("cinema") == true) {
            // cinema, a page of its controls or seat and its number: cinema-lights, cinema-seat2; cinema-to1: into that hall; cinema-hall1-4-lights: at once in that hall, on that seat, and the page
            val more = test.substringAfter('-', ""); val parts = more.split('-'); val n = more.removePrefix("seat").toIntOrNull(); val to = more.removePrefix("to").toIntOrNull(); val h = parts[0].removePrefix("hall").toIntOrNull()
            if (h != null && parts[0] != "$h") view.startIn(h, parts.getOrNull(1)?.toIntOrNull() ?: Seat.USUAL)
            view.postDelayed({ view.toggleCinema() }, 6000); val page = if (h != null) parts.getOrElse(2) { "" } else more
            if (to != null) view.postDelayed({ view.takeHall(to) }, 16_000) else if (n != null) view.postDelayed({ view.takeSeat(n) }, 16_000) else if (page.isNotEmpty()) view.postDelayed({ view.toggleBooth(page) }, if (h != null) 23_000 else 16_000)
        }
        if (test == "hear") ear.listen(false)
        if (test == "page-tools") view.postDelayed({ view.testTools() }, 4000)
        // gallery, gallery-video, gallery-album, gallery-photo, gallery-cinema; menu, menu-1 (its second page), menu-own
        if (pretends) { open(App.ALL.first { it.id == App.GALLERY }); val more = test!!.substringAfter('-', ""); if (more.isNotEmpty()) view.postDelayed({ (pages[numbers] as? GalleryPage)?.test(more.substringBefore(':'), more.substringAfter(':', "")) }, 5000); if (more.startsWith("hall") || more.startsWith("file:peek")) view.postDelayed({ view.twoFingers() }, 22_000) }
        // dino, dino-come (it comes at once), dino-close (it is before you), dino-debug (it comes, with its ways and feet drawn over it)
        if (test?.startsWith("dino") == true) view.postDelayed({ view.testPlace(test.substringAfter('-', "")) }, 4000)
        if (test?.startsWith("menu") == true) view.postDelayed({ view.showMenu(test.substringAfter('-', "")) }, 5000)
        if (test?.startsWith("back") == true) calls.testBack(test.last().digitToInt())
        if (test == "sims") calls.sims().let { all -> Log.i("Swapnaut", "call: ${all.size} SIMs to choose from, named ${all.count { !it.startsWith("SIM ") }}") }
        if (test == "dialfind") { view.showDial(); view.postDelayed({ view.search("asha") }, 1500) } else if (testDial) view.showDial(Dialer.Tab.entries[(test?.lastOrNull()?.digitToIntOrNull() ?: 0).coerceIn(0, 2)], if (test?.endsWith("2") == true) "2742" else "")
    }

    /** A website in a window of its own. */
    private fun open(home: String, url: String, app: String?, place: Desk.Place? = null) {
        val id = ++numbers
        if (app == App.GALLERY) { pages[id] = gallery(id).also { it.glass(see) }; apps[id] = app; view.open(id, app, place); return }
        pages[id] = WebPage(this, WebWindow.W, WebWindow.H, home, url, app == App.MAPS || store.desktop(WebPage.site(url)), if (vr) WebPage.BOX_LETTERS else 100, object : WebPage.Out {
            override fun info(title: String, site: String, loading: Boolean) = view.setPage(id, title, site, loading)
            override fun sign(url: String, icon: Bitmap) { for (s in sites) if (WebPage.site(s.url) == WebPage.site(url)) store.setSign(s.url, icon); icons.put(WebPage.site(url), icon) }
            override fun download(url: String, agent: String, about: String?, kind: String?, size: Long) = wantsToSave(url, agent, about, kind, size)
            override fun choose(params: WebChromeClient.FileChooserParams, chosen: ValueCallback<Array<Uri>>) = chooseFile(params, chosen)
            override fun field(f: Field?, n: Int, tapped: Boolean) = view.setField(id, f, n, tapped)
            override fun playing(on: Boolean) = view.setPlaying(id, on)
            override fun nowhere() = view.say(R.string.page_nowhere)
        })
        pages[id]?.glass(see); apps[id] = app; view.open(id, app, place)
    }
    override fun open(app: App) { if (!intent.hasExtra(OPEN)) store.used(app.id); open(app.url, if (app.id == App.YOUTUBE) store.video ?: app.url else app.url, app.id) }

    // The user's own photos and videos
    private val pretends get() = intent.getStringExtra(CALL)?.startsWith("gallery") == true
    private fun gallery(id: Int) = GalleryPage(this, WebWindow.W, WebWindow.H, Photos(this, pretends), object : GalleryPage.Out {
        override fun info(title: String) = view.setPage(id, title, "", false)
        override fun playing(on: Boolean) = view.setPlaying(id, on)
        override fun cinema() = view.cinemaWith(id)
        override val inCinema get() = view.inCinema; override val begins get() = view.filmBegins
        override val allowed get() = PHOTOS.any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        override fun ask() { if (vr) view.say(R.string.gallery_in_hand) else requestPermissions(PHOTOS, GALLERY) }
        override fun say(what: Int) = view.say(what)
        override var seen by store::seen
        override fun cutOf(id: Long) = store.cut(id)
        override fun cut(id: Long, c: Cut) = store.cut(id, c)
        override fun reel(c: Cut?, wide: Double, to: ((Surface) -> Unit)?) = view.setReel(id, c, wide, to)
        override fun controls(on: Boolean) = view.setControls(id, on)
        override fun subtitlesOf(id: Long) = store.words(id)?.let { Uri.parse(it) }
        override fun subtitles(chosen: (Uri) -> Unit) {
            if (vr) return view.say(R.string.gallery_words_none); wordsTo = chosen
            try { @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), WORDS) } catch (_: ActivityNotFoundException) { wordsTo = null }
        }
    })
    private var wordsTo: ((Uri) -> Unit)? = null
    private val apps = HashMap<Int, String?>(); private var awake = emptySet<Int>()
    private val store by lazy { Store(this) }
    private var greeted = false
    /** What was open the last time comes back now. */
    override fun welcomed() { greeted = true; store.welcomed = true; if (store.settings.on(Choice.KEEP)) store.windows().forEach { (url, app, place) -> val home = App.ALL.find { it.id == app }?.url ?: url; open(home, if ("spotify.com/embed/" in url || app == App.MAPS && "openstreetmap.org" in url) home else url, app, place) } }
    private val see get() = (if (intent.getBooleanExtra(THIN, false)) store.settings.with(Choice.STYLE, 1) else store.settings).see
    override fun changed(s: Settings) {
        val was = store.settings.on(Choice.CALLS); val hid = store.settings.on(Choice.HUSH); store.settings = s; for (p in pages.values) p.glass(s.see)
        if (!hid && s.on(Choice.HUSH) && Hush.POSSIBLE && !hush.allowed) { if (vr) view.say(R.string.hush_in_hand) else hushSettings() }
        if (was == s.on(Choice.CALLS)) return hush()
        if (!s.on(Choice.CALLS)) calls.end() else if (calls.allowed) calls.start() else if (vr) view.say(R.string.call_in_hand) else requestPermissions(Calls.NEEDS, CALLS)
        hush()
    }
    private val hush by lazy { Hush(this) }
    /** The phone's own banner stays away while the room is here. (In tests over the cable only when asked) */
    private fun hush() { if (front && store.settings.on(Choice.HUSH) && (calls.on && !intent.getBooleanExtra(PATTERN, false) || intent.getStringExtra(CALL) == "hush")) hush.on() else hush.off() }
    private fun hushSettings() = try { startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) } catch (_: ActivityNotFoundException) { view.say(R.string.call_not) }
    private val calls: Calls by lazy { Calls(this, vr, hush, object : Calls.Out {
        override fun call(s: Call.State, name: String?, number: String?) = view.setCall(s, name, number, calls.made).also { talking = s == Call.State.TALKING; loud() }
        override fun face(b: Bitmap?) = view.setFace(b)
        override fun voice(muted: Boolean) = view.setVoice(muted)
        override fun not(why: Int) = if (why == R.string.dial_not) view.notDialled(why) else view.say(why)
    }) }
    private fun testFace() = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).also { b -> val c = android.graphics.Canvas(b); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); c.drawColor(0xffd9a05b.toInt()); p.color = 0xff1f5a57.toInt(); c.drawCircle(150f, 420f, 130f, p); p.color = 0xffbd7a4c.toInt(); c.drawCircle(150f, 190f, 75f, p) }
    private val people by lazy { People(this) }; private val testDial get() = intent.getStringExtra(CALL)?.startsWith("dial") == true
    override fun people() {
        if (testDial) return view.setPeople(PRETEND, PRETEND.take(5).mapIndexed { i, p -> Recent(p.number, null, Recent.Kind.entries[i % 3], System.currentTimeMillis() - i * i * 9_000_000L) } + Recent("+91 90000 12345", null, Recent.Kind.MISSED, System.currentTimeMillis() - 400_000_000L), false, listOf("Airtel", "Jio"))
        // (with the phone in the hand it can be allowed now)
        val missing = Calls.NEEDS.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }; if (missing && !vr && !intent.getBooleanExtra(PATTERN, false)) requestPermissions(Calls.NEEDS, PEOPLE)
        look()
    }
    /** Who there is, as far as it may be looked at. Asks nothing: an answer to a question must not bring the next one. */
    private fun look() {
        val refused = checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED && checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED
        people.later { val all = people.all(); val recents = people.recents(); val sims = calls.sims(); view.setPeople(all, recents, refused, sims) }
    }
    // The phone's own volume: of what's playing, or of the voice while you talk
    private val audio by lazy { getSystemService(AudioManager::class.java) }; private var talking = false
    private val stream get() = if (talking) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
    override fun loud() { val s = stream; val low = audio.getStreamMinVolume(s); view.setVolume((audio.getStreamVolume(s) - low).toDouble() / (audio.getStreamMaxVolume(s) - low).coerceAtLeast(1)) }
    override fun volume(v: Double, done: Boolean) {
        val s = stream; val low = audio.getStreamMinVolume(s); val n = low + Math.round(v * (audio.getStreamMaxVolume(s) - low)).toInt()
        try { if (n != audio.getStreamVolume(s)) audio.setStreamVolume(s, n, 0) } catch (e: SecurityException) { Log.w("Swapnaut", "volume (${e.javaClass.simpleName})") }
        // (what the phone made of it: not every one lets it be as loud as you like)
        if (done) loud()
    }
    override fun photo(of: String) = people.photo(of, view::photoCame)
    override fun dial(number: String, name: String?, sim: Int) { if (testDial) return view.notDialled(R.string.dial_not); val why = calls.place(number, name, sim); if (why != 0) view.notDialled(why) }
    override fun call(b: Call.Button) { if (!calls.press(b)) view.say(R.string.call_not) }
    private var sites = emptyList<App>(); private val icons = android.util.LruCache<String, Bitmap>(40)
    private fun keepSites(all: List<App>) { sites = all; store.sites = all; view.setSites(all) }
    override fun sign(app: App) = store.signOf(app.url)
    override fun about(id: Int): Panel.Site? { val p = pages[id] as? WebPage ?: return null; return Panel.Site(id, WebPage.site(p.url), sites.any { it.url == p.url }, sites.size >= App.MOST, p.large) }
    override fun site(i: Panel.Item, id: Int) {
        val p = pages[id] as? WebPage ?: return; val url = p.url; val host = WebPage.site(url)
        when (i) {
            Panel.Item.KEEP -> if (sites.any { it.url == url }) keepSites(sites.filter { it.url != url }) else if (sites.size < App.MOST) { keepSites(sites + App.own(p.name.ifBlank { host }.take(60), url)); icons[host]?.let { store.setSign(url, it) } }
            Panel.Item.DESKTOP -> { if (apps[id] != App.MAPS) store.desktop(host, !p.large)      // (Maps always begins large: nothing asks for its app, and it has + and -. Google's search is the same site and stays small)
                 p.asDesktop(!p.large) }
            Panel.Item.HOME -> p.home()
            else -> Unit
        }
    }
    /** Cookies, sign-ins and all that websites have kept. The user's own list, the box and the settings stay. */
    override fun clear() {
        // (in this order: no page may write anything while it's cleared, and none begins again before the cookies are really gone)
        val webs = pages.values.filterIsInstance<WebPage>(); webs.forEach { it.halt() }; store.forget(); var done = false
        fun begin() {
            if (done || isDestroyed) return; done = true; val c = CookieManager.getInstance(); c.flush()
            WebStorage.getInstance().deleteAllData(); WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
            if (webs.isEmpty()) WebView(this).run { clearCache(true); destroy() } else webs.forEach { it.forget() }
            store.forget(); if (c.hasCookies()) Log.w("Swapnaut", "Cookies left after clearing")
        }
        CookieManager.getInstance().removeAllCookies { begin() }; view.postDelayed(::begin, 3000)
    }

    // A website wants to keep a file on the phone: the user is asked, each time
    private var saving: DownloadManager.Request? = null
    private fun wantsToSave(url: String, agent: String, about: String?, kind: String?, size: Long) {
        if (!url.startsWith("https://")) return view.say(R.string.save_not)
        // (one question at a time: an answer must never be meant for another file)
        if (saving != null) return Log.i("Swapnaut", "A second file while asking: not now").let { }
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
        if (code == WORDS) { val to = wordsTo; wordsTo = null; val u = data?.data; if (result == RESULT_OK && u != null && to != null) { try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) { }; to(u) } }
        // (only what another app hands over, never a path, nor anything of our own)
        if (code == FILE) { val to = chosen; chosen = null; to?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data)?.filter { it.scheme == "content" && it.authority?.startsWith(packageName) == false }?.takeIf { it.isNotEmpty() }?.toTypedArray()) }
    }

    // Speaking in place of typing: only with the recognizer that works on the phone itself, or with Google's, asked to do it without the internet
    private var wanted: Boolean? = null
    private val ear by lazy { Ear(this, if (intent.getStringExtra(CALL) == "hear") File("/data/local/tmp/swapnaut/say.pcm") else null) { text, why -> if (text != null) view.heard(text) else deaf(why) } }
    override fun listen(on: Boolean, hindi: Boolean) {
        if (!on) return ear.stop()
        if (!ear.possible) return deaf(R.string.voice_none)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            if (vr) return deaf(R.string.voice_in_hand)
            wanted = hindi; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MICROPHONE); return
        }
        ear.listen(hindi)
    }
    // (tests over the cable change nothing of the user's)
    override fun placed(p: Keyboard.Place?) { if (!intent.hasExtra(OPEN)) store.keys(vr, p) }
    private fun deaf(why: Int) { view.heard(null); view.say(why) }
    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == GALLERY) { pages.values.filterIsInstance<GalleryPage>().forEach { it.reload() }; return }
        if (code == PEOPLE) { if (calls.allowed && store.settings.on(Choice.CALLS)) { calls.start(); hush() }; if (results.any { it == PackageManager.PERMISSION_GRANTED }) look(); return }
        if (code == CALLS) { if (calls.allowed) { calls.start(); hush() } else view.say(R.string.call_refused); return }
        val hindi = wanted ?: return; wanted = null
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
    private fun cameraSays(s: RoomCamera.State) = view.setStopped(when (s) {
        RoomCamera.State.RUNNING -> null
        RoomCamera.State.NONE -> getString(R.string.camera_none)
        RoomCamera.State.BUSY -> getString(R.string.camera_busy)
        RoomCamera.State.BLOCKED -> getString(R.string.camera_blocked)
        RoomCamera.State.FAILED -> getString(R.string.camera_failed)
    })

    override fun onStart() {
        super.onStart()
        // (away in the settings, or anywhere: other photos may be looked at now, and there may be new ones)
        pages.values.forEach { (it as? GalleryPage)?.reload() }
        if (intent.getBooleanExtra(PATTERN, false) && intent.getBooleanExtra(UPRIGHT, false)) sensor.hold(90) else sensor.start()
        getSystemService(DisplayManager::class.java).registerDisplayListener(this, null); turned()
    }

    override fun onStop() {
        super.onStop()
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(this)
        sensor.stop()
    }

    override fun onResume() { super.onResume(); front = true; calls.front = true; hush(); view.quiet(false); pages.forEach { (id, p) -> if (awake.isEmpty() || id in awake) p.resume() else p.sleep() } }
    override fun onPause() { super.onPause(); front = false; hold.cancel(); view.removeCallbacks(leave); calls.front = false; hush(); if (ear.busy) { ear.end(); view.heard(null) }; view.finger(HandPointer.Event.CANCEL, 0f, 0f); view.quiet(true); pages.values.forEach { it.pause() }; if (next == null) keep() }
    override fun onDestroy() { super.onDestroy(); chosen?.onReceiveValue(null); chosen = null; wordsTo = null; saving = null; calls.end(); calls.close(); people.end(); pages.values.forEach { it.close() }; view.end() }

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
            // (the first finger left, another is still there: that one isn't where the first was)
            MotionEvent.ACTION_POINTER_UP -> if (e.actionIndex == 0) view.finger(HandPointer.Event.CANCEL, e.x, e.y)
        }
        return true
    }

    // In the box nothing can tap the screen, but the volume buttons can be reached
    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (!vr || (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN)) return super.onKeyDown(code, e)
        if (e.repeatCount == 0 && hold.down(code, SystemClock.uptimeMillis())) view.postDelayed(leave, Hold.LONG)
        return true
    }
    // (shortly: as ever, but when it's let go; held: out of the room, without hands and without looking)
    override fun onKeyUp(code: Int, e: KeyEvent): Boolean {
        if (!vr || (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN)) return super.onKeyUp(code, e)
        val short = hold.up(code, SystemClock.uptimeMillis()); if (hold.free) view.removeCallbacks(leave)
        when (short) { KeyEvent.KEYCODE_VOLUME_UP -> view.toggleMenu(); KeyEvent.KEYCODE_VOLUME_DOWN -> view.toFront() }
        return true
    }
    private val hold = Hold(); private val leave = Runnable { if (!hold.free) { hold.cancel(); Log.i("Swapnaut", "Left with a key"); finish() } }

    private class Fails(private val hush: Hush, private val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler { override fun uncaughtException(t: Thread, e: Throwable) { hush.off(); next?.uncaughtException(t, e) } }

    companion object { const val CALL = "call"; const val THIN = "thin"; private const val CALLS = 7; private const val PEOPLE = 8; private const val GALLERY = 9; private const val WORDS = 10; private val PHOTOS = if (Build.VERSION.SDK_INT >= 34) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) else if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE); const val VR = "vr"; const val PATTERN = "pattern"; const val CPU = "cpu"; const val SHARP = "sharp"; const val OPEN = "open"; const val FIT = "fit"; const val WELCOME = "welcome"; const val UPRIGHT = "upright"; const val SETTINGS = "settings"; const val REST = "rest"; private const val NEXT = "next"; private const val FILE = 7; private const val MICROPHONE = 8
        private val PRETEND = listOf("Asha Verma", "Ravi Kumar", "Meera Joshi", "Papa", "Kabir Singh", "Neha Gupta", "Arjun Rao", "Dadi", "Kiran Asha").mapIndexed { i, n -> Person(n, "+91 98765 4321$i", i == 0) }
        private const val PRESS = 600 }      // longer is a hand holding the phone
}
