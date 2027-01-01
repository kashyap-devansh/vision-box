package io.github.kashyapdevansh.swapnaut.render

import io.github.kashyapdevansh.swapnaut.core.Watch
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.RequiresApi
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.Tests
import io.github.kashyapdevansh.swapnaut.core.App
import io.github.kashyapdevansh.swapnaut.core.Beat
import io.github.kashyapdevansh.swapnaut.core.Booth
import io.github.kashyapdevansh.swapnaut.core.CameraAngle
import io.github.kashyapdevansh.swapnaut.core.Call
import io.github.kashyapdevansh.swapnaut.core.Clock
import io.github.kashyapdevansh.swapnaut.core.Pace
import io.github.kashyapdevansh.swapnaut.core.Choice
import io.github.kashyapdevansh.swapnaut.core.Desk
import io.github.kashyapdevansh.swapnaut.core.Dinosaurs
import io.github.kashyapdevansh.swapnaut.core.Field
import io.github.kashyapdevansh.swapnaut.core.Fit
import io.github.kashyapdevansh.swapnaut.core.HandPointer
import io.github.kashyapdevansh.swapnaut.core.HeadTrack
import io.github.kashyapdevansh.swapnaut.core.Keyboard
import io.github.kashyapdevansh.swapnaut.core.Cut
import io.github.kashyapdevansh.swapnaut.core.Lens
import io.github.kashyapdevansh.swapnaut.core.PageTouch
import io.github.kashyapdevansh.swapnaut.core.Dialer
import io.github.kashyapdevansh.swapnaut.core.Panel
import io.github.kashyapdevansh.swapnaut.core.Quat
import io.github.kashyapdevansh.swapnaut.core.Person
import io.github.kashyapdevansh.swapnaut.core.Recent
import io.github.kashyapdevansh.swapnaut.core.Cinema
import io.github.kashyapdevansh.swapnaut.core.Hall
import io.github.kashyapdevansh.swapnaut.core.Seat
import io.github.kashyapdevansh.swapnaut.core.Settings
import io.github.kashyapdevansh.swapnaut.core.ViewSetup
import io.github.kashyapdevansh.swapnaut.core.WebWindow
import io.github.kashyapdevansh.swapnaut.core.Welcome
import io.github.kashyapdevansh.swapnaut.core.Words
import io.github.kashyapdevansh.swapnaut.track.HandModel
import io.github.kashyapdevansh.swapnaut.track.RoomCamera
import io.github.kashyapdevansh.swapnaut.web.Page
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** The place on the screen the room is drawn on, and the thread that draws it: 60 frames a second. */
@SuppressLint("ViewConstructor")
class RoomView(context: Context, private val vr: Boolean, private val pattern: Boolean, private val head: HeadTrack, private val roomCamera: RoomCamera, private val pages: Pages, private val useGpu: Boolean, private var lens: Lens, fitting: Boolean, private val greeting: Boolean, settings: Settings, private val onFail: () -> Unit) : SurfaceView(context), SurfaceHolder.Callback {
    private val thread = HandlerThread("draw", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY).also { it.start() }
    private val gl = Handler(thread.looper)
    private val fresh = AtomicBoolean(false)     // the camera has a new picture
    private val power = context.getSystemService(PowerManager::class.java)
    private val bar = BarDrawing(context)
    @Volatile private var hands: HandModel? = null
    @Volatile private var handsFail = false

