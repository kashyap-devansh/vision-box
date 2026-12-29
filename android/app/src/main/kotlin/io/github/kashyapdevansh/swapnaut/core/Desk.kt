package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow

/* What's in the room and what your hand does to it: the hand, the windows and the state of a press, put together once a frame.
   Times in ms. What happens outside (a page touched, a buzz) goes to `out`. halfW, far: how big and how far a new window is. */
class Desk(private val out: Out, private val halfW: Double, private val far: Double) : Input.Actions {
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
        /** For the numbers: a pinch closed or opened, seen this many ms after it happened. */
        fun turned(e: HandPointer.Event, late: Long)
    }
    /** Where a window is, from the one you use. */
    class Place(val id: Int, val yaw: Double, val pitch: Double, val far: Double, val size: Double)

    /** From back to front; the last is the one you use. */
    val windows = ArrayList<WebWindow>()
    val front get() = windows.lastOrNull { !it.closing }
    val menu = Menu(halfW)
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
    private var placed = false; private var started = 0L; private var time = 0L; private var asked = false; private var moving: WebWindow? = null; private var snapped = false; private var base = 0.0; private var had = false
    /** How far below you the small bar is: under the windows. */
    private val below = if (halfW < 0.8) 0.4 else 0.56
    /** What's below the page counts too: in front of you is the middle of it all. */
    private fun lift(w: WebWindow) = 80 * w.scale / w.far
    // A finger on the screen, for the phone in the hand: it points where it touches. A quick tap can begin and end in one frame
    private var finger = false; private var fingerEvent: HandPointer.Event? = null; private var fingerNext: HandPointer.Event? = null; private var fx = 0.0; private var fy = 0.0

    /** Everything back before you, as it stands: the window you use in the middle. */
    fun toFront() { asked = true }
    fun toggleMenu() { if (menu.open) hideMenu() else showMenu() }
    fun showMenu() { input.cancel(); held = null; menu.show(windows); menu.sheet.put(Quat.yaw(gaze), Quat.pitch(gaze) - 0.02); menu.sheet.shown.to = 1.0; menu.dock.shown.to = 0.0 }
    fun hideMenu() { menu.sheet.shown.to = 0.0; menu.dock.shown.to = 1.0; menu.hot = null }
    fun finger(e: HandPointer.Event?, x: Double, y: Double) { if (e != null) { if (fingerEvent == null) fingerEvent = e else fingerNext = e }; fx = x; fy = y }

    /** A new window, before you; what's there makes room. place: where it was, from the one you used then. */
    fun open(id: Int, place: Place? = null, app: String? = null): WebWindow {
        hideMenu(); val w = WebWindow(halfW, far, id, app); val yaw = Quat.yaw(gaze); val pitch = Quat.pitch(gaze)
        if (place != null) { w.set(place.size, place.far); val f = front; w.put((f?.goalYaw ?: yaw) + place.yaw, (f?.goalPitch ?: (pitch + lift(w))) + place.pitch); windows.add(0, w) }
        else { w.put(yaw, pitch + lift(w)); windows.add(w); makeRoom(w) }
        shine(); return w
    }

    /** One that's open already, before you. */
    private fun bring(w: WebWindow) { use(w); w.glide(Quat.yaw(gaze), Quat.pitch(gaze) + lift(w)); makeRoom(w) }

    private fun choose(c: Menu.Card) {
        hideMenu(); c.window?.let { if (it in windows && !it.closing) bring(it); return }
        val app = c.app ?: return
        val there = if (app.id == App.BROWSER) null else windows.lastOrNull { it.app == app.id && !it.closing }
        if (there != null) bring(there) else if (windows.count { !it.closing } >= MOST) out.full() else out.open(app)
    }

    fun close(w: WebWindow) { if (held === w) input.cancel(); w.shown.to = 0.0; shine() }

    /** Where everything is; the one you use last. */
    fun places(): List<Place> { val f = front ?: return emptyList(); return windows.filter { !it.closing }.map { Place(it.id, it.goalYaw - f.goalYaw, it.goalPitch - f.goalPitch, it.far, it.grow.to) } }

    /** Windows that would be behind this one go aside, each to the side it's on, the next ones further out. */
    private fun makeRoom(w: WebWindow) {
        val others = windows.filter { it !== w && !it.closing && abs(it.goalPitch - w.goalPitch) < (it.tall + w.tall) / 2 }
        fun off(o: WebWindow) = HandPointer.around(o.goalYaw * HandPointer.POINTS, w.goalYaw * HandPointer.POINTS) / HandPointer.POINTS - w.goalYaw
        val right = others.filter { off(it) < -0.02 }.toMutableList(); val left = others.filter { off(it) > 0.02 }.toMutableList()
        for (o in others) if (abs(off(o)) <= 0.02) (if (right.size <= left.size) right else left).add(o)
        var edge = w.goalYaw - w.right
        for (o in right.sortedByDescending(::off)) { if (w.goalYaw + off(o) + o.left > edge - GAP) o.glide(edge - GAP - o.left, w.goalPitch); edge = o.goalYaw - o.right }
        edge = w.goalYaw + w.left
        for (o in left.sortedBy(::off)) { if (w.goalYaw + off(o) - o.right < edge + GAP) o.glide(edge + GAP + o.right, w.goalPitch); edge = o.goalYaw + o.left }
    }

    private fun shine() { val f = front; for (w in windows) w.front.to = if (w === f) 1.0 else 0.0 }
    private fun use(w: WebWindow) { if (front === w) return; windows.remove(w); windows.add(w); shine() }

    /** head: how the screen is turned now; eye: where you are; look: the hand model's newest result, if there is one, and how
     *  the screen was turned when its picture was taken; picture: when the camera picture on the screen was taken. */
    fun frame(now: Long, head: DoubleArray, eye: DoubleArray, look: HandLook?, lookFrom: DoubleArray, picture: Long) {
        val dt = if (time == 0L) 16 else now - time; time = now
        if (started == 0L) started = now
        head.copyInto(gaze)
        // For the first moment everything stays before your eyes, while you lift the phone; then it's left where it is
        val f = front
        if (!placed || asked) {
            base = Quat.pitch(head).coerceIn(-WebWindow.STEEP, WebWindow.STEEP)
            if (menu.open) if (placed) menu.sheet.glide(Quat.yaw(head), base - 0.02) else menu.sheet.put(Quat.yaw(head), base - 0.02)
            if (placed) menu.dock.glide(Quat.yaw(head), base - below) else menu.dock.put(Quat.yaw(head), base - below)
        }
        // The small bar turns with you, once you've turned far enough
        val dockOff = HandPointer.around(Quat.yaw(head) * HandPointer.POINTS, menu.dock.goalYaw * HandPointer.POINTS) / HandPointer.POINTS - menu.dock.goalYaw
        if (abs(dockOff) > FOLLOW) menu.dock.glide(menu.dock.goalYaw + dockOff, base - below)
        if (f != null && (!placed || asked)) {
            val y = HandPointer.around(Quat.yaw(head) * HandPointer.POINTS, f.goalYaw * HandPointer.POINTS) / HandPointer.POINTS - f.goalYaw; val p = Quat.pitch(head) + lift(f) - f.goalPitch
            for (w in windows) if (!placed) w.put(w.goalYaw + y, w.goalPitch + p) else w.glide(w.goalYaw + y, w.goalPitch + p)
        }
        if (!placed) placed = now - started > SETTLE
        asked = false

        if (leaving?.leave(now) == true) leaving = null
        var e = if (look != null) hand.look(look, lookFrom, now) else null
        e = hand.frame(now, picture, input.active, e)
        if (e == HandPointer.Event.DOWN || e == HandPointer.Event.UP) out.turned(e, now - hand.turnedAt)
        if (hand.fistHeld) { hand.fistTaken(); out.buzz(); if (menu.open && windows.any { !it.closing }) hideMenu() else toFront() }
        val touch = fingerEvent
        if (touch != null || finger) {
            // (if a hand was pressing: let go of that)
            if (!finger) { input.cancel(); held = null }
            finger = true; e = touch; fingerEvent = fingerNext; fingerNext = null
            Quat.rotate(head, fx, -fy, -1.0, dir)
            hand.pointer.x = HandPointer.around(atan2(dir[0], -dir[2]) * HandPointer.POINTS, hand.pointer.x)
            hand.pointer.y = -atan2(dir[1], hypot(dir[0], dir[2])) * HandPointer.POINTS
        }
        HandPointer.direction(hand.pointer.x, hand.pointer.y, dir)
        find(eye)
        input.hover(over != WebWindow.Part.NONE)
        when (e) {
            HandPointer.Event.DOWN -> if (menu.open && over == WebWindow.Part.NONE) { if ((!cursor || menu.outside(u - WebWindow.W / 2, v - WebWindow.H / 2)) && windows.any { !it.closing }) hideMenu() } else if (finger && over == WebWindow.Part.NONE) toFront() else { held = at; if (over != WebWindow.Part.NONE) at?.let { if (it in windows) use(it) }; input.press(now, hand.lockedUntil) }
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
        if (windows.isEmpty() && had && !menu.open) showMenu()
        had = windows.isNotEmpty()
        menu.dock.light.to = if (over == WebWindow.Part.DOCK) 1.0 else 0.0; menu.step(dt)
        press.to = if (closed) 1.0 else 0.0; near.to = if (closed) 1.0 else hand.near; finds.to = if (cursor) 1.0 else 0.0
        press.step(dt); near.step(dt); finds.step(dt)
    }

    /** The window under the cursor: the nearest to the front that has something there; else the sheet of the one you use. */
    private fun find(eye: DoubleArray) {
        cursor = false; over = WebWindow.Part.NONE; menu.hot = null
        if (!finger && !hand.visible) return
        val h = held
        if (h != null) { if (h.meet(eye, dir)) { on(h); over = part(h) }; return }
        if (menu.open) { if (menu.sheet.meet(eye, dir)) { on(menu.sheet); over = part(menu.sheet) }; return }
        if (menu.dock.meet(eye, dir)) { val part = part(menu.dock); if (part != WebWindow.Part.NONE) { on(menu.dock); over = part; return } }
        for (i in windows.indices.reversed()) {
            val w = windows[i]; if (w.closing || !w.meet(eye, dir)) continue
            val part = w.part(w.u, w.v)
            if (part != WebWindow.Part.NONE || w.covers(w.u, w.v)) { on(w); over = part; return }
        }
        val f = front ?: return
        if (f.meet(eye, dir)) on(f)
    }
    private fun part(w: WebWindow): WebWindow.Part {
        val x = w.u - WebWindow.W / 2; val y = w.v - WebWindow.H / 2
        return if (w === menu.sheet) { val c = if (menu.open) menu.find(x, y) else null; menu.hot = c; if (c != null) WebWindow.Part.CARD else WebWindow.Part.NONE }
        else if (w === menu.dock) if (abs(x) < Menu.DOCK_W + 16 && abs(y) < Menu.DOCK_H + 16) WebWindow.Part.DOCK else WebWindow.Part.NONE
        else w.part(w.u, w.v)
    }
    /** What a press is on: a part, or a card. */
    private fun spot(): Any? = if (over == WebWindow.Part.CARD) menu.hot else over
    private fun on(w: WebWindow) { cursor = true; at = w; u = w.u; v = w.v }

    override fun target(): Input.Target = when (over) {
        WebWindow.Part.NONE -> Input.Target(Input.Kind.NOTHING)
        WebWindow.Part.PAGE -> Input.Target(Input.Kind.PAGE, at)
        WebWindow.Part.BAR, WebWindow.Part.HANDLE -> Input.Target(Input.Kind.GRAB, win = at)
        else -> Input.Target(Input.Kind.BUTTON, spot())
    }

    override fun page(el: Any?): Input.Hold {
        leaving?.finish(time); leaving = null
        val w = el as WebWindow
        val t = PageTouch({ a, u, v, t -> out.page(w, a, u, v, t) }, u, v, time)
        out.buzz(); w.touchU = u; w.touchV = v; w.touchAt = time
        return object : Input.Hold {
            override fun move() { t.move(u, v, time, hand.opening && !finger, hand.moving && !finger); if (t.sliding) hand.sliding = true }
            override fun end(cancelled: Boolean) { if (!t.end(cancelled || hand.moving && !finger && !t.sliding, time)) leaving = t }
        }
    }

    /** It hangs on your hand: beside another window it snaps to it; pulled towards you or pushed away it comes or goes. */
    override fun drag(win: Any?): Input.Hold {
        val w = win as WebWindow; val p = hand.pointer; val yaw = w.goalYaw; val pitch = w.goalPitch; val x = p.x; val y = p.y; val depth = hand.depth; val far0 = w.far; val byHand = !finger
        out.buzz(); moving = w; hand.carrying = true; snapped = false
        return object : Input.Hold {
            override fun move() {
                if (byHand) { val k = hand.depth / depth; w.distance(far0 * (if (k > PULL) k / PULL else if (k < 1 / PULL) k * PULL else 1.0).pow(1.6)) }
                var ty = yaw - (p.x - x) / HandPointer.POINTS; var tp = pitch - (p.y - y) / HandPointer.POINTS; var snap = false; var best = SNAP
                for (o in windows) {
                    if (o === w || o.closing || abs(o.goalPitch - tp) > SNAP) continue
                    val oy = HandPointer.around(o.goalYaw * HandPointer.POINTS, ty * HandPointer.POINTS) / HandPointer.POINTS
                    val a = oy - o.right - GAP - w.left; val b = oy + o.left + GAP + w.right
                    val to = if (abs(a - ty) < abs(b - ty)) a else b
                    if (abs(to - ty) < best) { best = abs(to - ty); snap = true; ty = to; tp = o.goalPitch }
                }
                if (snap && !snapped) out.buzz()
                snapped = snap; w.glide(ty, tp, quick = true)
            }
            override fun end(cancelled: Boolean) { moving = null; hand.carrying = false }
        }
    }

    override fun down(el: Any?) { pressed = el as? WebWindow.Part ?: WebWindow.Part.CARD }
    override fun up(el: Any?) { pressed = WebWindow.Part.NONE }
    override fun click(el: Any?) {
        val w = held ?: return; out.buzz()
        when (el) {
            is Menu.Card -> choose(el); WebWindow.Part.DOCK -> showMenu()
            WebWindow.Part.BACK -> out.back(w); WebWindow.Part.RELOAD -> out.reload(w); WebWindow.Part.CLOSE -> close(w)
            else -> w.grow.to = (w.grow.to * if (el == WebWindow.Part.BIGGER) WebWindow.STEP else 1 / WebWindow.STEP).coerceIn(WebWindow.SMALLEST, WebWindow.BIGGEST)
        }
        if (el == WebWindow.Part.BIGGER) makeRoom(w)
    }
    override fun has(win: Any) = win in windows
    override fun miss() = Unit
    // Not here yet: lists, timelines, drawing (step 9)
    private object Nothing : Input.Hold { override fun move() = Unit }
    override fun scroll(el: Any?, y0: Double): Input.Hold = Nothing
    override fun seek(el: Any?): Input.Hold = Nothing
    override fun draw(): Input.Hold = Nothing
    override fun resize(win: Any, d: Double): Input.Resizing {
        val w = win as WebWindow; val size = w.grow.to; val far = d
        moving = w; hand.carrying = true; out.buzz()
        return object : Input.Resizing {
            override fun move(d: Double) { w.grow.to = (size * d / far).coerceIn(WebWindow.SMALLEST, WebWindow.BIGGEST) }
            override fun end() { moving = null; hand.carrying = false; if (w.grow.to > size) makeRoom(w) }
        }
    }
    override fun box(el: Any?): Any? = null
    override fun front(win: Any) = use(win as WebWindow)

    private companion object {
        const val SETTLE = 1200L; const val MOST = 6; const val FOLLOW = 0.3
        const val GAP = 0.02; const val SNAP = 0.07      // between two windows, and from how near they snap (radians)
        const val PULL = 1.2                              // so much nearer or further may the hand be before the window comes or goes
    }
}
