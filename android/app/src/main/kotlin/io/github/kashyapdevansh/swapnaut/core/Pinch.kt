package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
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
    // The last half second of looks: a pinch is a movement, not a place
    private val recent = DoubleArray(18); private var recents = 0; private var calm = 0
    /** Seen as a pinch though the tips were measured apart. */
    private var loose = false
    // The four looks before this one, tips in metres and in the picture: a quick pinch is only a dip in both
    private val gaps4 = DoubleArray(4); private val flats4 = DoubleArray(4); private var at4 = 0
    private var lowFlat = 1.0; private var before = 1.0; private var one = 0; private var wide3 = 0; private var held = 0
    /** Between the tips in the picture, against the palm's length: without the depth, which the model only guesses. */
    var flat = 1.0; private set
    private var n = 0
    // The numbers below were found at 30 looks a second. With fewer (a hot phone) each look stands for two.
    // Not for letting go: there one wrong look would end what's held (on the recordings: twice as many pinches that weren't meant)
    private var lookAt = 0L
    private var upAt = Long.MIN_VALUE / 2

    fun lost(t: Long) { gaps4.fill(0.0); flats4.fill(0.0); recent.fill(0.0); calm = 0; loose = false; n = 0; gap = 1.0; peak = 1.0; fist = false; opening = false; if (on) { on = false; upAt = t } }

    /** p: 21 points in the picture (x, y), any unit; w: 21 points in metres (x, y, z); t: when the picture was taken, ms. */
    fun step(p: DoubleArray, w: DoubleArray, t: Long, allowed: Boolean = true): Turn? {
        val palm = hypot(p[0] - p[18], p[1] - p[19]).let { if (it == 0.0) 1.0 else it }
        val worth = if (t - lookAt in SLOW..300L) 2 else 1; lookAt = t
        val wasFlat = flat; flat = hypot(p[8] - p[16], p[9] - p[17]) / palm; val d = gap(w, 4, 8); val was = gap; val was2 = before; before = was; gap = d
        if (on) lately[looks++ % lately.size] = d else peak = maxOf(peak, d)
        var low = d; if (on) for (i in 0 until minOf(looks, lately.size)) low = minOf(low, lately[i])
        val open = d - low
        if (on) lowFlat = minOf(lowFlat, flat)
        val apart = on && !carrying && !sliding && flat > 0.5 && flat > lowFlat + 0.17 && open > 0.003 && d > 0.028
        // Two looks like this end it, or one that can't be meant otherwise (numbers: the best on 990 looks at a real hand)
        val parted0 = if (carrying) d > OFF else if (sliding) open > 0.012 && d > 0.022 else if (loose) open > 0.014 && d > 0.03 else apart || open > 0.008 && d > 0.021 && (flat > 0.3 || open > 0.014)
        val clear0 = if (carrying) d > OFF + 0.008 || was > OFF - 0.005 else if (sliding) open > 0.02 && d > 0.03 else if (loose) open > 0.024 else apart || open > 0.018 && d > 0.022
        // Seen from the side one finger hides the other, and the model guesses how far one is behind: in the picture nothing opened,
        // so that has to last
        // (carrying, one wrong look dropped the user's window: 18 mm, then 59, then 21, hardly open in the picture)
        val shut = if (carrying) 0.3 else 0.2; one = if (on && flat < shut && parted0) one + worth else 0
        val hidden = flat < shut && one < if (carrying) 3 else 4
        // Carrying: three looks in a row a little apart are an end too, not only fingers wide open. (One such look is a mistake)
        wide3 = if (on && carrying && open > 0.012 && d > 0.034 && flat > 0.39) wide3 + 1 else 0
        // Fingers that only rest near each other never meet in the picture: that wasn't a pinch
        held = if (on) held + worth else 0; val never = held >= 6 && !carrying && lowFlat > 0.32
        val let = wide3 >= 3 || never
        val parted = parted0 && !hidden || let; val clear = clear0 && !hidden || let
        opening = on && if (carrying) d > PART || d > 0.032 && open > 0.012 && flat > 0.38 else parted || if (sliding) open > 0.01 && d > 0.02 else open > 0.007 && d > 0.015
        fist = fists && !on && t - upAt > 600 && d > 0.03 && TIPS.all { gap(w, it, 0) < gap(w, it - 3, 0) * 1.08 }
        // Closing fast and nearly there: they'll have met by the time this is seen
        val soon = was < SEEN && (d < reach + 0.002 && was - d > 0.008 || d < NEARLY && was2 - was > 0.003 && was - d > 0.014 && d - (was - d) < 0.02)
        // A quick one: together for a single look, and there the model, which smooths, still measures 30 to 38 mm. But it falls fast,
        // and in the picture too. (Not a hand on its way to a fist.)
        val dip = !on && d < reach + 0.011 && flat < VETO && d < was && flat < wasFlat && flats4.max() > 0.5 && flat < flats4.max() * 0.68 && d < gaps4.max() * 0.9 &&
            !TIPS.all { gap(w, it, 0) < gap(w, it - 3, 0) * 1.15 }
        gaps4[at4 % 4] = d; flats4[at4++ % 4] = flat
        // The tips touch, but the model thinks one lies behind the other (the user's hand: 32 to 41 mm for a third of a second):
        // they came together just now, stay so, and in the picture there's hardly anything between them
        var wide = 0.0; for (r in recent) wide = maxOf(wide, r); recent[recents++ % recent.size] = d
        calm = if (!on && d < LOOSE && d < wide * 0.55 && flat < TIGHT && abs(was - d) < 0.006) calm + worth else 0
        val still = calm >= 2
        // Fingers that stayed near each other after a pinch aren't the next one: they must have been apart, or come closer again
        val ready = peak > reach + 0.006 || d < 0.018 && d < peak - 0.008
        val want = if (fist) false else if (on) !parted else allowed && (ready && (d < reach && flat < 0.33 || flat < 0.3 && d < reach + 0.006 || soon) || still || dip) && flat < VETO && t - upAt >= if (dip || d < 0.018 && peak > 0.03) AGAIN else LOCK
        if (want == on) { n = 0; return null }
        val sure = if (want) soon || still || dip || d < TOUCH && was < SEEN && was - d > 0.004 else clear
        n += if (want) worth else 1; if (n < 2 && !sure) return null
        loose = want && still && d >= reach; calm = 0; recent.fill(0.0); on = want; n = 0; opening = false; sliding = false; looks = 0
        if (want) { lately[looks++] = d; lowFlat = flat } else { upAt = t; peak = d }
        return if (want) Turn.DOWN else Turn.UP
    }

    companion object {
        const val ON = 0.028; const val VETO = 0.5; const val OFF = 0.05; const val PART = 0.038; const val TOUCH = 0.02; const val SEEN = 0.08; const val LOCK = 150L; const val AGAIN = 60L
        const val SLOW = 45L; const val NEARLY = 0.045; const val LOOSE = 0.042; const val TIGHT = 0.28
        private val TIPS = intArrayOf(8, 12, 16, 20)
        fun gap(w: DoubleArray, a: Int, b: Int): Double {
            val x = w[a * 3] - w[b * 3]; val y = w[a * 3 + 1] - w[b * 3 + 1]; val z = w[a * 3 + 2] - w[b * 3 + 2]
            return sqrt(x * x + y * y + z * z)
        }
    }
}
