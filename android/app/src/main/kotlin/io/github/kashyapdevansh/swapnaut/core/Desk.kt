package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow

/* What's in the room and what your hand does to it: the hand, the windows and the state of a press, put together once a frame.
   Times in ms. What happens outside (a page touched, a buzz) goes to `out`. halfW, far: how big and how far a new window is. */
class Desk(private val out: Out, val halfW: Double, val far: Double, keys: Double = 1.0) : Input.Actions {
    interface Out {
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
    /** What's kept of a window; where it stands comes from the order. */
    class Place(val id: Int, val far: Double, val size: Double, val follow: Boolean = false)

    /** From back to front; the last is the one you use. */
    val windows = ArrayList<WebWindow>()
    val front get() = windows.lastOrNull { !it.closing }
    private val ring = Ring<WebWindow>(); private var ringYaw = 0.0; private var ringPitch = 0.0; private val leash = Leash()
    val menu = Menu(halfW); val panel = Panel(halfW); val rest = Rest(halfW); val keys = Keyboard(halfW, keys)
    /** With the phone in the hand: so far down the screen reaches (radians). The keyboard stays on it. */
    var reach = 2.0
    /** What lies over the windows now, and takes every pinch: the settings or the menu. */
    private val above get() = if (panel.open) panel.sheet else if (menu.open) menu.sheet else null
    val hand = HandPointer()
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
    private val dir = DoubleArray(3); private val gaze = Quat.identity()
    private var placed = false; private var started = 0L; private var time = 0L; private var asked = false; private var moving: WebWindow? = null; private var toward: WebWindow? = null; private var base = 0.0
    /** What's below the page counts too: in front of you is the middle of it all. */
    private fun lift(w: WebWindow) = 80 * w.scale / w.far
    // A finger on the screen, for the phone in the hand: it points where it touches. A quick tap can begin and end in one frame
    private var finger = false; private var fingerEvent: HandPointer.Event? = null; private var fingerNext: HandPointer.Event? = null; private var fx = 0.0; private var fy = 0.0

    /** Everything back before you, as it stands: the window you use in the middle. */
    fun toFront() { if (!hidden) asked = true }

    /** How much of the windows is to be seen: 0 while they're hidden. They stay open, and where they are.
     *  Only two fingers bring them back, or a window opened or chosen in the menu. */
    val view = Spring(1.0, 0.35)
    val hidden get() = view.to == 0.0
    private fun hide() { endTyping(); input.cancel(); held = null; view.to = 0.0 }
    private fun hideOrShow() { if (hidden) view.to = 1.0 else hide() }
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
    fun endTyping(left: Boolean = false) { if (!keys.open) return; if (keys.listening) out.listen(false, keys.hindi); keys.hide(); out.typed(keys.id, left) }
    /** Heard: words to type. */
    fun heard(text: String?) { keys.listening = false; if (keys.open && !text.isNullOrBlank()) send(keys.say(text)) }
    private fun send(e: Keyboard.Edit) = out.type(keys.id, e, keys.sent)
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
    fun showMenu() { endTyping(); input.cancel(); held = null; panel.hide(); menu.show(windows); menu.sheet.put(Quat.yaw(gaze), Quat.pitch(gaze)); menu.sheet.shown.to = 1.0 }
    /** As it was kept from the last time. */
    fun set(s: Settings) { panel.set(s); hand.reach = s.pinch }
    fun showPanel() { endTyping(); input.cancel(); held = null; hideMenu(); panel.show(); panel.sheet.put(Quat.yaw(gaze), Quat.pitch(gaze) - 0.02) }
    /** The page of cards about a window's website; and a question, answered with a card. */
    fun showSite(s: Panel.Site) { showPanel(); panel.about(s) }
    fun ask(title: String, text: String) { showPanel(); panel.ask(title, text) }
    fun hideMenu() { menu.sheet.shown.to = 0.0; menu.hot = null }
    fun finger(e: HandPointer.Event?, x: Double, y: Double) { if (e != null) { if (fingerEvent == null) fingerEvent = e else fingerNext = e }; fx = x; fy = y }

