package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Someone with a box we don't know looks through it, and moves things until they look right. */
class FitTest {
    private val w = 2800 / 452.0 * 0.0254; private val h = 1280 / 452.0 * 0.0254

    /** Where something drawn at (x, y) for a box like `ours` is seen through the box there really is. */
    private fun seen(ours: Lens, real: Lens, eye: Int, x: Double, y: Double): DoubleArray {
        val a = ViewSetup(true, w, h, ours, 0.57); val b = ViewSetup(true, w, h, real, 0.57); val t = DoubleArray(2); var u = 0.0; var v = 0.0
        repeat(60) { a.tangents(eye, u, v, t); u += (x - t[0]) * 0.4; v += (y - t[1]) * 0.4 }
        a.tangents(eye, u, v, t); assertEquals(x, t[0], 1e-6); assertEquals(y, t[1], 1e-6)
        b.tangents(eye, u, v, t); return t
    }

    /** Tries places until the fault is smallest, with a hand that trembles. */
    private fun Fit.adjust(r: Random, fault: (Lens) -> Double) {
        val s = lens; val best = (-500..500).minBy { slide(s, it.toDouble()); abs(fault(lens)) }; slide(s, best + r.nextDouble(-4.0, 4.0)); next()
    }

    @Test fun aPretendUserFindsTheirBox() {
        val r = Random(5)
        repeat(12) {
            val real = Lens().with(r.nextDouble(0.057, 0.071), r.nextDouble(-0.003, 0.003), r.nextDouble(0.3, 1.8)); var got: Lens? = null
            val f = Fit(Lens()) { got = it }; val off = 0.0315; assertEquals(Fit.Step.SHARP, f.step); f.slide(f.lens, 90.0); assertEquals("nothing to move yet", Lens().apart, f.lens.apart, 0.0); f.next()
            f.adjust(r) { seen(it, real, 0, off, 0.0)[0] - seen(it, real, 1, -off, 0.0)[0] - 2 * off }
            assertEquals(Fit.Step.HEIGHT, f.step); f.adjust(r) { seen(it, real, 0, off - 0.2, 0.0)[1] - seen(it, real, 1, -off + 0.2, 0.0)[1] }
            // straight: an upright line far out is as far out at its top as in its middle
            f.adjust(r) { l -> val a = seen(l, real, 0, 0.6, 0.0)[0]; val b = seen(l, real, 0, 0.6, 0.6)[0]; a - b }
            assertEquals(Fit.Step.READY, f.step); assertEquals(null, got); f.next()
            assertEquals("spacing", real.apart, got!!.apart, 0.0006); assertEquals("height", real.tilt, got.tilt, 0.0004); assertEquals("bent", real.bend, got.bend, 0.05)
        }
    }

    @Test fun byHand() {
        var got: Lens? = null; val f = Fit(Lens()) { got = it }; f.next(); var t = 1000L; val q = Quat.identity()
        fun go(n: Int, pose: String, x: (Int) -> Double = { 0.0 }) = repeat(n) { i -> f.frame(t, Fake.look(t - 50, pose, x(i)), q, t - 40); t += 16; f.frame(t, null, q, t - 40); t += 17 }
        go(25, "point"); go(10, "pinch"); assertTrue(f.held); go(20, "pinch") { it * 0.004 }; go(10, "pinch") { 0.076 }; go(25, "point") { 0.076 }
        assertTrue("wider: ${f.lens.apart}", f.lens.apart in 0.0645..0.067); assertEquals(Fit.Step.SPACING, f.step)
        val a = f.lens.apart; go(30, "open"); assertEquals(Fit.Step.HEIGHT, f.step); go(60, "open"); assertEquals("once", Fit.Step.HEIGHT, f.step); assertEquals(a, f.lens.apart, 1e-12)
        go(20, "point"); go(45, "fist"); assertEquals(Fit.Step.SPACING, f.step); go(20, "point")
        repeat(4) { go(20, "point"); go(30, "open") }; assertEquals(a, got!!.apart, 1e-12)
    }
}
