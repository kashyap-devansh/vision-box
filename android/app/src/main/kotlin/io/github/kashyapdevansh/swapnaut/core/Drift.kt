package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/* The phone's motion sensor creeps: it says you're turning, slowly and evenly, when you aren't, and everything in the room
   circles around you. (Up and down can't creep: there gravity helps.) Lying on a table every turn is creep: that's learned,
   and taken away from then on. Not from a hand or a head: those never tremble less than 0.026, and their slow real turns
   look just the same (tried on the phone: 11 degrees wrong in half a minute).
   Times in ns. */
class Drift {
    /** Radians a second that aren't real. */
    var rate = 0.0; private set
    /** Taken away so far (radians). */
    var taken = 0.0; private set
    /** How much the turning changes while you rest (rad/s): the lower, the stiller. */
    var tremble = 1.0; private set
    val resting get() = restFor > SETTLE

    private val last = Quat.identity(); private val back = Quat.identity(); private val step = Quat.identity()
    private var time = Long.MIN_VALUE; private var restFor = 0.0
    private val mean = DoubleArray(3); private val square = DoubleArray(3); private var level = 0.0; private var levelFor = 0.0; private var before = 0.0; private var doubt = UNSURE; private var sure = UNSURE; private var gyros = 0L
    private var gyroTime = 0L

    fun gyro(t: Long, x: Double, y: Double, z: Double) {
        val dt = (t - gyroTime) / 1e9; gyroTime = t
        if (dt <= 0 || dt > 0.25) { restFor = 0.0; gyros = 0; return }
        val k = max(1 - exp(-dt / MEAN), 1.0 / ++gyros); var s = 0.0; var m = 0.0
        for (i in 0..2) { val v = if (i == 0) x else if (i == 1) y else z; val d = v - mean[i]; mean[i] += d * k; square[i] += (d * d - square[i]) * k; s += square[i]; m += mean[i] * mean[i] }
        tremble = sqrt(s)
        restFor = if (tremble < TREMBLE && sqrt(m) < SLOW) restFor + dt else 0.0
    }

    /** Somebody knows better: so much further to the left. */
    fun nudge(a: Double) { taken -= a }

    /** q: how the phone is turned (y is up), as the sensor says; becomes how it's really turned. */
    fun correct(t: Long, q: DoubleArray) {
        val dt = (t - time) / 1e9
        if (time != Long.MIN_VALUE && dt > 0 && dt < 0.25) {
            // the turn since the last reading, around the upright
            back[0] = -last[0]; back[1] = -last[1]; back[2] = -last[2]; back[3] = last[3]; Quat.mul(q, back, step)
            val w = 2 * step[1] * (if (step[3] < 0) -1 else 1) / dt
            // The average since the rest began (its very beginning is still the end of a real turn). In a short rest a small real
            // turn looks the same as creep: how much it's believed depends on how long it lasted, and on how sure we were before
            doubt = min(doubt + dt * GROWS, UNSURE)
            if (restFor < SETTLE) { level = 0.0; levelFor = 0.0; before = rate; sure = doubt }
            else {
                levelFor += dt; level += (w - level) * max(dt / levelFor, dt / LONG)
                val off = SWAY / min(levelFor, LONG); val gap = level - before
                // (further than a phone lying still can have turned: that's creep, whatever we thought before)
                val s = if (abs(gap) > 3 * off) max(sure, gap * gap) else sure; val k = s / (s + off * off)
                rate = (before + gap * k).coerceIn(-MOST, MOST); doubt = s * (1 - k)
            }
            taken += rate * dt
        }
        time = t; q.copyInto(last)
        if (abs(taken) > 0) { Quat.axis(0.0, 1.0, 0.0, -taken, step); Quat.mul(step, q, q); Quat.normalize(q) }
    }

    private companion object {
        const val MEAN = 0.7; const val SETTLE = 0.7; const val LONG = 5.0; const val MOST = 0.06
        const val TREMBLE = 0.015; const val SLOW = 0.06
        const val SWAY = 0.0015                      // a phone lying still may really have been turned this far
        const val UNSURE = 0.0026 * 0.0026           // creep is usually below 0.15 degrees a second...
        const val GROWS = UNSURE / 60                // ...and after a minute it may be another
    }
}