    /** A new window, before you; what's there goes aside. place: how it was; then it only takes the next place around you. */
    fun open(id: Int, place: Place? = null, app: String? = null): WebWindow {
        hideMenu(); if (place == null) panel.hide(); view.to = 1.0; val w = WebWindow(halfW, far, id, app); w.less = less
        if (place != null) { w.set(place.size, place.far); windows.add(0, w); ring.add(w); if (ring.middle === w) here(w) }
        else { w.set(panel.now.size, panel.now.far * far / 2.0); windows.add(w); ring.open(w); here(w) }
        // It appears where it belongs, the others glide
        w.put(ringYaw, ringPitch); w.follow = place?.follow == true; home(); val y = w.goalYaw; val p = w.goalPitch; w.set(w.grow.to, w.goalFar); w.put(y, p)
        shine(); return w
    }
    /** In the box the room is shown larger, and all that's in it: windows and menus are made smaller by that, and look as before. */
    fun larger(zoom: Double) { less = (ROOMY + (GROWN - ROOMY) * ((zoom - 1) / 0.4).coerceIn(0.0, 1.0)) * minOf(1.0, 1 / zoom); for (w in windows) w.less = less; menu.sheet.less = less; panel.sheet.less = less; rest.sheet.less = less; keys.sheet.less = less; if (windows.isNotEmpty()) home() }
    private var less = 1.0
    /** The middle of it all is where you look. */
    private fun here(w: WebWindow) { ringYaw = Quat.yaw(gaze); ringPitch = Quat.pitch(gaze) + lift(w) }

    /** One that's open already, before you. */
    private fun bring(w: WebWindow) { view.to = 1.0; use(w); ring.middle?.let { ring.swap(it, w) }; here(w); home() }
    /** Those that follow go to their places too, and begin from there. */
    private fun home() { for (w in windows) if (w.follow) w.leash.put(Quat.yaw(gaze), Quat.pitch(gaze)); arrange(home = true) }
    /** It follows you from now on, or stays: then before you. */
    private fun followOrStay(w: WebWindow) {
        if (w.follow) { w.follow = false; bring(w); return }
        w.follow = true; w.leash.put(Quat.yaw(gaze), Quat.pitch(gaze)); place(w); arrange()
    }
    private fun place(w: WebWindow) { w.aside = Leash.turn(w.goalYaw - w.leash.yaw); w.above = w.goalPitch - w.leash.pitch }
    /** What follows you comes along. */
    private fun along(head: DoubleArray) {
        val y = Quat.yaw(head); val p = Quat.pitch(head)
        if (asked) for (w in windows) if (w.follow) { w.leash.put(y, p); w.glide(y + w.aside, p + w.above) }
        if (!placed || input.active || above != null) return
        for (w in windows) if (w.follow && !w.closing && w.leash.step(y, p, maxOf(w.aside, 0.0) + w.left * MOST_OF, maxOf(-w.aside, 0.0) + w.right * MOST_OF,
                maxOf(w.above, 0.0) + WebWindow.H / 2 * w.pixel, maxOf(-w.above, 0.0) + WebWindow.BELOW * w.pixel)) w.glide(w.leash.yaw + w.aside, w.leash.pitch + w.above)
        // All of them, if that's wished: when you look past the last one, the middle one comes before you
        val m = ring.middle; if (m == null || !panel.now.on(Choice.FOLLOW)) return
        if (!leash.going) leash.put(ringYaw, ringPitch)
        var left = 0.0; var right = 0.0; var up = 0.0; var down = 0.0
        for (w in windows) if (!w.follow && !w.closing) {
            val a = Leash.turn(w.goalYaw - ringYaw); val b = w.goalPitch - ringPitch
            left = maxOf(left, a + w.left * MOST_OF); right = maxOf(right, -a + w.right * MOST_OF); up = maxOf(up, b + WebWindow.H / 2 * w.pixel); down = maxOf(down, -b + WebWindow.BELOW * w.pixel)
        }
        if (left > 0 && leash.step(y, p, left, right, up, down)) { ringYaw = leash.yaw; ringPitch = leash.pitch; arrange() }
    }

