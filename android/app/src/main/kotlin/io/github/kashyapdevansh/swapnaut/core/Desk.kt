package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.atan2
import kotlin.math.hypot

/* What's in the room and what your hand does to it: the hand, the window and the state of a press, put together once a frame.
   Times in ms. What happens outside (a page touched, a buzz) goes to `out`. */
class Desk(val window: WebWindow, private val out: Out) : Input.Actions {
    interface Out {
        fun page(a: PageTouch.Action, u: Double, v: Double, t: Long)
        fun back()
        fun reload()
        fun buzz()
        /** For the numbers: a pinch closed or opened, seen this many ms after it happened. */
        fun turned(e: HandPointer.Event, late: Long)
    }

    val hand = HandPointer()
    private val input = Input(hand.pointer, this)
    /** What the cursor is on, and what is pressed (for showing it). */
    var over = WebWindow.Part.NONE; private set
    var pressed = WebWindow.Part.NONE; private set
    /** Is there a cursor, and where on the window's sheet (also beside the window). */
    var cursor = false; private set
    var u = 0.0; private set; var v = 0.0; private set
    // Movements for the eye. The window appears, buttons light up, the handle wakes, the cursor fills
    val shown = Spring(0.0, 0.5, 0.8).apply { to = 1.0 }
    val awake = Spring(0.0, 0.35); private val size = Spring(1.0, 0.3, 0.85)
    val light = Spring(0.0, 0.18); val grip = Spring(0.0, 0.25); val press = Spring(0.0, 0.12); val finds = Spring(0.0, 0.2); val near = Spring(0.0, 0.1)
    /** The button the light is on: it stays there while it goes out. */
    var lit = WebWindow.Part.BACK; private set
    /** The last touch on the page: where, and when (ms). */
    var touchU = 0.0; private set; var touchV = 0.0; private set; var touchAt = -10_000L; private set
    val closed get() = finger || hand.pinching

    /** A page let go of on the move: it gets a few more touches. */
    private var leaving: PageTouch? = null
    /** How far the hand went during the pinch (for the numbers). */
    val moved get() = hand.moved
    private val dir = DoubleArray(3)
    private var placed = false; private var started = 0L; private var time = 0L; private var gliding = false; private var asked = false; private var moving = false
    /** What's below the page counts too: in front of you is the middle of it all. */
    private val lift get() = 80 * window.scale / window.far
    private val yaw = Spring(0.0, 0.45, 0.85); private val pitch = Spring(0.0, 0.45, 0.85)
    private var finger = false; private var fx = 0.0; private var fy = 0.0; private var fingerEvent: HandPointer.Event? = null; private var fingerNext: HandPointer.Event? = null

    /** Everything back in front of you, with the next frame. */
    fun toFront() { input.cancel(); asked = true }

    /** A finger on the phone's screen, at these tangents (x right, y down) of what's shown. It goes before the hand. */
    fun finger(e: HandPointer.Event?, x: Double, y: Double) {
        fx = x; fy = y
        if (e == null) return
        if (fingerEvent == null) fingerEvent = e else fingerNext = e        // a quick tap: down and up between two frames
    }

