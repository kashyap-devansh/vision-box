package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/* When to draw. The screen calls us 60, 90, 120 or 144 times a second; we draw at every call, or at every second one where that
   is still 60 or more: cooler, and always evenly (one and two calls in turn would look worse than either). Times in ns. */
class Beat {
    /** How long the screen shows a picture at the moment. */
    var period = USUAL; private set
    /** From one of our pictures to the next. */
    val step get() = period * each
    /** At every call (1), or every second one (2). */
    val each get() = max(1, ((USUAL + period / 10) / period).toInt())
    private val gaps = LongArray(LOOKS) { USUAL }; private var n = 0
    private var called = 0L; private var drawn = 0L
    /** So many pictures were missed before this one: calls that never came, or came while we were still drawing. */
    var missed = 0; private set

    /** A call. True: draw now. */
    fun call(t: Long): Boolean {
        val gap = t - called
        if (called != 0L && gap in SHORTEST..LONGEST) {
            // (the shortest of the last ones: the longer ones have a missed call in them)
            gaps[n++ % LOOKS] = gap; period = gaps.min()
        }
        called = t
        if (drawn != 0L && t - drawn < step - period / 2) return false
        // (after a pause nothing was missed: nobody was drawing)
        missed = if (drawn == 0L || t - drawn > PAUSE) 0 else max(0, ((t - drawn).toDouble() / step).roundToInt() - 1)
        drawn = t; return true
    }
    /** Drawing begins anew. */
    fun anew() { called = 0; drawn = 0; missed = 0 }

    companion object {
        const val USUAL = 16_666_667L
        private const val LOOKS = 12; private const val SHORTEST = 5_000_000L; private const val LONGEST = 40_000_000L; private const val PAUSE = 1_000_000_000L
    }
}

/* How evenly the pictures came: an average hides the one that was late. Nothing is made while it counts. Times in ns. */
class Pace(private val size: Int = 1024) {
    private val all = LongArray(size); private val sorted = LongArray(size)
    var n = 0; private set
    /** Pictures that should have been there and weren't. */
    var missed = 0; private set
    fun add(gap: Long, missed: Int = 0) { this.missed += missed; if (n < size) all[n++] = gap }
    fun clear() { n = 0; missed = 0 }
    /** Of all of them in order, the one at that place (0 to 1). */
    fun at(k: Double): Long { if (n == 0) return 0; all.copyInto(sorted, 0, 0, n); sorted.sort(0, n); return sorted[min(n - 1, max(0, ceil(k * n).toInt() - 1))] }
}