    private fun choose(c: Menu.Card) {
        if (c === menu.star) { menu.own = !menu.own; menu.hot = null; return }
        hideMenu(); if (c === menu.gear) return showPanel()
        c.window?.let { if (it in windows && !it.closing) bring(it); return }
        val app = c.app ?: return
        val there = if (app.id == App.BROWSER) null else windows.lastOrNull { it.app == app.id && !it.closing }
        if (there != null) bring(there) else if (windows.count { !it.closing } >= MOST) out.full() else out.open(app)
    }

    fun close(w: WebWindow) {
        if (held === w) input.cancel()
        val middle = ring.middle === w; w.shown.to = 0.0; val next = front
        ring.remove(w, next); if (middle && next != null) use(next)
        arrange(); shine()
    }

    /** All that are open, the outermost first; the last is the one before you. */
    fun places(): List<Place> = ring.all().asReversed().map { Place(it.id, it.goalFar, it.grow.to, it.follow) }

    /** Everything to its place: side by side around you, as wide as they are; from the sixth on in a second row above, its
     *  middle before you too. */
    private fun arrange(at: Boolean = false, home: Boolean = at) {
        val m = ring.middle ?: return
        // (one that follows keeps its place here free, for when it comes back)
        fun go(w: WebWindow, yaw: Double, pitch: Double) {
            if (w === moving || w.follow && !home) return
            if (at) w.put(yaw, pitch) else w.glide(yaw, pitch)
            if (w.follow) place(w)
        }
        // How high first: how wide they are depends on it
        var top = 0.0; var low = 0.0
        for (w in ring.low) if (w != null) { w.back = if (w.follow) FRONT else 1.0; top = maxOf(top, WebWindow.H / 2 * w.pixel); low = maxOf(low, WebWindow.BELOW * w.pixel); go(w, w.goalYaw, ringPitch) }
        var right = -m.right; var left = m.left; go(m, ringYaw, ringPitch)
        for (i in 1 until Ring.SPOTS) {
            val w = ring.low[i] ?: continue
            if (i % 2 == 1) { val y = right - GAP - w.left; right = y - w.right; go(w, ringYaw + y, ringPitch) } else { val y = left + GAP + w.right; left = y + w.left; go(w, ringYaw + y, ringPitch) }
        }
        val row = ring.row(); if (row.isEmpty()) return
        for (w in row) { w.back = if (w.follow) FRONT else BACK; go(w, w.goalYaw, ringPitch + top + GAP + WebWindow.BELOW * w.pixel) }
        fun wide() = row.sumOf { it.left + it.right + GAP }
        // Looking up steeply (lying down) it doesn't fit above: then it's below
        if (wide() > 2 * Math.PI || row.any { it.goalPitch > TOP }) for (w in row) go(w, w.goalYaw, ringPitch - low - GAP - WebWindow.H / 2 * w.pixel)
        var y = -wide() / 2
        for (w in row) { y += w.right + GAP / 2; go(w, ringYaw + y, w.goalPitch); y += w.left + GAP / 2 }
    }
    /** Whose place a window in your hand is over: its own (it was at yaw, pitch), or another one's. */
    private fun over(w: WebWindow, yaw: Double, pitch: Double): WebWindow {
        fun away(y: Double, p: Double) = hypot(HandPointer.around(y * HandPointer.POINTS, w.goalYaw * HandPointer.POINTS) / HandPointer.POINTS - w.goalYaw, p - w.goalPitch)
        var best = w; var far = away(yaw, pitch)
        if (w.follow) return w
        for (o in windows) if (o !== w && !o.closing && !o.follow) { val d = away(o.goalYaw, o.goalPitch); if (d < far) { far = d; best = o } }
        return best
    }

    private var besideAt = Long.MIN_VALUE / 2

    private fun shine() { val f = front; for (w in windows) w.front.to = if (w === f) 1.0 else 0.0 }
    private fun use(w: WebWindow) { if (front === w) return; windows.remove(w); windows.add(w); shine() }