    // Below: only on the drawing thread
    private var egl: Egl? = null
    private var renderer: RoomRenderer? = null
    private val desk: Desk = Desk(object : Desk.Out {
        override fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long) { val up = t - SystemClock.elapsedRealtime() + SystemClock.uptimeMillis(); post { pages[w.id]?.touch(a, u, v, up) } }
        override fun back(w: WebWindow) { post { pages[w.id]?.back() } }
        override fun reload(w: WebWindow) { post { pages[w.id]?.reload() } }
        override fun closed(w: WebWindow) { keep(w); val s = papers.remove(w.id); val r = renderer; val l = r?.layers?.remove(w.id); infos.remove(w.id); post { films.remove(w.id)?.release(); pages.closed(w.id); s?.release(); gl.post { if (renderer === r) l?.close() else l?.page?.release() } } }   // (drawing begun anew meanwhile: its textures' numbers are others' now)
        override fun buzz() = tick.buzz()
        override fun place(on: Boolean) { if (on) enter() }
        override fun hold(id: Int, on: Boolean) { post { pages[id]?.hold(on) } }
        override fun stir(id: Int, on: Boolean) { post { pages[id]?.stir(on) } }
        override fun cinema(on: Boolean, opening: Boolean) { post { this@RoomView.cinema(on, opening && desk.panel.now.on(Choice.SOUNDS)) } }
        override fun seat(n: Int) { hall(n) }
        override fun noSeat() { hallAsk.incrementAndGet(); say(R.string.seat_not); if (hallHere != desk.cinema.hall to desk.cinema.seat) hall(desk.cinema.seat) }
        override fun again() { post { this@RoomView.sound(desk.panel.now.on(Choice.SOUNDS), Cinema.SEAT) } }
        override fun open(app: App) { post { pages.open(app) } }
        override fun changed(s: Settings) { roomCamera.sharp(sharpness(s)); roomCamera.walks(s.on(Choice.STAY) && !still); tick.strength = s[Choice.BUZZ]; if (s.on(Choice.BUZZ)) tick.buzz(); post { pages.changed(s) } }
        override fun again(i: Panel.Item) { post { pages.again(i == Panel.Item.FIT) } }
        override fun rest() { tick.thud(); restDrawn = false; if (desk.panel.now.on(Choice.SOUNDS)) post { if (muffled) return@post; cue?.release(); cue = MediaPlayer.create(context, R.raw.first_land)?.apply { setOnCompletionListener { it.release(); if (cue === it) cue = null }; start() } } }
        override fun full() = say(R.string.full)
        override fun more(w: WebWindow) { if (w.id > 0) post { pages.about(w.id)?.let { s -> gl.post { if (desk.windows.any { it.id == s.id && !it.closing }) desk.showSite(s) } } } }
        override fun site(i: Panel.Item, id: Int) { post { pages.site(i, id); if (i != Panel.Item.HOME) pages.about(id)?.let { s -> gl.post { if (desk.panel.page == Panel.Page.SITE) desk.panel.about(s) } } } }
        override fun answer(yes: Boolean) { post { pages.answer(yes) } }
        override fun clear() { post { pages.clear() } }
        override fun call(b: Call.Button) { post { pages.call(b) } }
        override fun loud() { post { pages.loud() } }
        override fun volume(v: Double, done: Boolean) { post { pages.volume(v, done) } }
        override fun people() { post { pages.people() } }
        override fun dial(number: String, name: String?, sim: Int) { post { pages.dial(number, name, sim) } }
        override fun type(id: Int, e: Keyboard.Edit, n: Int) { post { pages[id]?.type(e, n) } }
        override fun enter(id: Int) { post { pages[id]?.enter() } }
        override fun typed(id: Int, left: Boolean) { post { pages[id]?.typed(left) } }
        override fun listen(on: Boolean, hindi: Boolean) { post { pages.listen(on, hindi) } }
        override fun placed(p: Keyboard.Place?) { post { pages.placed(p) } }
        override fun note(what: String) { notes += " $what" }
        override fun turned(e: HandPointer.Event, late: Long) { pinches.append(if (e == HandPointer.Event.DOWN) " [" else " ]").append(late); if (e != HandPointer.Event.DOWN) pinches.append('~').append(desk.moved.toInt()) }
    }, if (vr) 1.0 else 0.64, 2.0, if (vr) 0.9 else 0.86)
    private val tick = Tick(context).also { it.strength = settings[Choice.BUZZ] }
    init { desk.set(settings) }
    private val board = BoardDrawing(context); private var keysState = 0; private var topState = 0; private var hotKey: Keyboard.Key? = null; private var hotState = 0
    // (reading and sorting the words takes a moment: not on the way to the first picture)
    init { Thread({ fun list(id: Int) = Words(resources.openRawResource(id).bufferedReader().readLines())
        val a = list(R.raw.words_en); val b = list(R.raw.words_hi); gl.post { desk.keys.latin = a; desk.keys.devanagari = b } }, "words").start() }
    private fun drawKeys(r: RoomRenderer) {
        val k = desk.keys; if (k.sheet.shown.x < 0.01) return
        val color = desk.panel.now[Choice.COLOUR]
        val s = (k.keysState * 8 + color) * 2 + (if (board.thin) 1 else 0); if (s != keysState) { keysState = s; r.setKeys(board.keys(k, RoomRenderer.FULL[color])) }
        val t = k.topState * 4 + (if (k.listening) 1 else 0) + (if (board.thin) 2 else 0); if (t != topState) { topState = t; r.setTop(board.top(k)) }
        val h = k.lit; if (h != null && (h !== hotKey || hotState != k.keysState * 31 + k.topState)) { hotKey = h; hotState = k.keysState * 31 + k.topState; r.setHot(board.hot(k, h)) }
    }
    /** The text box of a page; and what was heard. */
    fun setField(id: Int, f: Field?, n: Int, tapped: Boolean) { gl.post { desk.field(id, f, n, tapped) } }
    /** What the phone says about calls, and who it is. */
    fun setCall(s: Call.State, who: String?, number: String? = null, made: Boolean = false) { gl.post { desk.call.made = made; if (s == Call.State.TALKING && desk.dial.calling) desk.dial.hide(); if (desk.call.set(s, who, number)) { tick.thud(); notes += " RING" } } }
    fun setFace(b: android.graphics.Bitmap?) { gl.post { face = b } }
    fun setVolume(v: Double) { gl.post { desk.panel.heard(v) } }
    /** Who can be called. */
    fun setPeople(all: List<Person>, recents: List<Recent>, refused: Boolean, sims: List<String>) { gl.post { desk.dial.fill(all, recents, refused, sims) } }
    /** The call didn't begin: why. */
    fun notDialled(why: Int) { gl.post { if (desk.dial.open) desk.dial.fail(why) else post { say(why) } } }
    /** For tests: as if the search was pinched, and this typed. */
    fun search(q: String) { gl.post { desk.testSearch(q) } }
    fun showDial(tab: Dialer.Tab? = null, typed: String = "") { gl.post { desk.showDial(); if (tab != null) desk.dial.turn(tab); typed.forEach(desk.dial.phone::type) } }
    /** One more picture of somebody is there. */
    fun photoCame() { gl.post { photos++ } }
    private var photos = 0; private var dialState = 0; private val dialer by lazy { PhoneDrawing(context, caller) }
    fun setVoice(muted: Boolean) { gl.post { desk.call.muted = muted } }
    private var face: android.graphics.Bitmap? = null; private val caller = CallDrawing(context)
    fun placeKeys(p: Keyboard.Place?) { gl.post { desk.keys.place = p } }
    fun heard(text: String?) { gl.post { desk.heard(text) } }
    private val boothWords = BoothDrawing(context); private val boothState = IntArray(2); private val nameState = IntArray(2); private var upperDrawn: Hall? = null; private var gateDrawn = false; private var plateState = 0
    private val choices = PanelDrawing(context); private var panelState = 0; private var callState = 0; private var restDrawn = false
    private var view: ViewSetup? = null; private val papers = HashMap<Int, Surface>()
    private var handWait = 0.0; private var handChange = 0.0; private var handPainted = 0L; private var handResults = 0L; private var handSpent = 0.0; private var pageCount = 0L
    private val pinches = StringBuilder()     // for the numbers: the gap between the tips at each look in mm; [ closed, ] opened, and how many ms after it happened
    private var ticking = false
    private val beat = Beat(); private val gaps = Pace(); private val swaps = Pace(); private var last = 0L; private var hurry: Hurry? = null
    private var frames = 0; private var late = 0; private var ages = 0L; private var work = 0L; private var since = 0L; private var pictures = 0L

    @Volatile private var note: String? = null
    @Volatile private var turned = 90

    init { holder.addCallback(this) }

    /** The websites, by their window's number. Main thread. */
    interface Pages { operator fun get(id: Int): Page?; fun closed(id: Int); fun away(); fun open(app: App)
        /** Only these go on by themselves; the others rest. */
        fun awake(ids: Set<Int>)
        /** The last video: its title, and what it looked like. */
        val last: String?; val still: Bitmap?
        fun seen(id: Int, still: Bitmap)
        fun fitted(l: Lens)
        fun welcomed()
        fun changed(s: Settings)
        /** What's known of a window's website; and to do something with it. */
        fun about(id: Int): Panel.Site?
        fun site(i: Panel.Item, id: Int)
        fun answer(yes: Boolean)
        fun call(b: Call.Button)
        fun people()
        /** Say how loud the phone is, with setVolume; and make it so loud. */
        fun loud()
        fun volume(v: Double, done: Boolean)
        fun dial(number: String, name: String?, sim: Int)
        /** Somebody's picture, once it's read. (From the drawing thread) */
        fun photo(of: String): android.graphics.Bitmap?
        fun listen(on: Boolean, hindi: Boolean)
        fun placed(p: Keyboard.Place?)
        fun clear()
        /** Of a website the user keeps: its sign. (From the drawing thread) */
        fun sign(app: App): android.graphics.Bitmap?
        /** Fit to the box once more, or the first minute. */
        fun again(fit: Boolean) }
    private class Info(val title: String, val site: String, val loading: Boolean)
    private val infos = ConcurrentHashMap<Int, Info>()

    /** A video plays in it, or no longer. */
    fun setPlaying(id: Int, on: Boolean) { gl.post { desk.playing(id, on) } }

    // A 3D video, or one all round you, goes past its window's picture: the player draws straight into a texture (only on the drawing thread)
    private var reelTo: ((Surface) -> Unit)? = null; private var reelSheet: Surface? = null
    /** wide: one eye's picture, for its height; to: gets the surface to play on. cut null: no longer. (main thread) */
    fun setReel(id: Int, cut: Cut?, wide: Double = 16.0 / 9, to: ((Surface) -> Unit)? = null) { gl.post {
        desk.reel(id, cut); if (cut == null) { if (desk.reel?.id == id || desk.reel == null) reelTo = null; return@post }
        desk.reel?.wide = wide; if (to != null) { reelTo = to; val s = reelSheet; if (renderer?.moving != null && s != null) post { to(s) } else moving() }
    } }
    private fun moving() { val r = renderer ?: return; val m = r.Moving(); r.moving = m; m.page.setOnFrameAvailableListener({ m.fresh.set(true) }, gl); val s = Surface(m.page); reelSheet?.release(); reelSheet = s; val to = reelTo; post { to?.invoke(s) } }
    /** The player's buttons came or went. */
    fun setControls(id: Int, on: Boolean) { gl.post { desk.controls(id, on) } }

    /** A new window; place: where it was the last time. */
    fun open(id: Int, app: String?, place: Desk.Place? = null) { gl.post { desk.open(id, place, app); layer(id) } }
    /** For tests: how sharp the room is, without changing the setting. */
    var tried: Int? = null
    /** For tests: nobody says where you are. */
    var still = false
    /** In the box the smallest picture already has more points than the screen shows of it; a larger one only makes the hand later (4K: by 30 ms). */
    private fun sharpness(s: Settings) = if (vr) 0 else s[Choice.SHARP]
    /** For tests: as if the dot was pinched. */
    fun testTools() { gl.post { desk.front?.tools?.to = 1.0 } }
    fun showPanel(page: Panel.Page? = null) { gl.post { desk.showPanel(); if (page != null) desk.panel.go(page) } }
    /** The websites the user keeps in the menu. */
    fun setSites(all: List<App>) { gl.post { desk.menu.sites = all; menuState = 0; renderer?.forgetTiles() } }
    /** How often each app was opened. */
    fun setUses(uses: Map<String, Int>) { gl.post { desk.menu.arrange(uses) } }
    fun ask(title: String, text: String) { gl.post { if (desk.allow == Desk.Allow.ALL) desk.ask(title, text) else post { pages.answer(false) } } }
    /** A few words on the window you use, for a few seconds. */
    // The place all round you (drawing thread): its files and sounds only while it's wanted
    private var life: Dinosaurs? = null; private var around: Around? = null; private var lifeAt = 0L; private var asked = ""
    private fun enter() {
        val r = renderer ?: return; if (!PlaceDrawing.possible()) { desk.togglePlace(); return say(R.string.place_not) }
        if (r.place == null) r.place = PlaceDrawing(context.assets, r.square)
        if (around == null) around = Around(context, intArrayOf(R.raw.dino_thunder, R.raw.dino_far, R.raw.dino_step1, R.raw.dino_growl, R.raw.dino_roar, R.raw.dino_breath, R.raw.dino_crack, R.raw.dino_raptor, R.raw.dino_call, R.raw.dino_step2, R.raw.dino_step3, R.raw.dino_stepfar, R.raw.dino_sniff, R.raw.dino_charge, R.raw.dino_bite, R.raw.dino_heart, R.raw.dino_squelch, R.raw.dino_splash, R.raw.dino_twig, R.raw.dino_inhale, R.raw.dino_drip), intArrayOf(R.raw.dino_rain, R.raw.dino_trees))
        say(R.string.place_hint)
    }
    private fun live(r: RoomRenderer) {
        val p = r.place ?: return; if (p.failed) { p.close(); r.place = null; if (desk.inPlace) desk.togglePlace(); return say(R.string.place_not) }
        val now = SystemClock.elapsedRealtime(); val dt = (now - lifeAt).coerceIn(0, 50); lifeAt = now
        if (p.ready && life == null && desk.inPlace) { life = Dinosaurs(p.stage!!, p.shapes, object : Dinosaurs.Out {
            override fun sound(n: Dinosaurs.Noise, x: Double, y: Double, z: Double, loud: Double, speed: Double, hid: Double, on: Int) { around?.play(n.ordinal, x, y, z, loud * NOISES[n.ordinal].first, speed, NOISES[n.ordinal].second, hid, on) }
            override fun follow(on: Int, x: Double, y: Double, z: Double) { around?.follow(on, x, y, z) }
            override fun shake(k: Double) { if (!desk.peeking) tick.shake(k) }
        }).also { if (asked.isNotEmpty()) it.call(asked == "close") }; r.life = life }
        val l = life; val gone = !desk.inPlace && desk.place.x < .01
        if (l != null) { l.frame(dt, -(Quat.yaw(desk.gaze) - Quat.yaw(desk.land))); Quat.between(desk.land, desk.gaze, turnNow); around?.turn(turnNow) }
        desk.aside.to = if (l != null && l.close && !desk.menu.open && !desk.peeking && !desk.hand.pinching) 1.0 else 0.0
        // (a video you watch comes first)
        around?.bed = if (l != null && l.hush) .55f else 1f
        around?.level = if (l == null || !desk.inPlace || desk.peeking || !desk.panel.now.on(Choice.SOUNDS)) 0f else if (desk.windows.any { it.playing }) .30f else 1f
        if (gone) { p.close(); r.place = null; r.life = null; life = null; around?.close(); around = null }
    }
    private val turnNow = Quat.identity()
    /** For tests: the place at once; what: come, close; debug: with its ways and feet drawn over it. */
    fun testPlace(what: String) { gl.post { asked = what; desk.togglePlace(); renderer?.place?.let { it.debug = what == "debug"; it.without = what.substringAfter("less", "0").toIntOrNull() ?: 0 } } }
    fun say(id: Int) { gl.post { words4 = id; wordsUntil = SystemClock.elapsedRealtime() + 5000 } }
    private var words4 = 0; private var wordsUntil = 0L
    /** For tests: the reminder in a few seconds. */
    fun restSoon() { gl.post { desk.rest.soon(desk.panel.now.rest) } }
    /** (main thread) The hall's files are read as it opens, and only kept while you're in it. */
    private var opening: MediaPlayer? = null; private var cue: MediaPlayer? = null; private var muffled = false
    /** Away, or a call: these are over then. (Going on later they'd no longer fit what's seen.) */
    private fun hushed() { opening?.release(); opening = null; cue?.release(); cue = null }
    private fun cinema(on: Boolean, sound: Boolean) {
        sound(on && sound)
        if (!on) { hallAsk.incrementAndGet(); gl.post { hallHere = null; renderer?.let { r -> r.setHall(emptyList(), null); for (i in SMALL.indices) r.setSmall(i, emptyList(), null) } }; return }
        hall(desk.cinema.seat); small()
    }
    /** From so far on (ms): when it's played again the window is a screen already. */
    private fun sound(on: Boolean, from: Long = 0) {
        opening?.release(); opening = null
        if (on && !muffled) opening = MediaPlayer.create(context, OPENINGS[desk.cinema.hall.number])?.apply { setOnCompletionListener { it.release(); if (opening === it) opening = null }; if (from > 0) seekTo(from, MediaPlayer.SEEK_CLOSEST); start() }
    }
    /** The hall as it's seen from this seat. */
    private fun hall(n: Int, at: Hall = desk.cinema.hall) {
        // (one after the other, and only the last one asked for: an older one never gets there, nor one for another seat)
        val mine = hallAsk.incrementAndGet()
        hallMaker.execute {
            if (mine != hallAsk.get()) return@execute
            val seat = at.seats[n]; val (pictures, shape) = VIEWS[at.number][seat.view]
            val o = BitmapFactory.Options().apply { inScaled = false }; val all = pictures.map { id -> java.util.concurrent.CompletableFuture.supplyAsync { try { BitmapFactory.decodeResource(resources, id, o) } catch (_: OutOfMemoryError) { null } } }.mapNotNull { it.get() }
            val far = try { shape(shape) } catch (e: java.io.IOException) { Log.w(TAG, "No shape", e); ShortArray(0) }
            val there = gl.post {
                val r = renderer
                if (mine == hallAsk.get() && desk.cinema.on && r != null) {
                    if (all.size == pictures.size && r.setHall(all, far, seat.side < 0)) { hallHere = at to n; desk.cinema.ready() }
                    else { Log.w(TAG, "No view from seat $n in hall ${at.number}"); hallHere = null; if (desk.cinema.moving) desk.cinema.failed() else say(R.string.seat_not) }
                }
                all.forEach { it.recycle() }
            }
            if (!there) all.forEach { it.recycle() }
        }
    }
    private val hallMaker = java.util.concurrent.ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, java.util.concurrent.LinkedBlockingQueue(), { Thread(it, "hall") }, java.util.concurrent.ThreadPoolExecutor.DiscardPolicy()); private val hallAsk = java.util.concurrent.atomic.AtomicInteger()
    /** The view that's on the graphics chip. */
    private var hallHere: Pair<Hall, Int>? = null
    private fun shape(id: Int) = resources.openRawResource(id).use { it.readBytes() }.let { x -> ShortArray(x.size / 2) { i -> ((x[2 * i].toInt() and 255) or (x[2 * i + 1].toInt() shl 8)).toShort() } }
    /** The small halls of its controls. */
    private fun small() = Thread({
        val o = BitmapFactory.Options().apply { inScaled = false }
        for ((i, s) in SMALL.withIndex()) { val all = s.first.mapNotNull { BitmapFactory.decodeResource(resources, it, o) }; val far = shape(s.second); gl.post { if (desk.cinema.on && all.size == s.first.size) renderer?.setSmall(i, all, far); all.forEach { it.recycle() } } }
    }, "small halls").start()
    /** That window onto the cinema's screen. */
    fun cinemaWith(id: Int) { gl.post { desk.cinemaWith(id) } }
    val inCinema get() = desk.cinema.on; val filmBegins get() = desk.cinema.begins
    /** For tests: as if two fingers were up. */
    fun twoFingers() { gl.post { desk.hideOrShow() } }
    /** For tests: the menu, at one of its pages, or with the user's own websites. */
    fun showMenu(at: String) { gl.post { desk.showMenu(); if (at == "own") desk.menu.own = true else desk.menu.turn(at.toIntOrNull() ?: 0) } }
    /** For tests: the cinema's controls, at one of their pages. */
    fun toggleBooth(tab: String) { gl.post { desk.toggleBooth(); if (tab.startsWith("way")) desk.booth.ask(0.0); if (tab == "way-out") gl.postDelayed({ desk.booth.leave() }, 2500); Booth.Tab.entries.firstOrNull { it.name.equals(tab, true) }?.let { t -> desk.booth.turn(desk.booth.stands.first { t in it.tabs }, t) } } }
    fun takeSeat(n: Int) { gl.post { desk.cinema.move(n) } }
    fun takeHall(n: Int) { gl.post { desk.cinema.move(desk.cinema.seat, Hall.ALL[n]) } }
    /** The next time the cinema opens it's this hall, seen from this seat, with the usual light, whatever the user chose; nothing is kept. */
    fun startIn(n: Int, seat: Int) { gl.post { desk.panel.tune(desk.panel.now.copy(hall = n, seat = seat, spill = 1.0, lamps = Cinema.GLOW)) } }
    /** For tests: into the cinema, and out of it. */
    fun toggleCinema() { gl.post { desk.toggleCinema() } }
    fun toggleMenu() { gl.post { notes += " KEY"; fit?.next() ?: greeted()?.next() ?: desk.toggleMenu() } }
    /** Fitting the picture to the box, before anything else is shown. */
    private var greetedOnce = false
    private var fit: Fit? = if (fitting && vr) Fit(lens) { l -> lens = l; fit = null; renderer?.fit = null; tick.buzz(); greet(); post { pages.fitted(l) } } else null
    private val fitWords = FitDrawing(context); private var fitState: Fit.Step? = null
    private fun drawFit(r: RoomRenderer) { val s = fit?.step ?: return; if (s != fitState) { if (fitState != null) tick.buzz(); fitState = s; r.setFit(fitWords.draw(s)) } }
    /** The first minute. */
    private var welcome: Welcome? = null; private var sounds: Sounds? = null; private val said by lazy { SayDrawing(context) }; private var sayState: Welcome.Say? = null; private val films = HashMap<Int, MediaPlayer>()
    private fun greet() {
        if (!greeting) return
        sounds = if (desk.panel.now.on(Choice.SOUNDS)) Sounds(context) else null
        welcome = Welcome(desk, desk.halfW, desk.far, object : Welcome.Out {
            override fun films() {
                for ((i, f) in FILMS.withIndex()) { infos[-i] = Info(context.getString(f.second), "NASA", false); desk.open(-i, if (i == 0) null else Desk.Place(-i, desk.far, 1.0)); layer(-i) }
            }
            override fun sound(s: Welcome.Sound) { sounds?.play(s) }
            override fun buzz(strong: Boolean) { if (strong) tick.thud() else tick.buzz() }
            override fun done() { sounds?.end(); sounds = null; post { pages.welcomed() } }
        }).also { renderer?.welcome = it; renderer?.let(::globe) }
    }
    private fun globe(r: RoomRenderer) { BitmapFactory.decodeResource(resources, R.drawable.first_globe)?.let { r.setGlobe(it); it.recycle() } }
    private fun drawSay(r: RoomRenderer) {
        val w = welcome ?: return; if (w.over) { welcome = null; r.welcome = null; return }
        val s = w.words; if (s != null && s != sayState) { sayState = s; r.setSay(said.draw(s), w.title) }
    }
    /** (main thread) A film in its window; without sound. */
    private fun play(id: Int, on: Surface) {
        films.remove(id)?.release(); if (!on.isValid) return
        MediaPlayer.create(context, FILMS[-id].first, null, AudioManager.AUDIO_SESSION_ID_GENERATE)?.apply { films[id] = this; setSurface(on); isLooping = true; setVolume(0f, 0f); start() }
    }
    fun quiet(on: Boolean) { muffled = on; if (on) hushed(); gl.post { sounds?.quiet(on); around?.quiet(on) }; films.values.forEach { if (on) it.pause() else it.start() } }
    private val words = MenuDrawing(context); private var notes = ""; private var menuState = 0; private var menuLast: String? = null; private var awake = emptySet<Int>()
    private var time = ""; private var timeAt = 0L; private var battery = ""; private var batteryAt = 0L
    /** A YouTube window on its way out: what it shows is kept for the menu. */
    private fun keep(w: WebWindow) {
        if (w.app != App.YOUTUBE) return
        val r = renderer ?: return; val b = r.layers[w.id]?.still() ?: return
        r.setStill(b); pages.seen(w.id, b)
    }
    /** Where the windows are, told on the main thread. */
    fun places(told: (List<Desk.Place>) -> Unit) { gl.post { val p = desk.places(); post { told(p) } } }
    private fun layer(id: Int) {
        val r = renderer ?: return      // (no surface at the moment: open() makes it)
        val l = r.Layer(); r.layers[id] = l
        l.page.setOnFrameAvailableListener({ l.fresh.set(true) }, gl)
        val sheet = Surface(l.page); papers[id] = sheet; post { if (id <= 0) play(id, sheet) else if (sheet.isValid) pages[id]?.attach(sheet) }
    }
    fun setNote(text: String?) { note = text }
    /** The camera gives nothing any more, and says why. Null: it runs. */
    fun setStopped(why: String?) { stopped = why }
    @Volatile private var stopped: String? = null; private val watch = Watch(); private var askedAgain = 0L; private var noticeState = 0; private val plate by lazy { NoticeDrawing(context) }
    /** For tests: no picture comes any more. */
    @Volatile var frozen = false
    /** How far a key is held for leaving: 0 to 1. Null: it isn't. */
    @Volatile var leaving: () -> Double? = { null }
    /** What lies before everything else: that you're about to leave, or that what you see of the room isn't now. */
    private fun notice(r: RoomRenderer, came: Boolean) {
        val now = SystemClock.elapsedRealtime(); val was = watch.stale; if (came) watch.came(now)
        val stale = (!pattern || frozen) && fit == null && (watch.frame(now) || stopped != null); r.stale = stale
        if (watch.stale != was) Log.i(TAG, if (was) "The camera's pictures come again" else "The camera's picture stands still")
        // (it says it runs, but nothing comes: opened anew, now and then)
        if (watch.stale && stopped == null && now - maxOf(watch.since, askedAgain) > 3000) { askedAgain = now + 4000; roomCamera.retry() }
        val far = leaving(); val state = if (far != null) 1 + (far * 20).toInt() else if (stale && !r.hidden) 100 + (stopped?.hashCode() ?: 0) else 0
        if (state != noticeState) { noticeState = state; r.setNotice(if (state == 0) null else if (far != null) plate.draw(context.getString(R.string.leave_hold), context.getString(R.string.leave_let_go), (far * 20).toInt() / 20f) else plate.draw(context.getString(R.string.stale), (stopped ?: context.getString(R.string.stale_wait)) + if (vr) "\n" + context.getString(R.string.stale_leave) else "", null)) }
    }
    fun setPage(id: Int, title: String, site: String, loading: Boolean) { infos[id] = Info(title, site, loading) }
    fun toFront() { gl.post { fit?.back() ?: desk.toFront() } }
    /** The box's button: it touches the screen. */
    fun button() { gl.post { fit?.next() ?: greeted()?.next() ?: desk.toFront() } }
    private fun greeted() = welcome?.takeIf { it.step != Welcome.Step.DONE }
    /** A finger on the screen, in pixels: it presses what it's on; beside the window it brings everything back in front. */
    fun finger(e: HandPointer.Event?, x: Float, y: Float) { gl.post { if (!desk.hands) { if (e == HandPointer.Event.UP) greeted()?.next(); return@post }; view?.let { val t = DoubleArray(2); it.tangents(0, 2.0 * x / width - 1, 2.0 * y / height - 1, t); desk.finger(e, t[0], t[1]) } } }
    /** The camera knows better which way you look: turn by so much. */
    @Volatile var nudge: (Double) -> Unit = {}
    /** For the numbers: what the motion sensors say. */
    @Volatile var motion: () -> String = { "" }
    fun setTurned(degrees: Int) { turned = degrees }

    override fun surfaceCreated(h: SurfaceHolder) = Unit

    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) {
        val surface = h.surface
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
        gl.post { open(surface, w, height) }
    }

    /** Waits: after this the surface is gone, and drawing on it would crash. */
    override fun surfaceDestroyed(h: SurfaceHolder) {
        pages.away(); films.values.forEach { it.release() }; films.clear()
        roomCamera.stop()
        val done = CountDownLatch(1); gl.post { close { done.countDown() } }; if (!done.await(2, TimeUnit.SECONDS)) Log.w(TAG, "Drawing takes long to stop")
    }

    fun end() { roomCamera.end(); hallMaker.shutdown(); hushed(); gl.post { sounds?.end(); around?.close(); around = null }; thread.quitSafely() }

    private fun open(surface: Surface, w: Int, h: Int) {
        close()
        if (!surface.isValid || w < h) return      // (for a moment upright while the phone turns the screen: the right size follows)
        try {
            egl = Egl(surface)
            val m = resources.displayMetrics
            fun metres(px: Int, dpi: Float) = px / (if (dpi in 200f..800f) dpi else m.densityDpi.toFloat()) * 0.0254
            val camera = roomCamera.choice?.let { if (vr) it.fromEyes() else it }; val angle = camera?.angle
            val setup = ViewSetup(vr, metres(w, m.xdpi), metres(h, m.ydpi), lens, if (angle != null) minOf(angle.top, -angle.bottom) * HAND else 0.57)
            desk.reach = if (vr) 2.0 else kotlin.math.atan(setup.handY)
            val r = RoomRenderer(setup, angle, head, desk, w, h, pattern).also { renderer = it; it.fit = fit; if (fit == null && !greetedOnce) greet(); it.welcome = welcome; if (welcome != null) globe(it) }; greetedOnce = true; view = setup; fitState = null; sayState = null
            r.camera.setOnFrameAvailableListener({ fresh.set(true) }, gl)
            fresh.set(false); watch.anew(SystemClock.elapsedRealtime()); noticeState = 0; hallHere = null; since = 0; pictures = 0; pageCount = 0
            life = null; if (desk.inPlace) enter()
            desk.windows.forEach { layer(it.id) }; if (reelTo != null && desk.reel != null) moving()
            menuState = 0; panelState = 0; callState = 0; dialState = 0; keysState = 0; topState = 0; hotKey = null; restDrawn = false; boothState.fill(0); nameState.fill(0); upperDrawn = null; gateDrawn = false; if (desk.cinema.on) { hall(desk.cinema.seat); small() }; pages.still?.let(r::setStill)
            if (!pattern) {
                if (camera != null) hands = HandModel(context, camera, useGpu) { ok -> handsFail = !ok }
                handResults = 0; handSpent = 0.0; handWait = 0.0; handChange = 0.0; handPainted = 0L
                roomCamera.sharp(tried ?: sharpness(desk.panel.now)); roomCamera.walks(desk.panel.now.on(Choice.STAY) && !still); val h = hands; roomCamera.start(r.camera, h?.surface) { h?.came ?: 1 }
            }
            beat.anew(); last = 0; gaps.clear(); swaps.clear(); if (hurry == null) hurry = Hurry.make(context)
            if (!ticking) { ticking = true; next() }
        } catch (e: IllegalStateException) { Log.e(TAG, "Drawing can't start", e); close(); post(onFail) }
    }

    /** released: the surface is free; the hands' model may take a while longer. */
    private fun close(released: () -> Unit = {}) {
        desk.windows.lastOrNull { it.app == App.YOUTUBE }?.let(::keep)
        roomCamera.stop()
        papers.values.forEach { it.release() }; papers.clear(); reelSheet?.release(); reelSheet = null; hurry?.close(); hurry = null
        renderer?.close(); renderer = null; view = null
        egl?.close(); egl = null; released()
        hands?.close(); hands = null
    }

    private fun next() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Exact.next(this) else Choreographer.getInstance().postFrameCallback { t -> tick(t, t + 2 * beat.period) }
    }

    /** Android 13 and newer say when a frame will really be seen. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Exact {
        fun next(v: RoomView) = Choreographer.getInstance().postVsyncCallback { d -> v.tick(d.frameTimeNanos, d.preferredFrameTimeline.expectedPresentationTimeNanos) }
    }

    private var lost = 0; private var lostAt = 0L
    /** Times here are by the clock that stands still in sleep (System.nanoTime). */
    private fun tick(frame: Long, seen: Long) {
        val r = renderer; val e = egl
        if (r == null || e == null) { ticking = false; return }
        next()
        if (!beat.call(frame)) return
        late += beat.missed; if (last != 0L && frame - last < SECOND) gaps.add(frame - last, beat.missed); last = frame
        // (both clocks at once: what's done before drawing mustn't move the moment the picture is seen)
        val t0 = System.nanoTime(); val real = SystemClock.elapsedRealtimeNanos(); val ahead = Clock.ahead(t0, real, System.nanoTime())
        r.rotation = turned; r.toMiddle = roomCamera.toMiddle
        hands?.let { it.both = desk.wantsBoth; it.rotation = turned; it.toMiddle = roomCamera.toMiddle }
        if (since == 0L || t0 - since > SECOND) report(r, t0)
        drawFit(r); drawSay(r); drawBars(r); drawMenus(r); drawKeys(r)
        r.track(roomCamera.track, { i, t -> hands?.give(i, t) ?: i.close() }, nudge)
        val look = hands?.latest?.getAndSet(null)
        val new = fresh.getAndSet(false); val came = new && !frozen; notice(r, came)
        if (new && frozen) r.camera.updateTexImage()      // (taken and not shown: left lying, they'd keep the next ones from coming)
        live(r); r.draw(seen + ahead, came, look)
        if (look != null && fit == null && desk.hand.visible) { pinches.append(' ').append((desk.hand.gap * 1000).toInt()); if (desk.hand.gap < 0.06) pinches.append('/').append((desk.hand.flat * 100).toInt()) }
        val t1 = System.nanoTime(); work += t1 - t0; val shown = e.show(); val t2 = System.nanoTime(); swaps.add(t2 - t1); hurry?.took(t1 - t0, t2 - t1, beat.step)
        if (!shown) { if (lostAt == 0L || t2 - lostAt > 20 * SECOND) { lostAt = t2; lost = 0 }; if (++lost > 3) { Log.e(TAG, "Drawing lost again and again"); close(); post(onFail); return }; Log.w(TAG, "Drawing lost: starting again"); val s = holder.surface; val w = width; val h = height; gl.post { open(s, w, h) } }
        frames++; ages += r.pictureAge
    }

    /** Drawn again only when something on it changed. */
    private fun drawBars(r: RoomRenderer) {
        val warning = note ?: if (SystemClock.elapsedRealtime() < wordsUntil) context.getString(words4) else if (handsFail) context.getString(R.string.hands_failed) else if (desk.hand.tooClose) context.getString(R.string.too_close) else null
        val f = desk.front; val thin = desk.panel.now.thin; caller.thin = thin; if (board.thin != thin) { board.thin = thin; hotKey = null }
        for ((id, l) in r.layers) {
            val follows = desk.windows.any { it.id == id && it.follow }; val i = infos[id]; val n = if (id == f?.id) warning else null; l.busy = i?.loading ?: true
            val state = ((i?.site ?: "").hashCode() * 31 + n.hashCode()) * 31 + (i?.title ?: "").hashCode() * 2 + (if (follows) 1 else 0) + (if (thin) 77 else 0) + 1
            if (state != l.barState) { l.barState = state; l.setBar(bar.draw(i?.title ?: "", i?.site ?: "", n, follows, thin)); l.pill = bar.half }
        }
    }

    private fun drawMenus(r: RoomRenderer) {
        val now = SystemClock.elapsedRealtime()
        if (batteryAt == 0L || now - batteryAt > 20_000) { batteryAt = now; battery = "${context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%" }
        // (once a second, not with every picture)
        val clock = SystemClock.elapsedRealtime(); if (clock - timeAt > 1000 || timeAt == 0L) { timeAt = clock; time = DateFormat.getTimeFormat(context).format(Date()) }
        val d = time.hashCode() * 31 + battery.hashCode() + 1
        if (desk.menu.sheet.shown.x > 0.01) {
            var s = d * 4 + (if (desk.menu.own) 1 else 0) + (if (desk.cinema.on) 2 else 0); for (c in desk.menu.windows) s = s * 31 + c.hashCode() + title(c.window?.id ?: 0).hashCode()
            if (s != menuState) { menuState = s; r.setMenu(words.menu(desk.menu, desk.cinema.on, ::title, time, battery)) }
        }
        // The icons one at a time, before they're needed; all that are missing once the menu is open
        if (menuLast != pages.last) { menuLast = pages.last; r.setTile(App.YOUTUBE, words.tile(desk.menu.apps[0], null, menuLast)) }
        for (c in desk.menu.cards) { val a = c.app ?: continue; if (r.hasTile(a.id)) continue; r.setTile(a.id, words.tile(c, if (a.id.startsWith(App.OWN)) pages.sign(a) else null, menuLast)); if (desk.menu.sheet.shown.to == 0.0) break }
        val p = desk.panel
        if (p.sheet.shown.x > 0.01) { val s = ((p.now.copy(light = 0.0).hashCode() * 31 + p.page.ordinal) * 31 + (p.site?.hashCode() ?: 0) + p.question.hashCode()) * 2 + (if (p.asking > 0) 64 else 0) + (if (p.cleared) 128 else 0) + (if (p.changed) 1 else 0) + 7; if (s != panelState) { panelState = s; r.setPanel(choices.draw(p)) } }
        val b = desk.booth; if (b.asking) {
            if (!gateDrawn) { gateDrawn = true; plateState = 0; r.setTicket(0, boothWords.shade()) }
            val s = 1 + (desk.cinema.seat + 9 * desk.cinema.hall.number) * 4 + (if (b.hot?.kind == Booth.Kind.STAY) 1 else 0) + (if (b.hot?.kind == Booth.Kind.DOORS) 2 else 0)
            if (s != plateState) { plateState = s; r.setTicket(1, boothWords.ticket(desk.cinema.hall, desk.cinema.seat, b.hot?.kind == Booth.Kind.STAY)); r.setTicket(2, boothWords.end(b.hot?.kind == Booth.Kind.DOORS)) }
        }
        for ((i, x) in b.stands.withIndex()) if (x.sheet.shown.x > 0.01) {
            if (nameState[i] != x.tab.ordinal + 1) { nameState[i] = x.tab.ordinal + 1; r.setNames(i, boothWords.names(x)) }
            boothWords.pointed = b.hot?.takeIf { it.kind == Booth.Kind.SEAT }?.n ?: -1; boothWords.percent = boothWords.percent(when (x.tab) { Booth.Tab.LIGHTS -> Booth.level(p.now.lamps); Booth.Tab.FILM -> p.now.spill / Booth.MOST_SPILL; else -> p.volume.to })
            val s = java.util.Objects.hash(x.tab, when (x.tab) { Booth.Tab.SEAT -> boothWords.pointed + 100 * desk.cinema.seat + 10_000 * desk.cinema.hall.number; Booth.Tab.OPENING -> p.now[Choice.OPENING]; Booth.Tab.LIGHTS, Booth.Tab.SOUND, Booth.Tab.FILM -> boothWords.percent; Booth.Tab.HALLS -> desk.cinema.hall.number; else -> 0 }) or 1
            if (s != boothState[i]) { boothState[i] = s; r.setLine(i, boothWords.line(x, desk.cinema.seat, p.now.on(Choice.OPENING), desk.cinema.hall)) }
            if (x.tab == Booth.Tab.HALLS && upperDrawn !== desk.cinema.hall) { upperDrawn = desk.cinema.hall; r.setUpper(boothWords.upper(desk.cinema.hall)) }
        }
        if (!restDrawn && desk.rest.sheet.shown.to == 1.0) { restDrawn = true; r.setRest(choices.rest(p.now.rest)) }
        val q = desk.dial; if (q.sheet.shown.x > 0.01) { val down = desk.pressed == WebWindow.Part.CARD; val s = java.util.Objects.hash(caller.thin, q.changes, q.scroll.x.toInt(), q.hot?.kind, q.hot?.n, q.held, q.rolling, down, photos) or 1; if (s != dialState && (q.open || dialState == 0)) { dialState = s; r.setDial(dialer.draw(q, down, pages::photo)) } }
        val c = desk.call; if (c.sheet.shown.x > 0.01) { val down = desk.pressed == WebWindow.Part.CARD; val s = java.util.Objects.hash(caller.thin, c.name, c.number, c.shape, c.look, if (c.shape == Call.State.TALKING) c.seconds else 0, c.hot?.button, c.hot != null && down, c.muted, c.made, System.identityHashCode(face)) or 1; if (s != callState && (c.open || callState == 0)) { callState = s; r.setCall(caller.draw(c, face, down)) } }
        var n = 0; var same = true; for (i in desk.windows.indices.reversed()) { if (n == AWAKE) break; if (desk.windows[i].id !in awake) same = false; n++ }
        if (!same || n != awake.size) { val ids = desk.windows.takeLast(AWAKE).map { it.id }.toSet(); awake = ids; post { pages.awake(ids) } }
    }
    private fun title(id: Int) = infos[id]?.run { title.ifEmpty { site } } ?: ""

    private fun report(r: RoomRenderer, t: Long) {
        val s = (t - since) / 1e9
        val m = hands; val found = m?.results ?: 0L; val spent = m?.spent ?: 0.0
        if (since != 0L && frames > 0 && Tests.on) {
            val shots = maxOf(1L, (m?.painted ?: 0L) - handPainted)
            val fps = frames / s; val looks = found - handResults; val each = if (looks > 0) (spent - handSpent) / looks else 0.0
            val heat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) power.currentThermalStatus else 0
            Log.i(TAG, "fps %.1f late %d gap %.1f/%.1f/%.1f swap %.1f/%.1f of %.1f camera %.1f age %.0f ms cpu %.2f ms hands %.1f/s %.1f ms (picture %.0f, colours %.1f) %s%s page %.1f (%d of %d) heat %d state %s %s %s gaps%s".format(java.util.Locale.ROOT, fps, late, gaps.at(.5) / 1e6, gaps.at(.95) / 1e6, gaps.at(1.0) / 1e6, swaps.at(.5) / 1e6, swaps.at(.95) / 1e6, beat.step / 1e6, (r.pictures - pictures) / s, ages / frames / 1e6, work / frames / 1e6,
                looks / s, each, ((m?.waited ?: 0.0) - handWait) / shots, ((m?.changed ?: 0.0) - handChange) / shots, m?.chip ?: "-", if (desk.hand.other) " two hands" + (desk.hand.apart?.let { " %.2f m".format(java.util.Locale.ROOT, it) } ?: "") else "", (r.allPages - pageCount) / s, desk.windows.count { it.seen }, desk.windows.size, heat, if (desk.cursor) if (desk.closed) "closed" else "open" else "none", desk.over, motion() + " size ${desk.room} " + desk.hand.report() + (if (notes.isEmpty()) "" else " did$notes") + desk.windows.joinToString("", " windows") { " %d:%.0f".format(java.util.Locale.ROOT, it.id, Math.toDegrees(it.yaw)) } + (if (desk.wantsBoth) " held" else ""), pinches))
        }
        if (Tests.on) roomCamera.track?.let { k -> val g = r.stroll; val w = desk.front; Log.i(TAG, "walk %s %.2f %.2f %.2f off %.2f lost %d looks %d %.2f ms window %.2f m era %d lean %.2f creep %.2f pins %s".format(java.util.Locale.ROOT, if (g.sure) "sure" else "lost", g.you[0], g.you[1], g.you[2], Math.toDegrees(g.off), g.losses, k.looks, k.spent / maxOf(1L, k.looks), w?.away ?: 0.0, g.era, Math.toDegrees(g.lean), Math.toDegrees(g.creep), desk.windows.joinToString(" ") { x -> x.stay.run { (if (pinned) "" else "-") + "%.3f".format(java.util.Locale.ROOT, kotlin.math.hypot(shift[0], shift[2])) } })) }
        pinches.setLength(0); notes = ""; gaps.clear(); swaps.clear(); since = t; frames = 0; late = 0; ages = 0; work = 0; pictures = r.pictures; pageCount = r.allPages; handResults = found; handSpent = spent; handWait = m?.waited ?: 0.0; handChange = m?.changed ?: 0.0; handPainted = m?.painted ?: 0L
    }

    private companion object {
        /** The first windows: numbers 0, -1, -2 (the websites' begin at 1). */
        val FILMS = listOf(R.raw.film_earth to R.string.film_earth, R.raw.film_storm to R.string.film_storm, R.raw.film_desert to R.string.film_desert)
        /** How loud each noise of the dinosaur world is, and so far away (m) it's as loud as recorded. */
        val NOISES = listOf(1.0 to 90.0, .8 to 90.0, 1.0 to 14.0, .9 to 14.0, 1.5 to 9.0, .75 to 5.0, .8 to 8.0, .55 to 11.0, .8 to 30.0, 1.0 to 14.0, 1.0 to 14.0, 1.0 to 16.0, .8 to 4.0, .9 to 10.0, 1.2 to 9.0, .7 to 5.0, .9 to 9.0, .9 to 9.0, .6 to 8.0, .9 to 4.0, .35 to 2.0)
        /** Each hall from its seats (see Seat.view): light and shape. Its opening's sound. And the small halls. */
        val VIEWS = listOf(listOf(
            listOf(R.drawable.hall_black_lamps, R.drawable.hall_black_upper, R.drawable.hall_black_lower, R.drawable.hall_black_tint, R.drawable.hall_black_far, R.drawable.hall_black_fine) to R.raw.hall_black,
            listOf(R.drawable.hall_black_near_lamps, R.drawable.hall_black_near_upper, R.drawable.hall_black_near_lower, R.drawable.hall_black_near_tint, R.drawable.hall_black_near_far, R.drawable.hall_black_near_fine) to R.raw.hall_black_near,
            listOf(R.drawable.hall_black_back_lamps, R.drawable.hall_black_back_upper, R.drawable.hall_black_back_lower, R.drawable.hall_black_back_tint, R.drawable.hall_black_back_far, R.drawable.hall_black_back_fine) to R.raw.hall_black_back,
            listOf(R.drawable.hall_black_side_lamps, R.drawable.hall_black_side_upper, R.drawable.hall_black_side_lower, R.drawable.hall_black_side_tint, R.drawable.hall_black_side_far, R.drawable.hall_black_side_fine) to R.raw.hall_black_side,
            listOf(R.drawable.hall_black_near_side_lamps, R.drawable.hall_black_near_side_upper, R.drawable.hall_black_near_side_lower, R.drawable.hall_black_near_side_tint, R.drawable.hall_black_near_side_far, R.drawable.hall_black_near_side_fine) to R.raw.hall_black_near_side,
            listOf(R.drawable.hall_black_back_side_lamps, R.drawable.hall_black_back_side_upper, R.drawable.hall_black_back_side_lower, R.drawable.hall_black_back_side_tint, R.drawable.hall_black_back_side_far, R.drawable.hall_black_back_side_fine) to R.raw.hall_black_back_side), listOf(
            listOf(R.drawable.hall_red_lamps, R.drawable.hall_red_upper, R.drawable.hall_red_lower, R.drawable.hall_red_tint, R.drawable.hall_red_far, R.drawable.hall_red_fine) to R.raw.hall_red,
            listOf(R.drawable.hall_red_near_lamps, R.drawable.hall_red_near_upper, R.drawable.hall_red_near_lower, R.drawable.hall_red_near_tint, R.drawable.hall_red_near_far, R.drawable.hall_red_near_fine) to R.raw.hall_red_near,
            listOf(R.drawable.hall_red_back_lamps, R.drawable.hall_red_back_upper, R.drawable.hall_red_back_lower, R.drawable.hall_red_back_tint, R.drawable.hall_red_back_far, R.drawable.hall_red_back_fine) to R.raw.hall_red_back,
            listOf(R.drawable.hall_red_side_lamps, R.drawable.hall_red_side_upper, R.drawable.hall_red_side_lower, R.drawable.hall_red_side_tint, R.drawable.hall_red_side_far, R.drawable.hall_red_side_fine) to R.raw.hall_red_side,
            listOf(R.drawable.hall_red_near_side_lamps, R.drawable.hall_red_near_side_upper, R.drawable.hall_red_near_side_lower, R.drawable.hall_red_near_side_tint, R.drawable.hall_red_near_side_far, R.drawable.hall_red_near_side_fine) to R.raw.hall_red_near_side,
            listOf(R.drawable.hall_red_back_side_lamps, R.drawable.hall_red_back_side_upper, R.drawable.hall_red_back_side_lower, R.drawable.hall_red_back_side_tint, R.drawable.hall_red_back_side_far, R.drawable.hall_red_back_side_fine) to R.raw.hall_red_back_side), listOf(
            listOf(R.drawable.hall_giant_lamps, R.drawable.hall_giant_upper, R.drawable.hall_giant_lower, R.drawable.hall_giant_tint, R.drawable.hall_giant_far, R.drawable.hall_giant_fine) to R.raw.hall_giant,
            listOf(R.drawable.hall_giant_near_lamps, R.drawable.hall_giant_near_upper, R.drawable.hall_giant_near_lower, R.drawable.hall_giant_near_tint, R.drawable.hall_giant_near_far, R.drawable.hall_giant_near_fine) to R.raw.hall_giant_near,
            listOf(R.drawable.hall_giant_back_lamps, R.drawable.hall_giant_back_upper, R.drawable.hall_giant_back_lower, R.drawable.hall_giant_back_tint, R.drawable.hall_giant_back_far, R.drawable.hall_giant_back_fine) to R.raw.hall_giant_back,
            listOf(R.drawable.hall_giant_side_lamps, R.drawable.hall_giant_side_upper, R.drawable.hall_giant_side_lower, R.drawable.hall_giant_side_tint, R.drawable.hall_giant_side_far, R.drawable.hall_giant_side_fine) to R.raw.hall_giant_side,
            listOf(R.drawable.hall_giant_near_side_lamps, R.drawable.hall_giant_near_side_upper, R.drawable.hall_giant_near_side_lower, R.drawable.hall_giant_near_side_tint, R.drawable.hall_giant_near_side_far, R.drawable.hall_giant_near_side_fine) to R.raw.hall_giant_near_side,
            listOf(R.drawable.hall_giant_back_side_lamps, R.drawable.hall_giant_back_side_upper, R.drawable.hall_giant_back_side_lower, R.drawable.hall_giant_back_side_tint, R.drawable.hall_giant_back_side_far, R.drawable.hall_giant_back_side_fine) to R.raw.hall_giant_back_side), listOf(
            listOf(R.drawable.hall_biggest_lamps, R.drawable.hall_biggest_upper, R.drawable.hall_biggest_lower, R.drawable.hall_biggest_tint, R.drawable.hall_biggest_far, R.drawable.hall_biggest_fine) to R.raw.hall_biggest,
            listOf(R.drawable.hall_biggest_near_lamps, R.drawable.hall_biggest_near_upper, R.drawable.hall_biggest_near_lower, R.drawable.hall_biggest_near_tint, R.drawable.hall_biggest_near_far, R.drawable.hall_biggest_near_fine) to R.raw.hall_biggest_near,
            listOf(R.drawable.hall_biggest_back_lamps, R.drawable.hall_biggest_back_upper, R.drawable.hall_biggest_back_lower, R.drawable.hall_biggest_back_tint, R.drawable.hall_biggest_back_far, R.drawable.hall_biggest_back_fine) to R.raw.hall_biggest_back,
            listOf(R.drawable.hall_biggest_side_lamps, R.drawable.hall_biggest_side_upper, R.drawable.hall_biggest_side_lower, R.drawable.hall_biggest_side_tint, R.drawable.hall_biggest_side_far, R.drawable.hall_biggest_side_fine) to R.raw.hall_biggest_side,
            listOf(R.drawable.hall_biggest_near_side_lamps, R.drawable.hall_biggest_near_side_upper, R.drawable.hall_biggest_near_side_lower, R.drawable.hall_biggest_near_side_tint, R.drawable.hall_biggest_near_side_far, R.drawable.hall_biggest_near_side_fine) to R.raw.hall_biggest_near_side,
            listOf(R.drawable.hall_biggest_back_side_lamps, R.drawable.hall_biggest_back_side_upper, R.drawable.hall_biggest_back_side_lower, R.drawable.hall_biggest_back_side_tint, R.drawable.hall_biggest_back_side_far, R.drawable.hall_biggest_back_side_fine) to R.raw.hall_biggest_back_side))
        val OPENINGS = intArrayOf(R.raw.hall_black_open, R.raw.hall_red_open, R.raw.hall_giant_open, R.raw.hall_biggest_open)
        val SMALL = listOf(listOf(R.drawable.small_black_top, R.drawable.small_black_lamps, R.drawable.small_black_film, R.drawable.small_black_marks) to R.raw.small_black, listOf(R.drawable.gate_top, R.drawable.gate_out, R.drawable.gate_marks) to R.raw.gate,
            listOf(R.drawable.small_giant_top, R.drawable.small_giant_lamps, R.drawable.small_giant_film, R.drawable.small_giant_marks) to R.raw.small_giant, listOf(R.drawable.small_biggest_top, R.drawable.small_biggest_lamps, R.drawable.small_biggest_film, R.drawable.small_biggest_marks) to R.raw.small_biggest,
            listOf(R.drawable.small_red_top, R.drawable.small_red_lamps, R.drawable.small_red_film, R.drawable.small_red_marks) to R.raw.small_red)
        const val AWAKE = 3; const val TAG = "Swapnaut"; const val SECOND = 1_000_000_000L
        const val HAND = 0.92      // in the hand a bit less than the whole camera picture is shown: spare edge for turning
    }
}