    /** head: how the head is turned; eye: where the middle of the eyes is; look: a new result, and lookFrom: how the head was
     *  turned when its picture was taken; picture: when the picture on the screen was taken. */
    fun frame(now: Long, head: DoubleArray, eye: DoubleArray, look: HandLook?, lookFrom: DoubleArray, picture: Long) {
        if (started == 0L) { started = now; time = now }
        val dt = now - time; time = now
        // For the first moment it stays before your eyes, while you lift the phone; then it's left where it is
        if (!placed) { window.put(Quat.yaw(head), Quat.pitch(head) + lift); placed = now - started > SETTLE; asked = false }
        if (asked) {     // from where it is, the short way round
            asked = false; gliding = true; yaw.set(window.yaw); pitch.set(window.pitch)
            yaw.to = HandPointer.around(Quat.yaw(head) * HandPointer.POINTS, window.yaw * HandPointer.POINTS) / HandPointer.POINTS; pitch.to = Quat.pitch(head) + lift
        }
        if (gliding) { window.put(yaw.step(dt), pitch.step(dt)); gliding = yaw.x != yaw.to || pitch.x != pitch.to }

        if (leaving?.leave(now) == true) leaving = null
        var e = if (look != null) hand.look(look, lookFrom, now) else null
        e = hand.frame(now, picture, input.active, e)
        if (e == HandPointer.Event.DOWN || e == HandPointer.Event.UP) out.turned(e, now - hand.turnedAt)
        if (hand.fistHeld) { hand.fistTaken(); out.buzz(); toFront() }
        val touch = fingerEvent
        if (touch != null || finger) {
            // (if a hand was pressing: let go of that)
            if (!finger) input.cancel()
            finger = true; e = touch; fingerEvent = fingerNext; fingerNext = null
            Quat.rotate(head, fx, -fy, -1.0, dir)
            hand.pointer.x = HandPointer.around(atan2(dir[0], -dir[2]) * HandPointer.POINTS, hand.pointer.x)
            hand.pointer.y = -atan2(dir[1], hypot(dir[0], dir[2])) * HandPointer.POINTS
        }
        HandPointer.direction(hand.pointer.x, hand.pointer.y, dir)
        val meets = (finger || hand.visible) && window.meet(eye, dir)
        cursor = meets; if (meets) { u = window.u; v = window.v }
        over = if (meets) window.part(window.u, window.v) else WebWindow.Part.NONE
        input.hover(over != WebWindow.Part.NONE)
        when (e) {
            HandPointer.Event.DOWN -> if (finger && over == WebWindow.Part.NONE) toFront() else input.press(now, hand.lockedUntil)
            HandPointer.Event.UP -> input.release(over)
            HandPointer.Event.CANCEL -> input.cancel()
            null -> Unit
        }
        input.step(now, closed)
        if (finger && (e == HandPointer.Event.UP || e == HandPointer.Event.CANCEL)) finger = false
        // What the eye sees of it
        val button = if (pressed != WebWindow.Part.NONE) pressed else over
        if (with(window) { button.button }) { if (button != lit) { lit = button; light.set(0.0) }; light.to = 1.0 } else light.to = 0.0
        grip.to = if (moving || over == WebWindow.Part.HANDLE || over == WebWindow.Part.BAR) 1.0 else 0.0
        awake.to = if (moving || over != WebWindow.Part.NONE) 1.0 else 0.0; awake.step(dt)
        if (size.x != size.to) window.size = size.step(dt)
        press.to = if (closed) 1.0 else 0.0; near.to = if (closed) 1.0 else hand.near; finds.to = if (cursor) 1.0 else 0.0
        shown.step(dt); light.step(dt); grip.step(dt); press.step(dt); near.step(dt); finds.step(dt)
    }

    override fun target(): Input.Target = when (over) {
        WebWindow.Part.NONE -> Input.Target(Input.Kind.NOTHING)
        WebWindow.Part.PAGE -> Input.Target(Input.Kind.PAGE, over)
        WebWindow.Part.BAR, WebWindow.Part.HANDLE -> Input.Target(Input.Kind.GRAB, win = window)
        else -> Input.Target(Input.Kind.BUTTON, over)
    }

    override fun page(el: Any?): Input.Hold {
        leaving?.finish(time); leaving = null
        val t = PageTouch({ a, u, v, t -> out.page(a, u, v, t) }, window.u, window.v, time)
        out.buzz(); touchU = window.u; touchV = window.v; touchAt = time
        return object : Input.Hold {
            override fun move() { t.move(window.u, window.v, time, hand.opening && !finger, hand.moving && !finger); if (t.sliding) hand.sliding = true }
            override fun end(cancelled: Boolean) { if (!t.end(cancelled || hand.moving && !finger && !t.sliding, time)) leaving = t }
        }
    }

    override fun drag(win: Any?): Input.Hold {
        val p = hand.pointer; val yaw = window.yaw; val pitch = window.pitch; val x = p.x; val y = p.y
        out.buzz(); gliding = false; moving = true; hand.carrying = true
        return object : Input.Hold {
            override fun move() = window.put(yaw - (p.x - x) / HandPointer.POINTS, pitch - (p.y - y) / HandPointer.POINTS)
            override fun end(cancelled: Boolean) { moving = false; hand.carrying = false }
        }
    }

    override fun down(el: Any?) { pressed = el as WebWindow.Part }
    override fun up(el: Any?) { pressed = WebWindow.Part.NONE }
    override fun click(el: Any?) { out.buzz(); if (el == WebWindow.Part.BACK) out.back() else if (el == WebWindow.Part.RELOAD) out.reload()
        else size.to = (size.to * if (el == WebWindow.Part.BIGGER) WebWindow.STEP else 1 / WebWindow.STEP).coerceIn(WebWindow.SMALLEST, WebWindow.BIGGEST) }
    override fun has(win: Any) = true
    override fun miss() = Unit
    // Not here yet: lists, timelines, drawing and several windows (steps 4 and 9)
    private object Nothing : Input.Hold { override fun move() = Unit }
    override fun scroll(el: Any?, y0: Double): Input.Hold = Nothing
    override fun seek(el: Any?): Input.Hold = Nothing
    override fun draw(): Input.Hold = Nothing
    override fun resize(win: Any, d: Double) = object : Input.Resizing { override fun move(d: Double) = Unit; override fun end() = Unit }
    override fun box(el: Any?): Any? = null
    override fun front(win: Any) = Unit

    private companion object { const val SETTLE = 1200L }
}