    /** head: how the screen is turned now; eye: where you are; look: the hand model's newest result, if there is one, and how
     *  the screen was turned when its picture was taken; picture: when the camera picture on the screen was taken. */
    fun frame(now: Long, head: DoubleArray, eye: DoubleArray, look: HandLook?, lookFrom: DoubleArray, picture: Long) {
        val dt = if (time == 0L) 16 else now - time; time = now
        if (started == 0L) started = now
        head.copyInto(gaze)
        // For the first moment everything stays before your eyes, while you lift the phone; then it's left where it is
        if (!placed || asked) {
            base = Quat.pitch(head).coerceIn(-WebWindow.STEEP, WebWindow.STEEP)
            if (menu.open) if (placed) menu.sheet.glide(Quat.yaw(head), base) else menu.sheet.put(Quat.yaw(head), base)
            if (panel.open) if (placed) panel.sheet.glide(Quat.yaw(head), base - 0.02) else panel.sheet.put(Quat.yaw(head), base - 0.02)
        }
        val m = ring.middle
        if (!placed) for (w in windows) if (w.follow) w.leash.put(Quat.yaw(head), Quat.pitch(head))
        if (m != null && (!placed || asked)) { here(m); arrange(at = !placed) }
        along(head)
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
        if (!hands && e == HandPointer.Event.DOWN) e = null
        if (hand.fistHeld) { hand.fistTaken(); out.note("FIST"); out.buzz(); if (panel.open) panel.hide() else if (menu.open) hideMenu() else if (keys.open) endTyping(true) else toFront() }
        if (hand.palmHeld) { hand.palmTaken(); if (!input.active) { out.note("PALM"); out.buzz(); if (panel.open) panel.hide() else toggleMenu() } }
        val any = front != null
        if (hand.twoHeld) { hand.twoTaken(); if (!input.active && any && above == null) { out.note(if (hidden) "SHOW" else "HIDE"); out.buzz(); hideOrShow() } }
        if (hand.crossHeld) { hand.crossTaken(); if (!input.active && any && above == null) { out.note("CLOSE ALL"); out.buzz(); closeAll() } }
        view.step(dt)
        val touch = fingerEvent
        if (touch != null || finger) {
            // (if a hand was pressing: let go of that)
            if (!finger) { input.cancel(); held = null }
            finger = true; e = touch; fingerEvent = fingerNext; fingerNext = null
            Quat.rotate(head, fx, -fy, -1.0, dir)
            hand.pointer.x = HandPointer.around(atan2(dir[0], -dir[2]) * HandPointer.POINTS, hand.pointer.x)
            hand.pointer.y = -atan2(dir[1], hypot(dir[0], dir[2])) * HandPointer.POINTS
        }
        if (keys.open) { val w = front; if (w == null || w.id != keys.id) endTyping() else if (w !== moving) under(w, false) }
        HandPointer.direction(hand.pointer.x, hand.pointer.y, dir)
        find(eye)
        // A pinch just beside something: what you pointed at a moment ago is meant, or what the fingertip is on now
        if (!finger) {
            if (over == WebWindow.Part.NONE || over == WebWindow.Part.BOARD) { if (e == HandPointer.Event.DOWN) nearby(now, eye) }
            else if (!closed) { lastX = hand.pointer.x; lastY = hand.pointer.y; lastAt = now }
        }
        input.hover(over != WebWindow.Part.NONE)
        when (e) {
            HandPointer.Event.DOWN -> if (above != null && over == WebWindow.Part.NONE) { val x = u - WebWindow.W / 2; val y = v - WebWindow.H / 2; if (panel.open) { if (!cursor || panel.outside(x, y)) panel.hide() } else if (!cursor || menu.outside(x, y)) hideMenu() } else if (finger && over == WebWindow.Part.NONE) { if (now - besideAt < TWICE) { out.note("TWICE"); showMenu() } else { out.note("BESIDE"); toFront() }; besideAt = now } else { held = at; if (over != WebWindow.Part.NONE) at?.let { if (it in windows) use(it) }; input.press(now, hand.lockedUntil) }
            HandPointer.Event.UP -> { input.release(spot()); held = null }
            HandPointer.Event.CANCEL -> { input.cancel(); held = null }
            null -> Unit
        }
        // Both hands: the window you hold gets bigger or smaller
        if (!finger && (moving != null || input.state == Input.State.RESIZE)) input.resize(hand.apart, moving)
        input.step(now, closed)
        if (!input.active) held = null
        if (finger && (e == HandPointer.Event.UP || e == HandPointer.Event.CANCEL)) finger = false
        // What the eye sees of it
        for (w in windows) {
            val part = if (w !== at) WebWindow.Part.NONE else if (pressed != WebWindow.Part.NONE) pressed else over
            if (with(w) { part.button }) { if (part != w.lit) { w.lit = part; w.light.set(0.0) }; w.light.to = 1.0 } else w.light.to = 0.0
            w.grip.to = if (moving === w || part == WebWindow.Part.HANDLE || part == WebWindow.Part.BAR) 1.0 else 0.0
            w.awake.to = if (moving === w || part != WebWindow.Part.NONE) 1.0 else 0.0
            w.step(dt)
        }
        var i = windows.size; while (--i >= 0) { val w = windows[i]; if (w.closing && w.shown.x < 0.03) { windows.removeAt(i); if (at === w) { at = null; cursor = false }; out.closed(w) } }
        menu.step(dt); panel.step(dt); keys.sheet.grip.to = if (carried || at === keys.sheet && over == WebWindow.Part.HANDLE) 1.0 else 0.0; keys.step(dt); if (allow == Allow.ALL && rest.frame(now, panel.now.rest, head)) out.rest()
        press.to = if (closed) 1.0 else 0.0; near.to = if (closed) 1.0 else hand.near; finds.to = if (cursor) 1.0 else 0.0
        press.step(dt); near.step(dt); finds.step(dt)
    }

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
        cursor = false; over = WebWindow.Part.NONE; menu.hot = null; panel.hot = null; if (typing == null) keys.point(null)
        if (!finger && !hand.visible) return
        val top = above; if (hidden && top == null) return
        val h = held
        if (h === keys.sheet) { if (h.meet(eye, dir)) on(h); over = if (typing != null) WebWindow.Part.KEY else if (carried) WebWindow.Part.HANDLE else WebWindow.Part.BOARD; return }
        if (h != null) { if (h.meet(eye, dir)) { on(h); over = part(h) }; return }
        if (top != null) { if (top.meet(eye, dir)) { on(top); over = part(top) }; return }
        if (keys.open && keys.sheet.meet(eye, dir)) {
            val s = keys.sheet; val x = s.u - WebWindow.W / 2; val y = s.v - WebWindow.H / 2
            if (keys.covers(x, y)) { on(s); val k = keys.find(x, y); keys.point(k); over = if (k != null) WebWindow.Part.KEY else if (keys.grabs(x, y)) WebWindow.Part.HANDLE else WebWindow.Part.BOARD; return }
        }
        for (pass in 0..1) for (i in windows.indices.reversed()) {
            // (those that follow you lie over the others)
            val w = windows[i]; if (w.follow != (pass == 0) || w.closing || !w.meet(eye, dir)) continue
            val part = part(w)
            if (part != WebWindow.Part.NONE || w.covers(w.u, w.v)) { on(w); over = part; return }
        }
        val f = front ?: return
        if (f.meet(eye, dir)) on(f)
    }
    private fun part(w: WebWindow): WebWindow.Part {
        val x = w.u - WebWindow.W / 2; val y = w.v - WebWindow.H / 2
        return if (w === panel.sheet) { val c = if (panel.open) panel.find(x, y) else null; panel.hot = c; if (c != null) WebWindow.Part.CARD else WebWindow.Part.NONE }
        else if (w === menu.sheet) { val c = if (menu.open) menu.find(x, y) else null; menu.hot = c; if (c != null) WebWindow.Part.CARD else WebWindow.Part.NONE }
        else {
            val p = w.part(w.u, w.v)
            // Its page works once it's before you.
            if (w === ring.middle || w === moving || w.follow) p else if (p == WebWindow.Part.PAGE) WebWindow.Part.BRING else p
        }
    }
    /** What a press is on: a part, or a card. */
    private fun spot(): Any? = if (over == WebWindow.Part.CARD) panel.hot ?: menu.hot else over
    private fun on(w: WebWindow) { cursor = true; at = w; u = w.u; v = w.v }

