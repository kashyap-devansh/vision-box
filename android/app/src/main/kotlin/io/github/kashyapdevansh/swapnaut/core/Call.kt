package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max

/* Somebody calls while the box is on: the caller before your eyes, to answer or decline; while you talk something small at the
   window you use, with the time and a button to end it. It lies over everything, but only its buttons take a pinch: the
   windows go on working. Three looks for each, chosen in the settings (drawings of 30 December 2026: a large name, a portrait,
   a card). Sizes in a window's pixels, from the middle, y down. */
class Call(halfW: Double, private val chosen: () -> Settings = { Settings() }) {
    enum class State { NONE, RINGING, TALKING }
    enum class Button { ANSWER, DECLINE, END, MUTE }
    class Card(val button: Button, val x: Double, val y: Double, val halfW: Double, val halfH: Double) {
        fun away(px: Double, py: Double) = max(abs(px - x) - halfW, abs(py - y) - halfH)
    }
    val sheet = WebWindow(halfW, 2.0, 0).apply { shown.set(0.0); shown.to = 0.0 }
    var state = State.NONE; private set
    /** What is drawn: it stays while the card fades. look: which of the three. */
    var shape = State.RINGING; private set
    var look = 0; private set
    /** Who it is, as far as it's known. */
    var name: String? = null; private set
    var number: String? = null; private set
    /** As the phone has it: no voice of yours goes out. (No button for the loudspeaker: the phone lets only its own phone app switch it) */
    var muted = false
    /** You called: the phone tells no app but its own when somebody answers, so no time is shown. */
    var made = false
    val open get() = state != State.NONE
    val cards get() = (if (shape == State.RINGING) RINGING else TALKING)[look]
    /** Half the size of what's drawn. */
    val inkW get() = (if (shape == State.RINGING) RING_W else TALK_W)[look]
    val inkH get() = (if (shape == State.RINGING) RING_H else TALK_H)[look]
    var hot: Card? = null
    /** So much of the room and the windows steps back while it rings. */
    val hush = Spring(0.0, 0.35)
    private var time = 0L; private var since = 0L; private var pressed = Long.MIN_VALUE / 2; private var wait = AGAIN; private var fresh = false; private var yawAt = 0.0
    /** So long you have been talking (seconds). */
    val seconds get() = ((time - since) / 1000).toInt().coerceAtLeast(0)

    /** What the phone says. True: it has just begun to ring. */
    fun set(s: State, who: String?, num: String? = null): Boolean {
        // (the name may come a moment later, or only with the ringing)
        if (s != state && (s == State.RINGING || state == State.NONE)) { name = who; number = num } else { if (who != null) name = who; if (num != null) number = num }
        if (s == state) return false
        state = s; hot = null; pressed = Long.MIN_VALUE / 2; since = time; hush.to = if (s == State.RINGING) 1.0 else 0.0
        if (s == State.NONE) { sheet.shown.to = 0.0; return false }
        if (s == State.RINGING) muted = false
        shape = s; look = chosen()[if (s == State.RINGING) Choice.RING else Choice.TALK]; fresh = true; sheet.shown.to = 1.0
        return s == State.RINGING
    }

    /** Which button is there. Not in its first moment: a pinch already on its way was meant for something else. Nor twice. */
    fun find(x: Double, y: Double): Card? {
        if (!open || time - since < CALM || time - pressed < wait) return null
        var best: Card? = null; var far = 18.0
        for (c in cards) { val d = c.away(x, y); if (d < far) { far = d; best = c } }
        return best
    }
    fun press(b: Button) { pressed = time; wait = if (b == Button.MUTE) SOON else AGAIN }

    /** Every frame. over: the window you use, if it can be seen. */
    fun frame(now: Long, dt: Long, yaw: Double, pitch: Double, over: WebWindow?) {
        if (time == 0L) since = now
        time = now
        if (open) {
            if (state == State.RINGING) { if (fresh) put(yaw, pitch) else if (off(yaw, sheet.goalYaw) > 0.4 || abs(pitch - sheet.goalPitch) > 0.35) sheet.glide(yaw, pitch) }
            else {
                val near = over != null && off(yaw, over.goalYaw) < 0.7; val side = look == 1
                if (!near && (fresh || off(yaw, yawAt) > 0.4)) { yawAt = yaw; alone = pitch }
                // (at the left: at the right a window has its + and -)
                val y = if (near) over.goalYaw + (if (side) (WebWindow.W / 2 + 60) * over.pixel + inkW * sheet.pixel else 0.0) else yawAt + if (side) 0.4 else 0.0
                val p = if (near) over.goalPitch + (if (side) 0.0 else (WebWindow.H / 2 + 24) * over.pixel + HALF_H * sheet.pixel + 0.015) else alone + if (side) 0.0 else 0.2
                if (near) { yawAt = over.goalYaw; alone = over.goalPitch }
                val q = p.coerceIn(-WebWindow.STEEP, WebWindow.STEEP)
                if (fresh) put(y, q) else if (off(y, sheet.goalYaw) > 0.002 || abs(q - sheet.goalPitch) > 0.002) sheet.glide(y, q)
            }
            fresh = false
        }
        hush.step(dt); sheet.step(dt)
    }
    private var alone = 0.0
    private fun put(yaw: Double, pitch: Double) = if (sheet.shown.x > 0.05) sheet.glide(yaw, pitch) else sheet.put(yaw, pitch)
    private fun off(a: Double, b: Double): Double { val d = (a - b) % (2 * PI); return abs(if (d > PI) d - 2 * PI else if (d < -PI) d + 2 * PI else d) }

    companion object {
        /** Half as high as what stands above a window. */
        const val HALF_H = 70.0
        const val CALM = 600L; const val AGAIN = 1500L; const val SOON = 400L
        private fun two(x: Double, y: Double, w: Double, h: Double, middle: Double = 0.0) = listOf(Card(Button.DECLINE, middle - x, y, w, h), Card(Button.ANSWER, middle + x, y, w, h))
        private val RINGING = listOf(two(268.0, 380.0, 156.0, 78.0), two(548.0, -105.0, 142.0, 90.0), two(173.0, 186.0, 160.0, 72.0, 267.0))
        private val TALKING = listOf(
            listOf(Card(Button.MUTE, 527.0, 0.0, 83.0, 67.0), Card(Button.END, 765.0, 0.0, 135.0, 67.0)),
            listOf(Card(Button.MUTE, 0.0, 170.0, 157.0, 59.0), Card(Button.END, 0.0, 306.0, 157.0, 59.0)),
            listOf(Card(Button.MUTE, 236.0, 0.0, 51.0, 51.0), Card(Button.END, 413.0, 0.0, 99.0, 51.0)))
        private val RING_W = doubleArrayOf(720.0, 720.0, 680.0); private val RING_H = doubleArrayOf(540.0, 580.0, 335.0)
        private val TALK_W = doubleArrayOf(920.0, 180.0, 550.0); private val TALK_H = doubleArrayOf(90.0, 390.0, 90.0)
    }
}
