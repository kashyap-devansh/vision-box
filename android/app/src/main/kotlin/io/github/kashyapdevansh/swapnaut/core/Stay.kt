package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.exp

/** A point held fast in the real room by who knows it (ARCore's anchor). Its numbers change whenever the room is understood better. */
interface Pin {
    /** Where it is by now, in the tracking's own numbers. False: not known at the moment. */
    fun at(out: DoubleArray): Boolean
    fun drop()
}

/* Holds one window to the real room. The tracking puts its whole world right now and then (most of all when you come back to a room it knows):
   numbers from before then mean another place, and every window would stand beside where it was. So each has a pin of its own where it stands,
   and goes where its pin goes: softly if you see it, at once if you don't. On the drawing thread. */
class Stay {
    /** So far it stands from where its numbers say (m). */
    val shift = DoubleArray(3)
    val pinned get() = pin != null
    private val want = DoubleArray(3); private val base = DoubleArray(3); private val from = DoubleArray(3); private val a = DoubleArray(3)
    /** Put there while it wasn't known where you are (or not quite): it stands where you see it, so what you're put right by goes for it too. */
    private var loose = false; private val fixed = DoubleArray(3)
    private val spot = DoubleArray(3); private val last = DoubleArray(3); private var pin: Pin? = null; private var by: Stroll? = null; private var era = 0

    /** s: who knows where you are. here: where it stands by its own numbers, without the shift. */
    fun frame(s: Stroll, here: DoubleArray, seen: Boolean, dt: Long) {
        val still = near(here, last, 1e-4); here.copyInto(last)
        if (pin != null && (by !== s || era != s.era || !near(here, spot, MOVED))) { letGo(); shift.copyInto(want) }
        val p = pin
        if (p == null) {
            if (by !== s) { by = s; s.fixed.copyInto(fixed) }
            if (!s.settled) loose = true
            if (loose) { for (i in 0..2) { val d = s.fixed[i] - fixed[i]; shift[i] += d; want[i] += d }; loose = !s.settled }
            s.fixed.copyInto(fixed)
            if (still && !loose) hold(s, here)
        }
        else if (s.sure && p.at(a)) { s.here(a); for (i in 0..2) want[i] = base[i] + a[i] - from[i] }
        val k = if (seen) 1 - exp(-dt / SOFT) else 1.0
        for (i in 0..2) { shift[i] += (want[i] - shift[i]) * k; if (abs(want[i] - shift[i]) < 1e-5) shift[i] = want[i] }
    }
    private fun hold(s: Stroll, here: DoubleArray) {
        for (i in 0..2) a[i] = here[i] + shift[i]; s.there(a)
        val p = s.pins?.invoke(a) ?: return; if (!p.at(a)) return p.drop()
        s.here(a); a.copyInto(from); shift.copyInto(base); shift.copyInto(want); here.copyInto(spot); pin = p; by = s; era = s.era
    }
    private fun letGo() { pin?.drop(); pin = null; by = null; loose = false }
    /** It comes along with you, or is gone. */
    fun free() { letGo(); shift.fill(0.0); want.fill(0.0) }
    private fun near(a: DoubleArray, b: DoubleArray, d: Double) = abs(a[0] - b[0]) < d && abs(a[1] - b[1]) < d && abs(a[2] - b[2]) < d

    private companion object { const val MOVED = .03; const val SOFT = 350.0 }
}
