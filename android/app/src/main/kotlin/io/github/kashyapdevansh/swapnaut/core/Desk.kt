package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow

/* What's in the room and what your hand does to it: the hand, the windows and the state of a press, put together once a frame.
   Times in ms. What happens outside (a page touched, a buzz) goes to `out`. halfW, far: how big and how far a new window is. */
class Desk(private val out: Out, val halfW: Double, val far: Double, keys: Double = 1.0) : Input.Actions {
    interface Out {
        /** The film in that window waits, or goes on; its player's buttons come or go. */
        fun hold(id: Int, on: Boolean) = Unit
        fun stir(id: Int, on: Boolean) = Unit
        /** The place all round you begins, or is over. */
        fun place(on: Boolean) = Unit
        fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long)
        fun back(w: WebWindow)
        fun reload(w: WebWindow)
        /** It's gone from the room. */
        fun closed(w: WebWindow)
        fun buzz()
        /** Chosen in the menu, and not open yet. */
        fun open(app: App)
        fun full()
        /** In the settings: something is different now; or this is to be done again (FIT, WELCOME). */
        fun changed(s: Settings) = Unit
        fun again(i: Panel.Item) = Unit
        fun rest() = Unit
        /** The website in this window: the user wants to do something with it. */
        fun more(w: WebWindow) = Unit
        fun site(i: Panel.Item, id: Int) = Unit
        /** The answer to a question asked with ask(). */
        fun answer(yes: Boolean) = Unit
        /** Somebody calls: answer, decline, or end it. */
        fun call(b: Call.Button) = Unit
        /** The cinema begins (opening: with its animation), or is over. */
        fun cinema(on: Boolean, opening: Boolean) = Unit
        /** The cinema as it's seen from this seat, please: then cinema.ready(). And: the opening's sound once more. */
        fun seat(n: Int) = Unit
        /** The view from the seat asked for never came: still where you were. */
        fun noSeat() = Unit
        fun again() = Unit
        /** The user wants to call somebody: who is there? And: this number, please. */
        fun people() = Unit
        /** How loud is the phone? And: so loud, please (0 to 1). done: let go of. */
        fun loud() = Unit
        fun volume(v: Double, done: Boolean) = Unit
        fun dial(number: String, name: String?, sim: Int) = Unit
        /** Forget all that websites have kept. */
        fun clear() = Unit
        /** Into the text box of this window's page: so many letters away, then these. n: how many times something was sent. */
        fun type(id: Int, e: Keyboard.Edit, n: Int) = Unit
        /** The big key: the page does what's to be done. */
        fun enter(id: Int) = Unit
        fun listen(on: Boolean, hindi: Boolean) = Unit
        /** The keyboard went away. left: by the user's wish, so the text box is left too. */
        fun typed(id: Int, left: Boolean) = Unit
        /** The keyboard was put somewhere else. Null: back to where it finds its place itself. */
        fun placed(p: Keyboard.Place?) = Unit
        /** For the numbers: a pinch closed or opened, seen this many ms after it happened. */
        fun turned(e: HandPointer.Event, late: Long)
        /** For the numbers: something moved the windows. */
        fun note(what: String) = Unit
    }
    /** What's kept of a window. yaw, pitch: where it stands, seen from the one before you (of one that follows: from where you look);
     *  null: not known, it finds a free place. back: see WebWindow. */
    class Place(val id: Int, val far: Double, val size: Double, val follow: Boolean = false, val yaw: Double? = null, val pitch: Double = 0.0, val back: Double = 1.0)

    /** From back to front; the last is the one you use. */
    val windows = ArrayList<WebWindow>()
    val front get() = windows.lastOrNull { !it.closing }
    // Every window has a place of its own (the user's wish, 30 December 2026) and only leaves it by your hand, or when a new one
    // comes just there. All places are counted from here, so that they can come before you together, as they stand
    private var hereYaw = 0.0; private var herePitch = 0.0; private val leash = Leash()
    /** The one you use, of those that stay. */
    private val anchor get() = windows.lastOrNull { !it.closing && !it.follow }
    val menu = Menu(halfW); val panel = Panel(halfW); val rest = Rest(halfW); val keys = Keyboard(halfW, keys); val call = Call(halfW) { panel.now }; val dial = Dialer(halfW)
    /** With the phone in the hand: so far down the screen reaches (radians). The keyboard stays on it. */
    var reach = 2.0
    /** What lies over the windows now, and takes every pinch: the settings or the menu. */
    private val above get() = if (panel.open) panel.sheet else if (dial.open) dial.sheet else if (menu.open) menu.sheet else if (booth.asking) booth.gate else if (booth.open) booth.at.sheet else null
    val hand = HandPointer()
    val cinema = Cinema().apply { arrive = { out.seat(it) }; entered = { if (!booth.asking) booth.hide(); out.again() }
        lost = { panel.tune(panel.now.copy(seat = seat, hall = hall.number)); out.changed(panel.now); out.noSeat() } }; private var wantsCinema = false
    /** The cinema's controls. */
    val booth = Booth()
    fun toggleBooth() {
        if (booth.open) return booth.hide(); if (!cinema.calm) return
        endTyping(); input.cancel(); held = null; panel.hide(); dial.hide(); hideMenu(); booth.show(Quat.yaw(gaze), Quat.pitch(gaze)); out.loud()
    }
    private fun act(s: Booth.Spot) {
        when (s.kind) {
            Booth.Kind.TAB -> if (s.tab == Booth.Tab.WAY) booth.ask(Quat.yaw(gaze)) else { val a = if (s.tab in booth.main.tabs) booth.main else booth.side; booth.turn(a, s.tab); if (s.tab == Booth.Tab.SOUND) out.loud() }
            Booth.Kind.SEAT -> { cinema.move(s.n); panel.tune(panel.now.copy(seat = s.n)); out.changed(panel.now) }
            Booth.Kind.PLAY -> { booth.hide(); cinema.again(); out.again() }
            Booth.Kind.SWITCH -> { panel.tune(panel.now.with(Choice.OPENING, 1 - panel.now[Choice.OPENING])); out.changed(panel.now) }
            Booth.Kind.DOORS -> booth.leave()
            Booth.Kind.STAY -> booth.stay()
            // (another one: it gets dark, and there it begins with its opening)
            Booth.Kind.HALL -> { booth.hide(); if (s.n != cinema.hall.number) { cinema.move(cinema.seat, Hall.ALL[s.n]); panel.tune(panel.now.copy(hall = s.n)); out.changed(panel.now) } }
            Booth.Kind.PULL -> Unit
        }
    }
    /** The ticket's end, between your fingers. */
    private fun tear(): Input.Hold {
        val x = u; val y = v; var most = 0.0; out.buzz()
        fun pulled() = (u - x).coerceAtLeast(0.0) + 0.6 * abs(v - y)
        return object : Input.Hold {
            override fun move() { if (!hand.opening || finger) { val p = pulled(); most = maxOf(most, p); if (booth.tug(p)) out.buzz() } }
            override fun end(cancelled: Boolean) { if (cancelled) booth.tug(0.0) else if (booth.letGo(if (hand.opening && !finger) booth.tear.to / 0.55 else pulled(), most)) out.buzz() }
        }
    }
    /** Forward: more, backward: less. Your hand slides away from you and back, or along the window to the right and left. From what it is now, so nothing jumps as you take hold. */
    private fun pull(s: Booth.Spot): Input.Hold {
        val x = u; val far = hand.depth; val n = panel.now; val from = when (s.tab) { Booth.Tab.LIGHTS -> Booth.level(n.lamps); Booth.Tab.FILM -> n.spill / Booth.MOST_SPILL; else -> panel.volume.to }; var last = from
        out.buzz()
        fun go() {
            val k = Booth.slid(from, u - x, if (finger) 1.0 else hand.depth / far); if (k == last) return
            // (a small tick at each end)
            if (k == 0.0 || k == 1.0) out.buzz(); last = k
            when (s.tab) { Booth.Tab.LIGHTS -> panel.tune(panel.now.copy(lamps = Booth.lamps(k))); Booth.Tab.FILM -> panel.tune(panel.now.copy(spill = k * Booth.MOST_SPILL)); else -> { panel.volume.to = k; out.volume(k, false) } }
        }
        return object : Input.Hold {
            override fun move() { if (!hand.opening || finger) go() }
            override fun end(cancelled: Boolean) { if (s.tab == Booth.Tab.SOUND) out.volume(panel.volume.to, true) else out.changed(panel.now) }
        }
    }
    /** The window you use becomes the screen of a cinema; without one: YouTube. Once more: out of it. */
    fun toggleCinema() {
        if (cinema.on) return cinema.leave()
        val w = front; if (w == null) { wantsCinema = true; return out.open(App.ALL.first { it.id == App.YOUTUBE }) }
        endTyping(); input.cancel(); held = null; wantsCinema = false; view.to = 1.0; hideMenu(); panel.hide(); dial.hide()
        if (inPlace) togglePlace(); val opening = panel.now.on(Choice.OPENING); cinema.move(panel.now.seat, Hall.ALL[panel.now.hall]); cinema.start(w, time, opening); out.note("CINEMA"); out.cinema(true, opening)
    }
    fun cinemaWith(id: Int) { val w = windows.find { it.id == id && !it.closing } ?: return; if (!cinema.on) { bring(w); toggleCinema() } }
    /** In the cinema only its film is there. */
    private fun out(w: WebWindow) = around && w.id != reel?.id || cinema.on && w !== cinema.film
    private val input = Input(hand.pointer, this)
    /** What the cursor is on, and what is pressed (for showing it). */
    var over = WebWindow.Part.NONE; private set
    var pressed = WebWindow.Part.NONE; private set
    /** Is there a cursor, on which window's sheet, and where (also beside the window). */
    var cursor = false; private set
    var at: WebWindow? = null; private set
    var u = 0.0; private set; var v = 0.0; private set
    val press = Spring(0.0, 0.12); val finds = Spring(0.0, 0.2); val near = Spring(0.0, 0.1)
    val closed get() = finger || hand.pinching

    /** A page let go of on the move: it gets a few more touches. */
    private var leaving: PageTouch? = null
    /** The window something is being done to: until it's let go of the cursor stays on it. */
    private var held: WebWindow? = null
    /** Is a second hand of use now? Looking for one takes time. */
    val wantsBoth get() = moving != null && !finger
    /** How far the hand went during the pinch (for the numbers). */
    val moved get() = hand.moved
    /** How the head is turned now. */
    val gaze = Quat.identity(); private val dir = DoubleArray(3)
    private var placed = false; private var started = 0L; private var time = 0L; private var asked = false; private var moving: WebWindow? = null; private var base = 0.0
    /** What's below the page counts too: in front of you is the middle of it all. */
    private fun lift(w: WebWindow) = 80 * w.scale / w.far
    // A finger on the screen, for the phone in the hand: it points where it touches. A quick tap can begin and end in one frame
    private var finger = false; private val touches = Touches(); private var fx = 0.0; private var fy = 0.0

    /** Everything back before you, as it stands: the window you use in the middle. */
    fun toFront() { if (!hidden) asked = true }

    /** How much of the windows is to be seen: 0 while they're hidden. They stay open, and where they are.
     *  Only two fingers bring them back, or a window opened or chosen in the menu. */
    val view = Spring(1.0, 0.35)
    val hidden get() = view.to == 0.0
    private fun hide() { endTyping(); input.cancel(); held = null; view.to = 0.0 }
    // A 3D video, or one all round you
    var reel: Reel? = null; private set
    /** You're in the middle of it. */
    val around get() = reel?.run { cut.around && !over } == true
    /** That window's video is to be seen like this from now on; null: as any other. */
    fun reel(id: Int, cut: Cut?) {
        val r = reel; if (cut == null) { if (r != null && r.id == id) if (r.cut.around && r.show.x > .01) r.over = true else reel = null }
        else if (r == null || r.id != id || r.over) { reel = Reel(id, cut); if (cut.around) hideMenu() } else r.cut = cut
    }
    /** The player's buttons came or went. */
    fun controls(id: Int, on: Boolean) { reel?.takeIf { it.id == id }?.controls = on }

    /** A place all round you instead of your room; the windows stay. land: how it's turned: its front is where you looked. */
    var inPlace = false; private set
    /** Something stands before you there: the windows step back, but not a video you watch. */
    val aside = Spring(0.0, .9); val place = Spring(0.0, 1.6); val land = Quat.identity(); private var landed = false
    fun togglePlace() { if (inPlace) { inPlace = false; place.to = 0.0 } else { if (cinema.on) cinema.leave(); inPlace = true; landed = false; place.to = 1.0 }; hideMenu(); out.note(if (inPlace) "PLACE" else "NO PLACE"); out.place(inPlace) }

    /** Your room for a moment, out of the cinema or a video all round you; the film waits. The same sign brings you back. */
    var peeking = false; private set
    val peek = Spring(0.0, 0.4)
    private fun peek(on: Boolean) { if (peeking == on) return; peeking = on; endTyping(); input.cancel(); held = null; peek.to = if (on) 1.0 else 0.0; val film = if (around) reel?.id else cinema.film?.id; if (film != null) peeked = film; if (peeked != 0) out.hold(peeked, on); if (!on) peeked = 0 }
    private var peeked = 0
    /** What two fingers do: in the cinema or in the middle of a video your room and back; else the windows away and back. */
    fun hideOrShow() { if (cinema.on || around || inPlace) { val on = !peeking; if (!on) { lifted = false; walk(false) }; peek(on) } else if (hidden) view.to = 1.0 else hide() }
    /** For good, and at once. */
    private fun closeAll() {
        input.cancel(); held = null; for (w in windows.filter { !it.closing }) { close(w); w.shown.set(0.0) }
        view.set(1.0)
    }
    /** What hands may do now: during the welcome one thing after the other. */
    enum class Allow { ALL, PALM, GRAB, FIST, TWO, CROSS, NOTHING }
    /** May a pinch or a touch do something? */
    val hands get() = allow == Allow.ALL || allow == Allow.PALM || allow == Allow.GRAB
    /** They come back, if they were hidden. */
    fun unhide() { view.to = 1.0 }
    var allow = Allow.ALL

    /** The page's text box: tapped: the user just pinched it, so the keyboard comes. Null: there's none any more. */
    fun field(id: Int, f: Field?, n: Int, tapped: Boolean) {
        if (f == null) { if (keys.open && keys.id == id) endTyping(); return }
        if (keys.open && keys.id == id && !tapped) { keys.take(f, n); return }
        val w = windows.lastOrNull { it.id == id && !it.closing }
        if (!tapped || w == null || w !== front || above != null || hidden || allow != Allow.ALL) return
        val was = keys.open; if (was && keys.id != id) endTyping(); keys.show(id, f); if (!was) { under(w, true); out.note("KEYS$id") }
    }
    fun endTyping(left: Boolean = false) { if (!keys.open) return; if (keys.listening) out.listen(false, keys.hindi); keys.hide(); if (keys.id != DIAL) out.typed(keys.id, left) else if (dial.open) dial.sheet.glide(dial.sheet.goalYaw, dial.sheet.goalPitch - raised) }
    /** Looking for somebody: the keyboard comes below the list, which moves up a little if there's no room. */
    private fun search() {
        endTyping(); keys.show(DIAL, Field(dial.query, go = Field.Go.SEARCH)); val s = keys.sheet; if (s.goalFar != Keyboard.FAR) s.distance(Keyboard.FAR); val w = dial.sheet; val half = Dialer.HALF_H * w.pixel
        raised = (searchLow() - minOf(LOWEST, reach - keysHigh - 0.045)).coerceIn(0.0, maxOf(0.0, reach - half - 0.03)); dial.search(dial.query)
        w.glide(w.goalYaw, w.goalPitch + raised); underDial(true); out.note("SEARCH")
    }
    /** For tests over the cable. */
    fun testSearch(q: String) { search(); send(keys.say(q)) }
    private var raised = 0.0
    private val keysHigh get() = Keyboard.HALF_H * keys.sheet.scale / keys.sheet.goalFar
    private fun searchLow() = Dialer.HALF_H * dial.sheet.pixel + keysHigh + 0.02
    private fun underDial(at: Boolean) {
        val w = dial.sheet; val s = keys.sheet; val p = w.goalPitch - minOf(searchLow(), minOf(LOWEST, reach - keysHigh - 0.045) + raised)
        if (at) s.put(w.goalYaw, p) else if (abs(Leash.turn(s.goalYaw - w.goalYaw)) > 1e-4 || abs(s.goalPitch - p.coerceIn(-WebWindow.STEEP, WebWindow.STEEP)) > 1e-4) s.glide(w.goalYaw, p)
    }
    /** Heard: words to type. */
    fun heard(text: String?) { keys.listening = false; if (keys.open && !text.isNullOrBlank()) send(keys.say(text)) }
    private fun send(e: Keyboard.Edit) = if (keys.id == DIAL) dial.search(keys.field.before) else out.type(keys.id, e, keys.sent)
    /** Is the keyboard there to look for somebody? */
    val searching get() = keys.open && keys.id == DIAL
    /** The board's place: below the page, over the buttons there, but never so low that you'd have to bow. */
    private fun under(w: WebWindow, at: Boolean) {
        if (carried) return
        val s = keys.sheet; val mine = keys.place; val high = Keyboard.HALF_H * s.scale / s.far; val low = mine?.low ?: ownLow(w, high); val yaw = w.goalYaw + (mine?.aside ?: 0.0)
        if (at) { val far = mine?.far ?: Keyboard.FAR; if (s.goalFar != far) s.distance(far) }
        if (at) s.put(yaw, w.goalPitch - low) else if (abs(Leash.turn(s.goalYaw - yaw)) > 1e-4 || abs(s.goalPitch - (w.goalPitch - low).coerceIn(-WebWindow.STEEP, WebWindow.STEEP)) > 1e-4) s.glide(yaw, w.goalPitch - low)
    }
    private fun ownLow(w: WebWindow, high: Double) = minOf(WebWindow.H / 2 * w.pixel + high + 0.02, LOWEST, reach - high - 0.045)
    /** Is the keyboard in your hand now? */
    private var carried = false
    /** It hangs on your hand, as a window does; let go of it stays there, also the next time. Near its own place it goes back to that. */
    private fun carry(): Input.Hold {
        val s = keys.sheet; val p = hand.pointer; val yaw = s.goalYaw; val pitch = s.goalPitch; val x = p.x; val y = p.y; val depth = hand.depth; val far0 = s.goalFar; val byHand = !finger
        out.note("GRAB KEYS"); out.buzz(); carried = true; hand.carrying = true
        return object : Input.Hold {
            override fun move() {
                if (byHand) { val k = hand.depth / depth; s.distance((far0 * (if (k > PULL) k / PULL else if (k < 1 / PULL) k * PULL else 1.0).pow(1.6)).coerceAtMost(KEYS_FAR)) }
                s.glide(yaw - (p.x - x) / HandPointer.POINTS, pitch - (p.y - y) / HandPointer.POINTS, quick = true)
            }
            override fun end(cancelled: Boolean) {
                carried = false; hand.carrying = false; val w = windows.lastOrNull { it.id == keys.id } ?: return
                val aside = Leash.turn(s.goalYaw - w.goalYaw); val low = w.goalPitch - s.goalPitch; val high = Keyboard.HALF_H * s.scale / s.goalFar
                val own = abs(aside) < HOME && abs(low - ownLow(w, high)) < HOME && abs(s.goalFar - Keyboard.FAR) < 0.15
                // (in the hand never quite off the screen: it couldn't be fetched back)
                val most = if (reach < 1.5) reach - 0.1 else 1.2
                keys.place = if (own) null else Keyboard.Place(aside.coerceIn(-1.2, 1.2), low.coerceIn(-most, most), s.goalFar)
                if (own) s.distance(Keyboard.FAR); out.note("DROP KEYS"); out.placed(keys.place); under(w, false)
            }
        }
    }
    val carrying get() = moving != null
    fun toggleMenu() { if (menu.open) hideMenu() else showMenu() }
    fun showMenu() { endTyping(); input.cancel(); held = null; panel.hide(); dial.hide(); booth.hide(); menu.show(windows); menu.sheet.put(Quat.yaw(gaze), Quat.pitch(gaze)); menu.sheet.shown.to = 1.0 }
    /** As it was kept from the last time. */
    fun set(s: Settings) { panel.set(s); hand.reach = s.pinch; for (w in windows) w.thin = s.thin }
    fun showPanel() { endTyping(); input.cancel(); held = null; hideMenu(); dial.hide(); booth.hide(); panel.show(); out.loud(); panel.sheet.put(Quat.yaw(gaze), Quat.pitch(gaze) - 0.02) }
    /** Calling somebody. */
    fun showDial() { endTyping(); input.cancel(); held = null; hideMenu(); panel.hide(); booth.hide(); dial.show(); dial.sheet.put(Quat.yaw(gaze), Quat.pitch(gaze) - 0.02); out.people() }
    /** The page of cards about a window's website; and a question, answered with a card. */
    fun showSite(s: Panel.Site) { showPanel(); panel.about(s) }
    fun ask(title: String, text: String) { showPanel(); panel.ask(title, text); pending = true }
    /** A question waits for its answer. Put away in whatever way, that's a no. */
    private var pending = false
    private fun unanswered() { if (pending && !(panel.open && panel.page == Panel.Page.ASK)) { pending = false; out.answer(false) } }
    fun hideMenu() { menu.sheet.shown.to = 0.0; menu.hot = null }
    fun finger(e: HandPointer.Event?, x: Double, y: Double) = touches.add(e, x, y)

    /** A new window, before you; what's there goes aside. place: how it was; then it only takes the next place around you. */
    fun open(id: Int, place: Place? = null, app: String? = null): WebWindow {
        cinema.leave(); hideMenu(); if (place == null) { panel.hide(); dial.hide(); walk(false) }; view.to = 1.0; val w = WebWindow(halfW, far, id, app); w.keep(you, true); w.less = if (steady) own else less; w.thin = panel.now.thin
        if (place != null) {
            w.set(place.size, place.far); w.back = place.back; w.follow = place.follow; windows.add(0, w); w.leash.put(Quat.yaw(gaze), Quat.pitch(gaze))
            if (w.follow) { w.aside = (place.yaw ?: 0.0) * less; w.above = place.pitch * less }
            else if (anchor === w) here(w)
            else if (place.yaw != null) { w.spotYaw = place.yaw * less; w.spotPitch = place.pitch * less }
            else anchor?.let { free(w, it.goalYaw, it.goalPitch) }
        } else { w.set(panel.now.size, panel.now.far * far / 2.0); windows.add(w); before(w, null) }
        // It appears where it belongs
        w.set(w.grow.to, w.goalFar); go(w, true)
        shine(); if (wantsCinema && place == null) toggleCinema(); return w
    }
    /** In the box the room is shown larger, and all that's in it: windows and menus are made smaller by that, and look as before. */
    fun larger(zoom: Double, chosen: Double = zoom) {
        less = smaller(zoom); own = smaller(chosen); val n = steady
        for (w in windows) { val to = if (n && !w.follow) own else less; val k = to / w.less; if (k == 1.0) continue; w.less = to; if (w.rooted) continue; w.spotYaw *= k; w.spotPitch *= k; w.aside *= k; w.above *= k }
        menu.sheet.less = less; panel.sheet.less = less; dial.sheet.less = less; rest.sheet.less = less; call.sheet.less = less; keys.sheet.less = less
        // (the walking sign and the cinema change the room for a while: what's pinned stays as it is)
        anchor?.let { if (!it.rooted) { hereYaw = it.goalYaw - it.spotYaw; herePitch = it.goalPitch - it.spotPitch } }; stand()
    }
    private fun smaller(zoom: Double) = (ROOMY + (GROWN - ROOMY) * ((zoom - 1) / 0.4).coerceIn(0.0, 1.0)) * minOf(1.0, 1 / zoom)
    private var own = 1.0
    private var less = 1.0
    /** From now on this one's place is where you look, and all the others' with it. */
    private fun here(w: WebWindow) { hereYaw = Quat.yaw(gaze) - w.spotYaw; herePitch = Quat.pitch(gaze) + lift(w) - w.spotPitch }
    private fun spot(w: WebWindow, yaw: Double, pitch: Double) { w.spotYaw = Leash.turn(yaw - hereYaw); w.spotPitch = pitch - herePitch }
    /** To its place. at: at once. */
    private fun go(w: WebWindow, at: Boolean = false) {
        if (w === moving || w.closing || w.seated) return
        if (w.walked && !asked && abs(Leash.turn(w.goalYaw - hereYaw - w.spotYaw)) < 1e-3 && abs(w.goalPitch - herePitch - w.spotPitch) < 1e-3) return      // (it's there)
        val y = if (w.follow) w.leash.yaw + w.aside else hereYaw + w.spotYaw; val p = if (w.follow) w.leash.pitch + w.above else herePitch + w.spotPitch
        if (at) w.put(y, p) else w.glide(y, p)
    }
    private fun stand(at: Boolean = false) { for (w in windows) if (asked || !w.rooted) go(w, at) }

    /** One that's open already, before you. */
    fun bring(w: WebWindow) {
        walk(false)
        if (w === cinema.film) return; cinema.leave()
        view.to = 1.0; use(w); if (w.follow) { w.leash.put(Quat.yaw(gaze), Quat.pitch(gaze)); w.aside = 0.0; w.above = lift(w); go(w); return }
        val was = doubleArrayOf(w.goalYaw, w.goalPitch, w.back); w.home(); before(w, was); go(w)
    }
    /** Its place is before you now; just there or nearly so stands one already: then exactly there. Who's in the way steps aside,
     *  nobody else moves. was: where it comes from: that's free now. */
    private fun before(w: WebWindow, was: DoubleArray?) {
        val others = windows.filter { it !== w && !it.closing }; var y = Quat.yaw(gaze); var p = Quat.pitch(gaze) + lift(w); w.back = 1.0
        if (others.none { !it.follow } && was == null) { w.spotYaw = 0.0; w.spotPitch = 0.0; here(w) }
        val o = others.filter { !it.follow && !it.rooted }.minByOrNull { hypot(Leash.turn(it.goalYaw - y), it.goalPitch - p) }
        if (o != null && abs(Leash.turn(o.goalYaw - y)) < NEARLY && abs(o.goalPitch - p) < NEARLY) { y = o.goalYaw; p = o.goalPitch; w.back = o.back }
        spot(w, y, p); var old = was
        // (what's pinned somewhere in the room stays there, also when it's in the way: this one comes before it, as large to the eye; too near for that: beside it)
        val block = others.filter { it.rooted && over(w, y, p, it) }.minOfOrNull { it.away }
        if (block != null && block * FRONT < w.goalFar) if (block * FRONT >= WebWindow.NEAREST) { val k = block * FRONT / w.goalFar; w.grow.to = (w.grow.to * k).coerceAtLeast(WebWindow.SMALLEST); w.distance(w.goalFar * k) } else { free(w, y, p); return }
        for (x in others.sortedBy { hypot(Leash.turn(it.goalYaw - y), it.goalPitch - p) }) if (!x.rooted && over(w, y, p, x)) {
            val a = old; old = null; val back = x.back
            if (a != null && !x.follow) { x.back = a[2]; if (abs(Leash.turn(a[0] - y)) > NEARLY && others.none { it !== x && over(x, a[0], a[1], it) } && !over(x, a[0], a[1], w, y, p)) { spot(x, a[0], a[1]); go(x); continue }; x.back = back }
            free(x, y, p, w); go(x)
        }
    }
    /** Would w, standing at y, p, lie over x (at xy, xp)? */
    private fun over(w: WebWindow, y: Double, p: Double, x: WebWindow, xy: Double = x.goalYaw, xp: Double = x.goalPitch): Boolean {
        val d = Leash.turn(y - xy)
        return d - w.right(p) < x.left(xp) - 1e-6 && d + w.left(p) > -x.right(xp) + 1e-6 && p - WebWindow.BELOW * w.pixel < xp + WebWindow.H / 2 * x.pixel - 1e-6 && p + WebWindow.H / 2 * w.pixel > xp - WebWindow.BELOW * x.pixel + 1e-6
    }
    /** The nearest free place for w beside y, p: two to each side, then a row above (or below, when that would be too high).
     *  first: stands at y, p (or will soon). */
    private fun free(w: WebWindow, y: Double, p: Double, first: WebWindow? = null) {
        val others = windows.filter { it !== w && it !== first && !it.closing && it !in waiting }; val f = first ?: anchor
        fun row(at: Double, limit: Double): Double? {
            val all = ArrayList<Double>(); all.add(y)
            fun beside(x: WebWindow, xy: Double, xp: Double) { all.add(xy - x.right(xp) - GAP - w.left(at)); all.add(xy + x.left(xp) + GAP + w.right(at)) }
            for (x in others) beside(x, x.goalYaw, x.goalPitch); if (first != null) beside(first, y, p)
            // (of two as near: to the right)
            return all.filter { a -> abs(Leash.turn(a - y)) <= limit && (first == null || !over(w, a, at, first, y, p)) && others.none { over(w, a, at, it) } }.minByOrNull { a -> val d = Leash.turn(a - y); abs(d) + if (d > 0) 1e-4 else 0.0 }
        }
        val was = w.back; w.back = if (w.follow) FRONT else 1.0
        fun take(a: Double, at: Double) { if (w.follow) { w.aside = Leash.turn(a - w.leash.yaw); w.above = at - w.leash.pitch } else spot(w, a, at) }
        row(p, minOf(2.1 * (w.left(p) + w.right(p) + GAP), ROUND))?.let { return take(it, p) }
        if (!w.follow) w.back = BACK
        val high = p + WebWindow.H / 2 * (f?.pixel ?: w.pixel) + GAP + WebWindow.BELOW * w.pixel; val low = p - WebWindow.BELOW * (f?.pixel ?: w.pixel) - GAP - WebWindow.H / 2 * w.pixel
        for (at in if (high > TOP) doubleArrayOf(low, high) else doubleArrayOf(high, low)) if (abs(at) < WebWindow.STEEP) row(at, Math.PI)?.let { return take(it, at) }
        w.back = was; take(w.goalYaw, w.goalPitch)      // (no room anywhere: it stays, partly covered)
    }
    /** All anew round the one you use: when all of them changed their size. */
    private fun tidy() {
        val a = anchor ?: return; val rest = windows.filter { it !== a && !it.follow && !it.closing && !it.rooted }.asReversed(); waiting.addAll(rest)
        for (w in rest) { waiting.remove(w); free(w, a.goalYaw, a.goalPitch); go(w) }
    }
    /** These have no place at the moment. */
    private val waiting = ArrayList<WebWindow>()

    /** It follows you from now on, or stays: where it is. */
    fun followOrStay(w: WebWindow) {
        val y = w.goalYaw; val p = w.goalPitch; out.note((if (w.follow) "PIN" else "FOLLOW") + w.id + (if (ground?.settled == false) "?" else ""))
        if (w.follow) { w.follow = false; w.settle(1.0); spot(w, y, p) } else { w.settle(FRONT); w.follow = true; w.leash.put(Quat.yaw(gaze), Quat.pitch(gaze)); place(w) }
        go(w)
    }
    private fun place(w: WebWindow) { w.aside = Leash.turn(w.goalYaw - w.leash.yaw); w.above = w.goalPitch - w.leash.pitch }
    /** What follows you comes along. */
    private fun along(head: DoubleArray) {
        val y = Quat.yaw(head); val p = Quat.pitch(head)
        if (asked) for (w in windows) if (w.follow) { w.leash.put(y, p); w.glide(y + w.aside, p + w.above) }
        if (!placed || input.active || above != null) return
        for (w in windows) if (w.follow && !w.closing && w.leash.step(y, p, maxOf(w.aside, 0.0) + w.left * MOST_OF, maxOf(-w.aside, 0.0) + w.right * MOST_OF,
                maxOf(w.above, 0.0) + WebWindow.H / 2 * w.pixel, maxOf(-w.above, 0.0) + WebWindow.BELOW * w.pixel)) w.glide(w.leash.yaw + w.aside, w.leash.pitch + w.above)
        // All of them, if that's wished: when you look past the last one, the one you use comes before you, the others with it
        val m = anchor; if (m == null || !panel.now.on(Choice.FOLLOW) || steady) return
        if (!leash.going) leash.put(m.goalYaw, m.goalPitch)
        var left = 0.0; var right = 0.0; var up = 0.0; var down = 0.0
        for (w in windows) if (!w.follow && !w.closing) {
            val a = Leash.turn(w.spotYaw - m.spotYaw); val b = w.spotPitch - m.spotPitch
            left = maxOf(left, a + w.left * MOST_OF); right = maxOf(right, -a + w.right * MOST_OF); up = maxOf(up, b + WebWindow.H / 2 * w.pixel); down = maxOf(down, -b + WebWindow.BELOW * w.pixel)
        }
        if (leash.step(y, p, left, right, up, down)) { hereYaw = leash.yaw - m.spotYaw; herePitch = leash.pitch - m.spotPitch; stand() }
    }

    private fun choose(c: Menu.Card) {
        if (c === menu.star) { menu.own = !menu.own; menu.hot = null; return }
        if (c in menu.dots) return menu.turn(menu.dots.indexOf(c))
        hideMenu(); if (c === menu.gear) return showPanel(); if (c === menu.phone) return showDial(); if (c === menu.film) return toggleCinema(); if (c.app?.id == App.DINOSAURS) return togglePlace()
        c.window?.let { if (it in windows && !it.closing) bring(it); return }
        val app = c.app ?: return
        val there = if (app.id == App.BROWSER) null else windows.lastOrNull { it.app == app.id && !it.closing }
        if (there != null) bring(there) else if (windows.count { !it.closing } >= MOST) out.full() else out.open(app)
    }

    fun close(w: WebWindow) {
        if (held === w) input.cancel(); if (w === cinema.film) cinema.leave()
        w.shown.to = 0.0; shine()
    }

    /** All that are open, the last is the one you use. */
    fun places(): List<Place> { val a = anchor; return windows.filter { !it.closing }.map {
        val y = if (it.follow) it.aside else Leash.turn(it.spotYaw - (a?.spotYaw ?: 0.0)); val p = if (it.follow) it.above else it.spotPitch - (a?.spotPitch ?: 0.0)
        Place(it.id, it.goalFar, it.grow.to, it.follow, y / less, p / less, it.back) } }

    private var besideAt = Long.MIN_VALUE / 2

    /** Where you are in the room (see Stroll), and whether that's known at all: then what's pinned only moves by your wish. */
    /** Who knows the room, for the pins that hold the windows in it. */
    var ground: Stroll? = null
    private val at3 = DoubleArray(3); private val ahead = DoubleArray(3)
    val you = DoubleArray(3); private var roams = false
    private val steady get() = roams && panel.now.on(Choice.STAY)
    /** From back to front as they're to be drawn and pointed at: as used, until you walk; then the nearer ones lie over the others. */
    val drawn = ArrayList<WebWindow>()
    private fun order(eye: DoubleArray) {
        drawn.clear(); drawn.addAll(windows); if (windows.none { it.walked }) return
        for (i in 1 until drawn.size) { val w = drawn[i]; val d = far(w, eye); var k = i - 1; while (k >= 0 && far(drawn[k], eye) < d - 0.05) { drawn[k + 1] = drawn[k]; k-- }; drawn[k + 1] = w }
    }
    private fun far(w: WebWindow, eye: DoubleArray): Double { val x = w.middle[0] - eye[0]; val y = w.middle[1] - eye[1]; val z = w.middle[2] - eye[2]; return kotlin.math.sqrt(x * x + y * y + z * z) }

    private fun shine() { val f = front; for (w in windows) w.front.to = if (w === f) 1.0 else 0.0 }
    private fun use(w: WebWindow) { if (front === w) return; windows.remove(w); windows.add(w); shine() }

    /** head: how the screen is turned now; eye: where you are; look: the hand model's newest result, if there is one, and how
     *  the screen was turned when its picture was taken; picture: when the camera picture on the screen was taken. */
    fun frame(now: Long, head: DoubleArray, eye: DoubleArray, look: HandLook?, lookFrom: DoubleArray, picture: Long, you: DoubleArray = START) {
        val dt = if (time == 0L) 16 else now - time; time = now
        if (started == 0L) started = now
        head.copyInto(gaze)
        // What's pinned stays in the room while you walk, and its direction from you changes
        you.copyInto(this.you); if (!roams && (you[0] != 0.0 || you[2] != 0.0)) { roams = true; panel.roams = true }
        for (w in windows) {
            val g = ground; val along = w.follow || w === moving
            if (g == null || along || w.seated || w.closing) w.stay.free() else {
                w.stands(at3); Quat.rotate(head, 0.0, 0.0, -1.0, ahead); val m = w.middle; val seen = ahead[0] * m[0] + ahead[1] * m[1] + ahead[2] * m[2] > SEEN * kotlin.math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])
                w.stay.frame(g, at3, seen, dt.coerceIn(0, 100))
            }
            for (i in 0..2) at3[i] = you[i] - w.stay.shift[i]
            w.keep(at3, along); w.near(eye); if (w.walked && !w.follow && w !== moving && !w.closing) spot(w, w.goalYaw, w.goalPitch) }; order(eye)
        // For the first moment everything stays before your eyes, while you lift the phone; then it's left where it is
        if (!placed || asked) {
            base = Quat.pitch(head).coerceIn(-WebWindow.STEEP, WebWindow.STEEP)
            if (menu.open) if (placed) menu.sheet.glide(Quat.yaw(head), base) else menu.sheet.put(Quat.yaw(head), base)
            if (panel.open) if (placed) panel.sheet.glide(Quat.yaw(head), base - 0.02) else panel.sheet.put(Quat.yaw(head), base - 0.02)
            if (dial.open) if (placed) dial.sheet.glide(Quat.yaw(head), base - 0.02) else dial.sheet.put(Quat.yaw(head), base - 0.02)
        }
        val m = anchor
        if (!placed) for (w in windows) if (w.follow) w.leash.put(Quat.yaw(head), Quat.pitch(head))
        if (m != null && (!placed || asked)) { val far = placed && windows.any { it.rooted }; if (far) for (w in windows) w.home(); here(m); stand(!placed); if (far) tidy() }
        along(head)
        val film = cinema.film; if (asked && film?.seated == true) film.put(Quat.yaw(head) + cinema.aim, Quat.pitch(head).let { if (abs(it) < LYING) 0.0 else it })
        reel?.let { r -> if (!r.placed || asked) r.put(Quat.yaw(head), Quat.pitch(head).let { p -> if (abs(p) < LYING) 0.0 else p }); if (windows.none { it.id == r.id && !it.closing }) r.over = true; r.step(dt); if (r.over && r.show.x < .01) reel = null }
        road.step(dt); if (peeking && !around && !cinema.on && !inPlace) peek(false); peek.step(dt)
        if (inPlace && !landed) { landed = true; Quat.axis(0.0, 1.0, 0.0, Quat.yaw(head), land) }; if (!inPlace) aside.to = 0.0; aside.step(dt); place.step(dt)
        cinema.glow = panel.now.lamps; cinema.spill = panel.now.spill; cinema.greets = panel.now.on(Choice.OPENING); booth.hall = cinema.hall; if (booth.open && (!cinema.on || cinema.leaving)) booth.hide()
        if (cinema.frame(now, Quat.yaw(head)) && film != null) { if (film.follow || !film.strolled) go(film, true); out.cinema(false, false) }
        if (!placed) placed = now - started > SETTLE
        asked = false

        if (leaving?.leave(now) == true) leaving = null
        var e = if (look != null) hand.look(look, lookFrom, now) else null
        e = hand.frame(now, picture, input.active, e)
        if (e == HandPointer.Event.DOWN || e == HandPointer.Event.UP) out.turned(e, now - hand.turnedAt)
        val s = panel.now
        fun may(c: Choice, a: Allow) = if (allow == Allow.ALL) s.on(c) else allow == a
        if (!may(Choice.PALM, Allow.PALM)) hand.palmTaken(); if (!may(Choice.FIST, Allow.FIST)) hand.fistTaken()
        if (!may(Choice.TWO, Allow.TWO)) hand.twoTaken(); if (!may(Choice.CROSS, Allow.CROSS)) hand.crossTaken()
        if (hand.fistHeld) { hand.fistTaken(); out.note("FIST"); out.buzz(); if (panel.open) panel.hide() else if (searching) endTyping() else if (dial.open) dial.hide() else if (menu.open) hideMenu() else if (booth.open) booth.hide() else if (keys.open) endTyping(true) else toFront() }
        if (hand.palmHeld) { hand.palmTaken(); if (!input.active) { out.note("PALM"); out.buzz(); if (panel.open) panel.hide() else if (dial.open) dial.hide() else if (booth.open) booth.hide() else toggleMenu() } }
        val any = front != null
        if (hand.twoHeld) { hand.twoTaken(); if (!input.active && (any || inPlace) && above == null) { out.note(if (cinema.on || around || inPlace) if (peeking) "BACK" else "ROOM" else if (hidden) "SHOW" else "HIDE"); out.buzz(); hideOrShow() } }
        if (hand.crossHeld) { hand.crossTaken(); if (!input.active && any && above == null) { out.note("CLOSE ALL"); out.buzz(); closeAll() } }
        if (hand.hornsHeld) { hand.hornsTaken(); if (!input.active && allow == Allow.ALL && s.on(Choice.WALK)) { walk(!walking); out.note(if (walking) "WALK" else "SIT"); out.buzz() } }
        if (hand.threeHeld) { hand.threeTaken(); if (!input.active && allow == Allow.ALL && cinema.on && (above == null || booth.open)) { out.note(if (booth.open) "BOOTH OFF" else "BOOTH"); out.buzz(); toggleBooth() } }
        view.step(dt)
        val touch = touches.next(finger)
        if (touch != null || finger) {
            // (if a hand was pressing: let go of that)
            if (!finger) { input.cancel(); held = null }
            finger = true; e = touch?.event; if (touch != null) { fx = touch.x; fy = touch.y }
            Quat.rotate(head, fx, -fy, -1.0, dir)
            hand.pointer.x = HandPointer.around(atan2(dir[0], -dir[2]) * HandPointer.POINTS, hand.pointer.x)
            hand.pointer.y = -atan2(dir[1], hypot(dir[0], dir[2])) * HandPointer.POINTS
        }
        if (searching) { if (dial.open) underDial(false) else endTyping() } else if (keys.open) { val w = front; if (w == null || w.id != keys.id) endTyping() else if (w !== moving) under(w, false) }
        HandPointer.direction(hand.pointer.x, hand.pointer.y, dir)
        find(eye)
        // (a call can be answered at any time, also in the first minute)
        if (!hands && e == HandPointer.Event.DOWN && call.hot == null) e = null
        // A pinch just beside something: what you pointed at a moment ago is meant, or what the fingertip is on now
        if (!finger) {
            if (over == WebWindow.Part.NONE || over == WebWindow.Part.BOARD) { if (e == HandPointer.Event.DOWN) nearby(now, eye) }
            else if (!closed) { lastX = hand.pointer.x; lastY = hand.pointer.y; lastAt = now }
        }
        input.hover(over != WebWindow.Part.NONE)
        // All round you there's nothing to point at: any pinch brings the player's buttons before you, one beside them sends them away
        val r = reel; if (e == HandPointer.Event.DOWN && around && r != null && above == null && !peeking && call.hot == null && (!r.controls || over == WebWindow.Part.NONE)) {
            if (!r.controls) windows.find { it.id == r.id }?.let { if (it.seated) it.put(Quat.yaw(head), 0.0) else it.put(Quat.yaw(head), Quat.pitch(head) - .06) }
            out.buzz(); out.stir(r.id, !r.controls); r.controls = !r.controls; e = null
        }
        when (e) {
            HandPointer.Event.DOWN -> if (above != null && over == WebWindow.Part.NONE) { val x = u - WebWindow.W / 2; val y = v - WebWindow.H / 2; if (panel.open) { if (!cursor || panel.outside(x, y)) panel.hide() } else if (dial.open) { if (!cursor || dial.outside(x, y)) dial.hide() } else if (booth.open && !menu.open) { if (!booth.asking && (!cursor || booth.outside(x, y) && !booth.between(x, y))) booth.hide() } else if (!cursor || menu.outside(x, y)) hideMenu() } else if (finger && over == WebWindow.Part.NONE) { if (now - besideAt < TWICE) { out.note("TWICE"); showMenu() } else { out.note("BESIDE"); toFront() }; besideAt = now } else { held = at; if (over != WebWindow.Part.NONE) at?.let { if (it in windows) use(it) }; input.press(now, hand.lockedUntil) }
            HandPointer.Event.UP -> { input.release(spot()); held = null }
            HandPointer.Event.CANCEL -> { input.cancel(); held = null }
            null -> Unit
        }
        // Both hands: the window you hold gets bigger or smaller
        if (!finger && (moving != null || input.state == Input.State.RESIZE)) input.resize(hand.apart, moving)
        input.step(now, closed)
        if (!input.active) held = null
        unanswered()
        if (finger && (e == HandPointer.Event.UP || e == HandPointer.Event.CANCEL)) finger = false
        stir(now, e)
        // What the eye sees of it
        for (w in windows) {
            val part = if (w !== at) WebWindow.Part.NONE else if (pressed != WebWindow.Part.NONE) pressed else over
            if (with(w) { part.button }) { if (part != w.lit) { w.lit = part; w.light.set(0.0) }; w.light.to = 1.0 } else w.light.to = 0.0
            w.grip.to = if (moving === w || part == WebWindow.Part.HANDLE || part == WebWindow.Part.BAR) 1.0 else 0.0
            w.awake.to = if (moving === w || part != WebWindow.Part.NONE) 1.0 else 0.0
            w.bare.to = if (menu.open || around || w.playing && calm(w)) 0.0 else 1.0      // (behind the menu they'd only be in the way)
            w.step(dt)
        }
        var i = windows.size; while (--i >= 0) { val w = windows[i]; if (w.closing && w.shown.x < 0.03 && w !== cinema.film) { windows.removeAt(i); if (at === w) { at = null; cursor = false }; out.closed(w) } }
        menu.step(dt); panel.step(dt); dial.step(dt); keys.sheet.grip.to = if (carried || at === keys.sheet && over == WebWindow.Part.HANDLE) 1.0 else 0.0; keys.step(dt); if (allow == Allow.ALL && rest.frame(now, panel.now.rest, head)) out.rest()
        if (booth.frame(now, dt, Quat.yaw(head), panel.now, panel.volume.to)) cinema.leave()
        call.frame(now, dt, Quat.yaw(head), Quat.pitch(head), front?.takeIf { !hidden })
        press.to = if (closed) 1.0 else 0.0; near.to = if (closed) 1.0 else hand.near; finds.to = if (cursor && (if (around && at?.id == reel?.id) reel?.controls == true else at?.bare?.to != 0.0)) 1.0 else 0.0
        press.step(dt); near.step(dt); finds.step(dt)
    }

    // While a video plays nothing lies over it, until you want something: your hand comes, moves or pinches, or something else is open
    private var stirred = 0L; private var stirX = 0.0; private var stirY = 0.0; private var hadHand = false
    private fun stir(now: Long, e: HandPointer.Event?) {
        val p = hand.pointer; val there = hand.visible
        if (finger || closed || e != null || input.active || above != null || keys.open || there && (!hadHand || hypot(HandPointer.around(p.x, stirX) - stirX, p.y - stirY) > STIRS)) { stirred = now; stirX = p.x; stirY = p.y }
        hadHand = there
    }
    private fun calm(w: WebWindow) = time - maxOf(stirred, w.playedAt) > CALM && moving !== w
    /** A video on this window began, or stands still. */
    fun playing(id: Int, on: Boolean) { val w = windows.find { it.id == id } ?: return; if (w.playing != on) { w.playing = on; w.playedAt = time; out.note(if (on) "PLAYS$id" else "STOPS$id") } }

    private var lastX = 0.0; private var lastY = 0.0; private var lastAt = Long.MIN_VALUE / 2
    private fun nearby(now: Long, eye: DoubleArray) {
        val x = hand.pointer.x; val y = hand.pointer.y; val a = HandPointer.around(hand.tipX, x); val b = HandPointer.around(lastX, x)
        fun there(px: Double, py: Double): Boolean {
            if (hypot(px - x, py - y) > BESIDE) return false
            hand.pointer.x = px; hand.pointer.y = py; HandPointer.direction(px, py, dir); find(eye)
            return over != WebWindow.Part.NONE && over != WebWindow.Part.BOARD
        }
        if (now - lastAt < 300 && there(b, lastY) || there(a, hand.tipY)) { out.note("NEAR"); return }
        hand.pointer.x = x; hand.pointer.y = y; HandPointer.direction(x, y, dir); find(eye)
    }

    /** The window under the cursor: the nearest to the front that has something there; else the sheet of the one you use. */
    private fun find(eye: DoubleArray) {
        cursor = false; over = WebWindow.Part.NONE; menu.hot = null; panel.hot = null; call.hot = null; dial.hot = null; if (held == null) booth.hot = null; if (typing == null) keys.point(null)
        if (!finger && !hand.visible) return
        val h = held
        if (h == null && call.open && call.sheet.meet(eye, dir) && part(call.sheet) != WebWindow.Part.NONE) { on(call.sheet); over = WebWindow.Part.CARD; return }
        val top = above; if ((hidden || walking || peeking && (around || cinema.on)) && top == null && h !== call.sheet) return
        if (h === keys.sheet) { if (h.meet(eye, dir)) on(h); over = if (typing != null) WebWindow.Part.KEY else if (carried) WebWindow.Part.HANDLE else WebWindow.Part.BOARD; return }
        // (its two windows stand side by side)
        if (h == null && top != null && booth.of(top) != null) {
            for (s in booth.stands) if (s.sheet.meet(eye, dir)) { val x = s.sheet.u - WebWindow.W / 2; val y = s.sheet.v - WebWindow.H / 2; if (!booth.outside(x, y)) { on(s.sheet); over = part(s.sheet); return } }
            if (top.meet(eye, dir)) on(top); return
        }
        if (h != null) { if (h.meet(eye, dir)) { on(h); over = part(h) }; return }
        if (searching && top === dial.sheet && board(eye)) return
        if (top != null) { if (top.meet(eye, dir)) { on(top); over = part(top) }; return }
        if (board(eye)) return
        for (pass in 0..1) for (i in drawn.indices.reversed()) {
            // (those that follow you lie over the others)
            val w = drawn[i]; if (w.follow != (pass == 0) || w.closing || w.rear || w.clear < .5 || out(w) || !w.meet(eye, dir)) continue
            val part = part(w)
            if (part != WebWindow.Part.NONE || w.covers(w.u, w.v)) { on(w); over = part; return }
        }
        val f = front ?: return
        if (f.meet(eye, dir)) on(f)
    }
    /** Is it the keyboard? */
    private fun board(eye: DoubleArray): Boolean {
        if (keys.open && keys.sheet.meet(eye, dir)) {
            val s = keys.sheet; val x = s.u - WebWindow.W / 2; val y = s.v - WebWindow.H / 2
            if (keys.covers(x, y)) { on(s); val k = keys.find(x, y); keys.point(k); over = if (k != null) WebWindow.Part.KEY else if (!searching && keys.grabs(x, y)) WebWindow.Part.HANDLE else WebWindow.Part.BOARD; return true }
        }
        return false
    }
    private fun part(w: WebWindow): WebWindow.Part {
        val x = w.u - WebWindow.W / 2; val y = w.v - WebWindow.H / 2
        return if (w === call.sheet) { val c = call.find(x, y); call.hot = c; if (c != null) WebWindow.Part.CARD else WebWindow.Part.NONE }
        else if (w === panel.sheet) { val c = if (panel.open) panel.find(x, y) else null; panel.hot = c; if (c != null) WebWindow.Part.CARD else WebWindow.Part.NONE }
        else if (w === booth.gate) { booth.hot = if (booth.asking) booth.findGate(x, y) else null; if (booth.hot != null) WebWindow.Part.CARD else WebWindow.Part.NONE }
        else if (booth.of(w) != null) { val c = if (booth.open) booth.find(booth.of(w)!!, x, y) else null; booth.hot = c; if (c != null) WebWindow.Part.CARD else WebWindow.Part.NONE }
        else if (w === dial.sheet) { val c = dial.find(x, y); dial.hot = c; if (c != null) WebWindow.Part.CARD else WebWindow.Part.NONE }
        else if (w === menu.sheet) { val c = if (menu.open) menu.find(x, y) else null; menu.hot = c; if (c != null) WebWindow.Part.CARD else WebWindow.Part.NONE }
        else {
            // (the cinema's screen has nothing but its page: all else is in the menu)
            val p = w.part(w.u, w.v); if (!cinema.on || w.seated && cinema.open > 0.9 && p == WebWindow.Part.PAGE) p else WebWindow.Part.NONE
        }
    }
    /** What a press is on: a part, or a card. */
    private fun spot(): Any? = if (over == WebWindow.Part.CARD) call.hot ?: panel.hot ?: dial.hot ?: menu.hot ?: booth.hot else over
    private fun on(w: WebWindow) { cursor = true; at = w; u = w.u; v = w.v }

    override fun target(): Input.Target = when (over) {
        WebWindow.Part.NONE, WebWindow.Part.BOARD -> { out.note("NOTHING@${(u - WebWindow.W / 2).toInt()},${(v - WebWindow.H / 2).toInt()}"); Input.Target(Input.Kind.NOTHING) }
        WebWindow.Part.KEY -> Input.Target(Input.Kind.SEEK, keys.hot)
        WebWindow.Part.PAGE -> Input.Target(Input.Kind.PAGE, at)
        WebWindow.Part.BAR, WebWindow.Part.HANDLE -> Input.Target(Input.Kind.GRAB, win = at)
        else -> if (call.hot == null && (booth.hot?.kind == Booth.Kind.PULL || booth.hot?.kind == Booth.Kind.DOORS)) Input.Target(Input.Kind.SEEK, booth.hot) else if (call.hot == null && dial.hot?.kind in AT_ONCE) Input.Target(Input.Kind.SEEK, dial.hot) else if (panel.hot?.item == Panel.Item.LIGHT || panel.hot?.item == Panel.Item.VOLUME) Input.Target(Input.Kind.SEEK, panel.hot) else if (call.hot == null && panel.hot == null && dial.hot == null && menu.hot?.app != null) Input.Target(Input.Kind.SEEK, menu.hot) else Input.Target(Input.Kind.BUTTON, spot())
    }

    override fun page(el: Any?): Input.Hold {
        leaving?.finish(time); leaving = null
        val w = el as WebWindow
        val t = PageTouch({ a, u, v, t -> out.page(w, a, u, v, t) }, u, v, time, panel.now.scroll)
        out.buzz(); w.touchU = u; w.touchV = v; w.touchAt = time
        return object : Input.Hold {
            override fun move() { t.move(u, v, time, hand.opening && !finger, hand.moving && !finger); if (t.sliding) hand.sliding = true }
            override fun end(cancelled: Boolean) { out.note(if (t.sliding) "SCROLL" else if (cancelled || hand.moving && !finger) "OFF" else "TAP"); if (!t.end(cancelled || hand.moving && !finger && !t.sliding, time)) leaving = t }
        }
    }

    /** It hangs on your hand, and stays where you let go of it; no other one moves. Pulled towards you or pushed away it comes or goes. */
    override fun drag(win: Any?): Input.Hold {
        if (win === keys.sheet) return carry()
        val w = win as WebWindow; w.take(); val p = hand.pointer; val yaw = w.goalYaw; val pitch = w.goalPitch; val x = p.x; val y = p.y; val depth = hand.depth; val far0 = w.goalFar; val byHand = !finger
        out.note("GRAB${w.id}"); out.buzz(); moving = w; hand.carrying = true
        return object : Input.Hold {
            override fun move() {
                if (byHand) { val k = hand.depth / depth; w.distance(far0 * (if (k > PULL) k / PULL else if (k < 1 / PULL) k * PULL else 1.0).pow(1.6)) }
                w.glide(yaw - (p.x - x) / HandPointer.POINTS, pitch - (p.y - y) / HandPointer.POINTS, quick = true)
            }
            override fun end(cancelled: Boolean) {
                out.note("DROP${w.id}"); moving = null; hand.carrying = false
                if (w.follow) place(w) else spot(w, w.goalYaw, w.goalPitch)
            }
        }
    }

    override fun down(el: Any?) { pressed = el as? WebWindow.Part ?: WebWindow.Part.CARD }
    override fun up(el: Any?) { pressed = WebWindow.Part.NONE }
    override fun click(el: Any?) {
        val w = held ?: return; out.buzz(); if (el !is WebWindow.Part) out.note("CARD") else out.note("$el")
        when (el) {
            is Menu.Card -> choose(el)
            is Booth.Spot -> { out.note("${el.tab} ${el.kind}${el.n}"); act(el) }
            is Panel.Card -> set(el)
            is Dialer.Card -> when (el.kind) {
                Dialer.Kind.CALL -> { val n = dial.number; if (n != null && !dial.calling) { endTyping(); dial.begin(); out.dial(n, dial.name, if (dial.sims.size > 1) el.n else -1) } }
                Dialer.Kind.SEARCH -> search()
                Dialer.Kind.CLEAR -> { dial.press(el); if (searching) keys.show(DIAL, Field("", go = Field.Go.SEARCH)) }
                else -> { if (el.kind == Dialer.Kind.TAB) endTyping(); dial.press(el) }
            }
            is Call.Card -> { out.note("${el.button}"); call.press(el.button); out.call(el.button) }
            WebWindow.Part.FOLLOW -> { out.note(if (w.follow) "STAY${w.id}" else "FOLLOW${w.id}"); followOrStay(w) }
            WebWindow.Part.MORE -> out.more(w)
            WebWindow.Part.DOT -> w.tools.to = 1 - w.tools.to
            WebWindow.Part.BACK -> out.back(w); WebWindow.Part.RELOAD -> out.reload(w); WebWindow.Part.CLOSE -> close(w)
            else -> w.grow.to = (w.grow.to * if (el == WebWindow.Part.BIGGER) WebWindow.STEP else 1 / WebWindow.STEP).coerceIn(WebWindow.SMALLEST, WebWindow.BIGGEST)
        }
    }
    private fun set(c: Panel.Card) {
        val i = c.item; val was = panel.now
        when (i) {
            Panel.Item.FIT, Panel.Item.WELCOME -> { panel.hide(); out.again(i) }
            Panel.Item.KEEP, Panel.Item.DESKTOP -> panel.site?.let { out.site(i, it.id) }
            Panel.Item.HOME -> { panel.hide(); panel.site?.let { out.site(i, it.id) } }
            Panel.Item.YES, Panel.Item.NO -> { pending = false; panel.hide(); out.answer(i == Panel.Item.YES) }
            Panel.Item.CLEAR -> if (panel.sure()) out.clear()
            else -> if (i == Panel.Item.BACK && panel.page == Panel.Page.SITE) panel.hide() else if (panel.press(c)) { follow(was, panel.now); out.changed(panel.now) }
        }
    }
    /** For walking you see what the camera sees: the room exactly as large as it is, at its full brightness, and nothing in the way (windows only faintly,
     *  and not to be pressed; a place, the cinema or a video all round give way to the room). Until the same sign comes again, or a window is opened. Never kept. */
    var walking = false; private set
    /** 1: walking. */
    val road = Spring(0.0, 0.35)
    /** So much of a window is left. */
    val faint get() = 1 - (1 - FAINT) * road.x.coerceIn(0.0, 1.0)
    private var lifted = false
    private fun walk(on: Boolean) {
        if (walking == on) return; walking = on; road.to = if (on) 1.0 else 0.0
        if (on) { input.cancel(); held = null; if (!peeking && (cinema.on || around || inPlace)) { peek(true); lifted = true } } else { if (lifted && peeking) peek(false); lifted = false }
    }
    /** Which of the room's sizes it has now. */
    val room get() = if (walking) REAL else panel.now[Choice.ZOOM]
    /** The windows that are open show at once what was chosen. */
    private fun follow(was: Settings, now: Settings) {
        // (who chooses the room's size wants to see it)
        if (was[Choice.ZOOM] != now[Choice.ZOOM] || !now.on(Choice.WALK)) walk(false)
        hand.reach = now.pinch; if (was.seat != now.seat || was.hall != now.hall) cinema.move(now.seat, Hall.ALL[now.hall])
        if (was.size != now.size || was.far != now.far) { for (w in windows) if (!w.closing) { if (was.size != now.size) w.grow.to = now.size; if (was.far != now.far) { w.home(); w.distance(now.far * far / 2.0) } }; tidy() }
        if (was.thin != now.thin) { for (w in windows) w.thin = now.thin; val all = windows.filter { !it.follow && !it.closing }; if (all.any { a -> all.any { it !== a && over(a, a.goalYaw, a.goalPitch, it) } }) tidy() }
        // (without its sign nobody could bring them back)
        if (!now.on(Choice.TWO)) view.to = 1.0
    }
    override fun has(win: Any) = win in windows || win === keys.sheet && keys.open
    override fun miss() = out.note("MISS")
    // Not here yet: lists, drawing (step 9)
    private object Nothing : Input.Hold { override fun move() = Unit }
    override fun scroll(el: Any?, y0: Double): Input.Hold = Nothing
    /** An app in the menu: a pinch opens it, pulled sideways the pages come along. */
    private fun slide(c: Menu.Card): Input.Hold {
        val u0 = u; val v0 = v; var slides = false; var off = false; var from = 0.0; pressed = WebWindow.Part.CARD
        return object : Input.Hold {
            override fun move() {
                if (hand.opening && !finger) return; val d = u - u0
                if (!slides) { if (abs(v - v0) > 2 * SLIDES) off = true; if (abs(d) < SLIDES || menu.pages < 2) return; slides = true; from = if (d > 0) SLIDES else -SLIDES; pressed = WebWindow.Part.NONE; menu.grab(time); out.buzz() }
                menu.pull(d - from, time)
            }
            override fun end(cancelled: Boolean) {
                pressed = WebWindow.Part.NONE
                if (slides) { menu.letGo(); out.note("PAGE${menu.page}") } else if (!cancelled && !off) { out.buzz(); out.note("CARD"); choose(c) }
            }
        }
    }
    /** A slider in the settings: it goes where you point, until you let go. */
    override fun seek(el: Any?): Input.Hold {
        if (el is Keyboard.Key) return key(el)
        if (el is Booth.Spot) return if (el.kind == Booth.Kind.DOORS) tear() else pull(el)
        if (el is Dialer.Card) {
            out.buzz(); dial.grab(el, v, time)
            return object : Input.Hold {
                override fun move() { if (!hand.opening || finger) dial.pull(v, time) }
                override fun end(cancelled: Boolean) { dial.let(cancelled); if (searching && dial.phone.picked != null) endTyping() }
            }
        }
        if (el is Menu.Card) return slide(el)
        val i = (el as Panel.Card).item!!; val loud = i == Panel.Item.VOLUME
        fun slide() { val was = panel.volume.to; panel.slide(i, u - WebWindow.W / 2); if (loud && panel.volume.to != was) out.volume(panel.volume.to, false) }
        out.buzz(); slide()
        return object : Input.Hold {
            // (the fingers opening pull the cursor a little: that's no wish)
            override fun move() { if (!hand.opening || finger) slide() }
            override fun end(cancelled: Boolean) { panel.slid(); if (loud) out.volume(panel.volume.to, true) else out.changed(panel.now) }
        }
    }
    override fun draw(): Input.Hold = Nothing
    /** The key being held. */
    var typing: Keyboard.Key? = null; private set
    /** It types as the fingers meet, not when they part: that's quicker. Held, delete goes on by itself. */
    private fun key(k: Keyboard.Key): Input.Hold {
        typing = k; out.buzz(); var again = time + 450; val e = keys.press(k); if (e != null) send(e)
        when (k.kind) {
            Keyboard.Kind.GO -> { if (keys.id != DIAL) out.enter(keys.id); if (keys.field.go != Field.Go.ENTER && keys.field.go != Field.Go.SEND && keys.field.go != Field.Go.NEXT) endTyping() }
            Keyboard.Kind.CLOSE -> endTyping(true)
            Keyboard.Kind.VOICE -> { keys.listening = !keys.listening; out.listen(keys.listening, keys.hindi) }
            else -> Unit
        }
        return object : Input.Hold {
            override fun move() { if (k.kind == Keyboard.Kind.DELETE && keys.open && time >= again) { again = time + 85; keys.press(k)?.let(::send) } }
            override fun end(cancelled: Boolean) { typing = null }
        }
    }
    override fun resize(win: Any, d: Double): Input.Resizing {
        val w = win as WebWindow; val size = w.grow.to; val far = d
        w.take(); moving = w; hand.carrying = true; out.buzz()
        return object : Input.Resizing {
            override fun move(d: Double) { w.grow.to = (size * d / far).coerceIn(WebWindow.SMALLEST, WebWindow.BIGGEST) }
            override fun end() { moving = null; hand.carrying = false; if (w.follow) place(w) else spot(w, w.goalYaw, w.goalPitch) }
        }
    }
    override fun box(el: Any?): Any? = null
    override fun front(win: Any) = use(win as WebWindow)

    private companion object {
        val START = DoubleArray(3)
        /** In the dialer: these act as the fingers meet, or can be pulled. */
        val AT_ONCE = setOf(Dialer.Kind.ROW, Dialer.Kind.KEY, Dialer.Kind.DELETE)
        /** The keyboard's "window" while it's there to look for somebody. */
        const val DIAL = Keyboard.NAMES
        const val SETTLE = 1200L; const val MOST = 9; const val TWICE = 400L; const val BESIDE = 32.0      // points: 4.5 degrees
        private const val SLIDES = 46.0; private const val CALM = 3000L; private const val STIRS = 30.0
        const val LYING = 0.35                            // looking up so far (radians) you're lying down: the cinema goes there too
        const val NEARLY = 0.3; const val ROUND = 2.4     // (radians) so near a place that place is meant; so far to the side windows find a place by themselves
        const val TOP = 1.0; const val BACK = 1.15        // the upper row: so high may its middle be (radians), so many times as far away
        const val FRONT = 0.92                            // one that follows you: a little nearer than the others
        const val MOST_OF = 0.8                           // so much of a window may you look across before it follows
        const val GAP = 0.02                              // between two windows (radians)
        /** Windows in the box: so the room is seen around them, and a hand at their edges by the camera. */
        const val REAL = 1; const val FAINT = 0.2; const val SEEN = 0.2; const val ROOMY = 0.87; const val GROWN = 0.95   // (in a room that fills the box there's space for larger ones: more dots for each letter)
        const val HOME = 0.06; const val KEYS_FAR = 2.0    // so near its own place the keyboard goes back to it; so far away it may be
        const val LOWEST = 0.5                            // the keyboard's middle, below the window's (radians)
        const val PULL = 1.2                              // so much nearer or further may the hand be before the window comes or goes
    }
}
