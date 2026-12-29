package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs

/** What follows you: it stays where it is while you look around on it, and comes along once you turn away from it, until your
 *  head rests again. All as angles (radians, to the left and up). */
class Leash {
    var yaw = 0.0; private set
    var pitch = 0.0; private set
    var going = false; private set
    private var high = false; private var calm = 0

    fun put(yaw: Double, pitch: Double) { this.yaw = yaw; this.pitch = pitch; going = false }

    /** Every frame. y, p: where you look; the others: how far from its place you may look and it still stays. True: it moved. */
    fun step(y: Double, p: Double, left: Double, right: Double, up: Double, down: Double): Boolean {
        val dy = turn(y - yaw); val dp = p - pitch
        val over = dp > up || dp < -down
        if (!going) { if (dy < left && dy > -right && !over) return false; going = true; high = false; calm = 0 }
        // Up and down only when it has to: turning sideways nobody keeps the head quite level
        if (over) high = true
        if (abs(dy) < STILL && (!high || abs(dp) < STILL)) { if (++calm > 10) going = false } else calm = 0
        yaw = y; if (high) pitch = p
        return true
    }

    companion object {
        private const val STILL = 0.003      // in a frame: about 10 degrees a second
        /** The short way round. */
        fun turn(angle: Double) = HandPointer.around(angle * HandPointer.POINTS, 0.0) / HandPointer.POINTS
    }
}
