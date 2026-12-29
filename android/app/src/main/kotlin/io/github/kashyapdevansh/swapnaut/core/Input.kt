package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/* What a press is doing: one state at a time, one way in and out of each. From the website's js/input.js, which has the map;
   new here: PAGE, a press on a website, which gets the touch itself and decides on its own what it means.
   Knows nothing of hands, pages or windows. Times in ms, places in points (see HandPointer). */
class Input(private val ptr: Pointer, private val on: Actions) {
    enum class State { IDLE, HOVER, PRESSED, HELD, SCROLL, SEEK, DRAG, DRAW, RESIZE, PAGE }
    enum class Kind { NOTHING, GRAB, SEEK, SCROLL, BUTTON, WINDOW, DRAW, PAGE }
    class Pointer { var x = 0.0; var y = 0.0 }
    class Target(val kind: Kind, val el: Any? = null, val win: Any? = null)

    /** Something that follows the cursor until let go. cancelled: cut short, it must not count as done. */
    interface Hold { fun move(); fun end(cancelled: Boolean) = Unit }
    interface Resizing { fun move(d: Double); fun end() }

    interface Actions {
        fun target(): Target
        fun page(el: Any?): Hold
        fun drag(win: Any?): Hold
        fun scroll(el: Any?, y0: Double): Hold
        fun seek(el: Any?): Hold
        fun draw(): Hold
        fun resize(win: Any, d: Double): Resizing
        fun box(el: Any?): Any?
        fun has(win: Any): Boolean
        fun front(win: Any)
        fun down(el: Any?)
        fun up(el: Any?)
        fun click(el: Any?)
        fun miss()
    }

    var state = State.IDLE; private set
    private var over = false
    private var el: Any? = null; private var win: Any? = null; private var act: Hold? = null; private var size: Resizing? = null
    private var atX = 0.0; private var atY = 0.0; private var lastX = 0.0; private var lastY = 0.0
    private var waiting = false; private var wx = 0.0; private var wy = 0.0; private var wt = 0L; private var wt0 = 0L; private var settle = 0L
    private var tapWin: Any? = null; private var tapT = 0L

    val active get() = state != State.IDLE && state != State.HOVER

    private fun clear() { el = null; win = null; act = null; size = null; waiting = false }
    private fun go(to: State) {
        if (to == state) return
        check(to in EDGES.getValue(state)) { "input: $state -> $to" }
        state = to
    }
    private fun rest() { clear(); go(if (over) State.HOVER else State.IDLE) }
    private fun begin(s: State, a: Hold) { go(s); act = a }

    /** What's under the cursor changed. */
    fun hover(any: Boolean) { over = any; if (!active) go(if (any) State.HOVER else State.IDLE) }

    /** settled: until when the cursor is held still after a pinch. */
    fun press(now: Long, settled: Long = 0) {
        if (active) cancel()
        val t = on.target()
        atX = ptr.x; atY = ptr.y; lastX = ptr.x; lastY = ptr.y
        when (t.kind) {
            Kind.NOTHING -> return
            Kind.PAGE -> return begin(State.PAGE, on.page(t.el))
            Kind.DRAW -> return begin(State.DRAW, on.draw())
            Kind.GRAB -> { win = t.win; return begin(State.DRAG, on.drag(t.win)) }
            Kind.SEEK -> return begin(State.SEEK, on.seek(t.el))
            Kind.BUTTON -> { el = t.el; on.down(t.el); return go(State.PRESSED) }
            Kind.SCROLL, Kind.WINDOW -> Unit
        }
        val w = t.win
        if (w != null) {
            if (tapWin === w && now - tapT < TWICE) { tapWin = null; clear(); on.front(w); return }
            tapWin = w; tapT = now; win = w
            waiting = true; wx = ptr.x; wy = ptr.y; wt = now; wt0 = now; settle = max(now, settled) + SETTLE
        }
        if (t.kind == Kind.SCROLL) { el = t.el; begin(State.SCROLL, on.scroll(t.el, ptr.y)) } else if (w != null) go(State.HELD)
    }

    /** Every frame. closed: the fingers are (still) together. */
    fun step(now: Long, closed: Boolean) {
        if (!active || state == State.RESIZE) return
        val w = win
        if (w != null && !on.has(w)) return cancel()
        if (closed) { lastX = ptr.x; lastY = ptr.y }
        if (waiting) decide(now)
        if (state == State.PRESSED && abs(ptr.y - atY) > TO_SCROLL) {
            val box = on.box(el)
            if (box != null) { on.up(el); el = box; begin(State.SCROLL, on.scroll(box, atY)) }
        }
        act?.move()
    }

    /** A window you pinched, or a list in one: do you want to move the window? */
    private fun decide(now: Long) {
        if (now < settle) { wx = ptr.x; wy = ptr.y; wt0 = now }
        val dx = abs(ptr.x - wx); val dy = abs(ptr.y - wy); val m = hypot(dx, dy)
        val move = if (state == State.SCROLL) {
            val g = (m < 10 && now - wt0 > 300) || (dx > 24 && dx > 2 * dy)
            if (!g && dy > 14) waiting = false
            g
        } else m > 18 || now - wt > 250
        if (!move) return
        waiting = false; tapWin = null; el = null
        act?.end(false); act = null
        begin(State.DRAG, on.drag(win))
    }

    /** Let go. hovered: what's under the cursor now. */
    fun release(hovered: Any?) {
        if (!active || state == State.RESIZE) return
        if (state != State.PRESSED) {
            val nothing = act == null
            act?.end(false); rest()
            if (nothing) on.miss()
            return
        }
        val e = el; val hit = e == hovered || hypot(lastX - atX, lastY - atY) < SLIP
        on.up(e); rest()
        if (hit) on.click(e) else on.miss()
    }

    /** Both hands pinching, d apart: the window under the first one changes size. Null: one of them opened. */
    fun resize(d: Double?, w: Any?) {
        if (state == State.RESIZE) {
            if (d == null || !on.has(win!!)) { size!!.end(); rest() } else size!!.move(d)
            return
        }
        if (d == null || w == null) return
        if (active) cancel()
        win = w; go(State.RESIZE); size = on.resize(w, d)
    }

    /** Whatever was held is let go where it is; nothing is clicked. */
    fun cancel() {
        if (!active) return
        if (state == State.PRESSED) on.up(el)
        size?.end(); act?.end(true)
        rest()
    }

    companion object {
        const val SLIP = 45.0; const val TO_SCROLL = 28.0; const val TWICE = 450L; const val SETTLE = 150L
        private val REST = setOf(State.IDLE, State.HOVER)
        private val HOLD = setOf(State.PRESSED, State.HELD, State.SCROLL, State.SEEK, State.DRAG, State.DRAW, State.PAGE)
        val EDGES: Map<State, Set<State>> = mapOf(
            State.IDLE to HOLD + State.HOVER + State.RESIZE, State.HOVER to HOLD + State.IDLE + State.RESIZE,
            State.PRESSED to REST + State.SCROLL + State.RESIZE, State.HELD to REST + State.DRAG + State.RESIZE, State.SCROLL to REST + State.DRAG + State.RESIZE,
            State.SEEK to REST + State.RESIZE, State.DRAG to REST + State.RESIZE, State.DRAW to REST + State.RESIZE, State.PAGE to REST + State.RESIZE, State.RESIZE to REST)
    }
}
