package io.github.kashyapdevansh.swapnaut.core

/* What a finger on the screen did since the last picture, each with its own place, in order: a quick tap begins and ends, and
   another one begins, all within one picture. One is taken per picture. */
class Touches(private val most: Int = 24) {
    class Touch(val event: HandPointer.Event?, val x: Double, val y: Double)
    private val waiting = ArrayDeque<Touch>()

    /** event: null, it only moved (of several moves in a row the last one counts). */
    fun add(event: HandPointer.Event?, x: Double, y: Double) {
        if (event == null && waiting.lastOrNull()?.let { it.event == null } == true) waiting.removeLast()
        // (far behind: what was held is let go of, and what follows needs a new beginning)
        if (waiting.size >= most) { waiting.clear(); waiting.add(Touch(HandPointer.Event.CANCEL, x, y)); return }
        waiting.add(Touch(event, x, y))
    }
    /** held: a finger is down. An end or a move without a beginning is nothing; a second beginning first calls off what's held. */
    fun next(held: Boolean): Touch? {
        while (true) { val t = waiting.firstOrNull() ?: return null
            if (held && t.event == HandPointer.Event.DOWN) return Touch(HandPointer.Event.CANCEL, t.x, t.y)
            waiting.removeFirst(); if (held || t.event == HandPointer.Event.DOWN) return t }
    }
}