    override fun target(): Input.Target = when (over) {
        WebWindow.Part.NONE, WebWindow.Part.BOARD -> { out.note("NOTHING@${(u - WebWindow.W / 2).toInt()},${(v - WebWindow.H / 2).toInt()}"); Input.Target(Input.Kind.NOTHING) }
        WebWindow.Part.KEY -> Input.Target(Input.Kind.SEEK, keys.hot)
        WebWindow.Part.PAGE -> Input.Target(Input.Kind.PAGE, at)
        WebWindow.Part.BAR, WebWindow.Part.HANDLE -> Input.Target(Input.Kind.GRAB, win = at)
        else -> if (panel.hot?.item == Panel.Item.LIGHT) Input.Target(Input.Kind.SEEK) else Input.Target(Input.Kind.BUTTON, spot())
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

    /** It hangs on your hand. Over another window's place the two change places; the middle one takes all with it. Pulled towards you or pushed away it comes or goes. */
    override fun drag(win: Any?): Input.Hold {
        if (win === keys.sheet) return carry()
        val w = win as WebWindow; val p = hand.pointer; val yaw = w.goalYaw; val pitch = w.goalPitch; val x = p.x; val y = p.y; val depth = hand.depth; val far0 = w.goalFar; val byHand = !finger
        out.note("GRAB${w.id}"); out.buzz(); moving = w; hand.carrying = true; toward = w
        return object : Input.Hold {
            override fun move() {
                if (byHand) { val k = hand.depth / depth; w.distance(far0 * (if (k > PULL) k / PULL else if (k < 1 / PULL) k * PULL else 1.0).pow(1.6)) }
                w.glide(yaw - (p.x - x) / HandPointer.POINTS, pitch - (p.y - y) / HandPointer.POINTS, quick = true)
                val o = over(w, yaw, pitch); if (o !== toward) { toward = o; out.buzz() }
            }
            override fun end(cancelled: Boolean) {
                out.note("DROP${w.id}"); moving = null; hand.carrying = false; val o = over(w, yaw, pitch)
                if (w.follow) place(w) else if (o !== w) ring.swap(w, o) else if (w === ring.middle) { ringYaw = w.goalYaw; ringPitch = w.goalPitch }
                arrange()
            }
        }
    }

    override fun down(el: Any?) { pressed = el as? WebWindow.Part ?: WebWindow.Part.CARD }
    override fun up(el: Any?) { pressed = WebWindow.Part.NONE }
    override fun click(el: Any?) {
        val w = held ?: return; out.buzz(); if (el !is WebWindow.Part) out.note("CARD") else out.note("$el")
        when (el) {
            is Menu.Card -> choose(el)
            is Panel.Card -> set(el)
            WebWindow.Part.BRING -> { ring.middle?.let { ring.swap(it, w) }; if (windows.any { it.follow }) home() else arrange() }
            WebWindow.Part.FOLLOW -> { out.note(if (w.follow) "STAY${w.id}" else "FOLLOW${w.id}"); followOrStay(w) }
            WebWindow.Part.MORE -> out.more(w)
            WebWindow.Part.BACK -> out.back(w); WebWindow.Part.RELOAD -> out.reload(w); WebWindow.Part.CLOSE -> close(w)
            else -> w.grow.to = (w.grow.to * if (el == WebWindow.Part.BIGGER) WebWindow.STEP else 1 / WebWindow.STEP).coerceIn(WebWindow.SMALLEST, WebWindow.BIGGEST)
        }
        if (el == WebWindow.Part.BIGGER || el == WebWindow.Part.SMALLER) arrange()
    }
    private fun set(c: Panel.Card) {
        val i = c.item; val was = panel.now
        when (i) {
            Panel.Item.FIT, Panel.Item.WELCOME -> { panel.hide(); out.again(i) }
            Panel.Item.KEEP, Panel.Item.DESKTOP -> panel.site?.let { out.site(i, it.id) }
            Panel.Item.HOME -> { panel.hide(); panel.site?.let { out.site(i, it.id) } }
            Panel.Item.YES, Panel.Item.NO -> { panel.hide(); out.answer(i == Panel.Item.YES) }
            Panel.Item.CLEAR -> if (panel.sure()) out.clear()
            else -> if (i == Panel.Item.BACK && panel.page == Panel.Page.SITE) panel.hide() else if (panel.press(c)) { follow(was, panel.now); out.changed(panel.now) }
        }
    }
    /** The windows that are open show at once what was chosen. */
    private fun follow(was: Settings, now: Settings) {
        hand.reach = now.pinch
        if (was.size != now.size || was.far != now.far) { for (w in windows) if (!w.closing) { if (was.size != now.size) w.grow.to = now.size; if (was.far != now.far) w.distance(now.far * far / 2.0) }; arrange() }
        // (without its sign nobody could bring them back)
        if (!now.on(Choice.TWO)) view.to = 1.0
    }
    override fun has(win: Any) = win in windows || win === keys.sheet && keys.open
    override fun miss() = out.note("MISS")
    // Not here yet: lists, drawing (step 9)
    private object Nothing : Input.Hold { override fun move() = Unit }
    override fun scroll(el: Any?, y0: Double): Input.Hold = Nothing
    /** The slider in the settings: it goes where you point, until you let go. */
    override fun seek(el: Any?): Input.Hold {
        if (el is Keyboard.Key) return key(el)
        out.buzz(); panel.slide(u - WebWindow.W / 2)
        return object : Input.Hold {
            // (the fingers opening pull the cursor a little: that's no wish)
            override fun move() { if (!hand.opening || finger) panel.slide(u - WebWindow.W / 2) }
            override fun end(cancelled: Boolean) = out.changed(panel.now)
        }
    }
    override fun draw(): Input.Hold = Nothing
    /** The key being held. */
    var typing: Keyboard.Key? = null; private set
    /** It types as the fingers meet, not when they part: that's quicker. Held, delete goes on by itself. */
    private fun key(k: Keyboard.Key): Input.Hold {
        typing = k; out.buzz(); var again = time + 450; val e = keys.press(k); if (e != null) send(e)
        when (k.kind) {
            Keyboard.Kind.GO -> { out.enter(keys.id); if (keys.field.go != Field.Go.ENTER && keys.field.go != Field.Go.SEND && keys.field.go != Field.Go.NEXT) endTyping() }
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
        moving = w; hand.carrying = true; out.buzz()
        return object : Input.Resizing {
            override fun move(d: Double) { w.grow.to = (size * d / far).coerceIn(WebWindow.SMALLEST, WebWindow.BIGGEST) }
            override fun end() { moving = null; hand.carrying = false; arrange() }
        }
    }
    override fun box(el: Any?): Any? = null
    override fun front(win: Any) = use(win as WebWindow)

    private companion object {
        const val SETTLE = 1200L; const val MOST = 9; const val TWICE = 400L; const val BESIDE = 32.0      // points: 4.5 degrees
        const val TOP = 1.0; const val BACK = 1.15        // the upper row: so high may its middle be (radians), so many times as far away
        const val FRONT = 0.92                            // one that follows you: a little nearer than the others
        const val MOST_OF = 0.8                           // so much of a window may you look across before it follows
        const val GAP = 0.02                              // between two windows (radians)
        /** Windows in the box: so the room is seen around them, and a hand at their edges by the camera. */
        const val ROOMY = 0.87; const val GROWN = 0.95   // (in a room that fills the box there's space for larger ones: more dots for each letter)
        const val HOME = 0.06; const val KEYS_FAR = 2.0    // so near its own place the keyboard goes back to it; so far away it may be
        const val LOWEST = 0.5                            // the keyboard's middle, below the window's (radians)
        const val PULL = 1.2                              // so much nearer or further may the hand be before the window comes or goes
    }
}
