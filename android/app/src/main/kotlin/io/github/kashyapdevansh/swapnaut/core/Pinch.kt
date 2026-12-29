package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.hypot
import kotlin.math.sqrt

/* When is it a pinch? The same rules and numbers as the website's js/pinch.js (which tells why): thumb and index tips really
   together in centimetres, the picture has a veto, a change must hold for two results, and just after letting go it can't
   close again. New here: `allowed`, so a hand that isn't trusted can't start one; and a change that can't be meant otherwise (fingers seen
   closing and now touching, or well apart) counts at once instead of a camera picture later. */
class PinchGate(private val fists: Boolean = true) {
    enum class Turn { DOWN, UP }
    var on = false; private set
    var fist = false; private set
    /** Pinching, but the fingers are on their way apart. */
    var opening = false; private set
    /** Between the two tips, in metres. */
    var gap = 1.0; private set
    /** Something is being carried: let go only with the fingers well apart, as on the website. Otherwise a pinch is over as soon
     *  as they move apart, from the closest they were lately: many people open them only a little, and then stop. */
    var carrying = false
    /** A page is being scrolled: a looser grip will do, or it would end halfway. */
    var sliding = false
    /** So near the tips must come; the user may choose it. */
    var reach = ON
    private val lately = DoubleArray(8); private var looks = 0
    private var peak = 1.0      // the widest since the last pinch
    private var n = 0
    private var upAt = Long.MIN_VALUE / 2

    fun lost(t: Long) { n = 0; gap = 1.0; peak = 1.0; fist = false; opening = false; if (on) { on = false; upAt = t } }

    /** p: 21 points in the picture (x, y), any unit; w: 21 points in metres (x, y, z); t: when the picture was taken, ms. */
    fun step(p: DoubleArray, w: DoubleArray, t: Long, allowed: Boolean = true): Turn? {
        val palm = hypot(p[0] - p[18], p[1] - p[19]).let { if (it == 0.0) 1.0 else it }
        val flat = hypot(p[8] - p[16], p[9] - p[17]) / palm; val d = gap(w, 4, 8); val was = gap; gap = d
        if (on) lately[looks++ % lately.size] = d else peak = maxOf(peak, d)
        var low = d; if (on) for (i in 0 until minOf(looks, lately.size)) low = minOf(low, lately[i])
        val open = d - low
        // Two looks like this end it, or one that can't be meant otherwise (numbers: the best on 990 looks at a real hand)
        val parted = if (carrying) d > OFF else if (sliding) open > 0.012 && d > 0.022 else open > 0.008 && d > 0.021
        val clear = if (carrying) d > OFF + 0.008 || was > OFF - 0.005 else if (sliding) open > 0.02 && d > 0.03 else open > 0.018 && d > 0.022
        opening = on && if (carrying) d > PART else parted || if (sliding) open > 0.01 && d > 0.02 else open > 0.007 && d > 0.015
        fist = fists && !on && t - upAt > 600 && d > 0.03 && TIPS.all { gap(w, it, 0) < gap(w, it - 3, 0) * 1.08 }
        // Closing fast and nearly there: they'll have met by the time this is seen
        val soon = d < reach + 0.002 && was < SEEN && was - d > 0.008
        // Fingers that stayed near each other after a pinch aren't the next one: they must have been apart, or come closer again
        val ready = peak > reach + 0.006 || d < 0.018 && d < peak - 0.008
        val want = if (fist) false else if (on) !parted else allowed && ready && (d < reach || soon) && flat < VETO && t - upAt >= LOCK
        if (want == on) { n = 0; return null }
        val sure = if (want) soon || d < TOUCH && was < SEEN && was - d > 0.004 else clear
        if (++n < 2 && !sure) return null
        on = want; n = 0; opening = false; sliding = false; looks = 0
        if (want) lately[looks++] = d else { upAt = t; peak = d }
        return if (want) Turn.DOWN else Turn.UP
    }

    companion object {
        const val ON = 0.028; const val VETO = 0.5; const val OFF = 0.05; const val PART = 0.038; const val TOUCH = 0.02; const val SEEN = 0.08; const val LOCK = 150L
        private val TIPS = intArrayOf(8, 12, 16, 20)
        fun gap(w: DoubleArray, a: Int, b: Int): Double {
            val x = w[a * 3] - w[b * 3]; val y = w[a * 3 + 1] - w[b * 3 + 1]; val z = w[a * 3 + 2] - w[b * 3 + 2]
            return sqrt(x * x + y * y + z * z)
        }
    }
}
