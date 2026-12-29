package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/* Which way the phone points: now, a moment ago (for a camera picture taken then), and a moment ahead (for the frame being
   drawn, which is seen a little later). Times in ns, all by one clock. The sensor thread writes, the drawing thread reads.
   The numbers come from the website's js/head.js. */
class HeadTrack {
    private val times = LongArray(SIZE)
    private val turns = Array(SIZE) { Quat.identity() }
    private var n = 0L                     // readings so far; the newest is at (n - 1) % SIZE
    private var wx = 0.0; private var wy = 0.0; private var wz = 0.0; private var wt = Long.MIN_VALUE / 2
    private val d = Quat.identity()

    val readings: Long @Synchronized get() = n

    /** A new direction. A tremble under STILL is held back, so a still head gives a still picture; a real turn follows
     *  without a step, never more than STILL behind. */
    @Synchronized fun add(t: Long, q: DoubleArray) {
        if (n > 0 && t <= times[i(n - 1)]) return
        val to = turns[i(n)]
        if (n == 0L) q.copyInto(to) else {
            val old = turns[i(n - 1)]; val a = Quat.angle(old, q)
            if (a <= STILL) old.copyInto(to) else Quat.slerp(old, q, (a - STILL) / a, to)
        }
        times[i(n)] = t
        n++
    }

    /** How fast it turns, around its own axes (rad/s). */
    @Synchronized fun gyro(t: Long, x: Double, y: Double, z: Double) { wt = t; wx = x; wy = y; wz = z }

    /** Where it pointed at time t, between the two readings around it. False: no readings yet. */
    @Synchronized fun at(t: Long, out: DoubleArray): Boolean {
        if (n == 0L) return false
        var k = n - 1
        val first = max(0L, n - SIZE)
        while (k > first && times[i(k)] > t) k--
        val a = i(k)
        if (k == n - 1 || times[a] >= t) { turns[a].copyInto(out); return true }
        val b = i(k + 1)
        Quat.slerp(turns[a], turns[b], (t - times[a]).toDouble() / (times[b] - times[a]), out)
        return true
    }

    /** Where it will point when the frame is seen: the newest reading, moved on by how fast it turns. At most AHEAD (a
     *  longer guess overshoots when you stop), and fading in with speed, so a still picture isn't shaken by noise. */
    @Synchronized fun predict(seen: Long, out: DoubleArray): Boolean {
        if (n == 0L) return false
        val a = i(n - 1); val age = seen - times[a]
        turns[a].copyInto(out)
        if (age <= 0 || age > QUIET || times[a] - wt > GYRO_OLD) return true
        val rate = sqrt(wx * wx + wy * wy + wz * wz)
        val k = min(1.0, max(0.0, (rate - START) / (FULL - START)))
        if (k > 0) { Quat.axis(wx, wy, wz, rate * k * min(age, AHEAD) / 1e9, d); Quat.mul(out, d, out); Quat.normalize(out) }
        return true
    }

    private fun i(k: Long) = (k % SIZE).toInt()

    companion object {
        const val SIZE = 256                      // over half a second, even at 400 readings a second
        const val STILL = 0.1 * Math.PI / 180
        const val START = 0.05; const val FULL = 0.2   // rad/s
        const val AHEAD = 30_000_000L
        const val QUIET = 250_000_000L            // a sensor silent for this long: no guessing
        const val GYRO_OLD = 50_000_000L
    }
}
