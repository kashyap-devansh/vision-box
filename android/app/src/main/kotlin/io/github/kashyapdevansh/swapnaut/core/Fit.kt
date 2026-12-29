package io.github.kashyapdevansh.swapnaut.core

/* Fitting the picture to a VR box, seen through the box itself. Everywhere the same: pinch and move your hand sideways until it
   looks right, let go; an open palm (or the box's own button) goes on, a fist goes back. First the lenses themselves are turned
   until the picture is sharp: moving them later changes everything after it. Spacing and height: each eye sees only its half of a line, so
   the eyes can't pull the halves together; when they meet, the lenses are where we think. */
class Fit(start: Lens, private val done: (Lens) -> Unit) {
    enum class Step { SHARP, SPACING, HEIGHT, STRAIGHT, READY }
    var step = Step.SHARP; private set
    var lens = start; private set
    val hand = HandPointer()
    val held get() = hand.pinching
    private var from: Lens? = null; private var x0 = 0.0

    fun next() { from = null; if (step == Step.READY) done(lens) else step = Step.entries[step.ordinal + 1] }
    fun back() { from = null; step = Step.entries[maxOf(step.ordinal - 1, 0)] }

    /** moved: how far to the right since the pinch, in points (400 to the radian). */
    fun slide(start: Lens, moved: Double) {
        lens = when (step) {
            Step.SPACING -> start.with(apart = (start.apart + moved * SPACE).coerceIn(0.054, 0.074))
            Step.HEIGHT -> start.with(tilt = (start.tilt + moved * SPACE / 2).coerceIn(-0.005, 0.005))
            Step.STRAIGHT -> start.with(bend = (start.bend + moved * BEND).coerceIn(0.0, 2.0))
            Step.SHARP, Step.READY -> start
        }
    }

    /** As Desk.frame. */
    fun frame(now: Long, look: HandLook?, lookFrom: DoubleArray, picture: Long): Boolean {
        val before = lens; val was = step
        var e = if (look != null) hand.look(look, lookFrom, now) else null
        e = hand.frame(now, picture, from != null, e)
        if (hand.palmHeld) { hand.palmTaken(); if (from == null) next() }
        if (hand.fistHeld) { hand.fistTaken(); if (from == null) back() }
        when (e) {
            HandPointer.Event.DOWN -> { from = lens; x0 = hand.pointer.x }
            HandPointer.Event.UP, HandPointer.Event.CANCEL -> from = null
            null -> from?.let { slide(it, hand.pointer.x - x0) }
        }
        return lens !== before || step != was
    }

    companion object { const val SPACE = 0.00004; const val BEND = 0.005 }      // 20 cm of your hand: 7 mm; the whole way from no bending to the usual
}
