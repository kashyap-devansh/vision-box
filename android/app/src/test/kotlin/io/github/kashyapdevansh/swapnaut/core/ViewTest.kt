package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewTest {
    // the user's phone: 2800 x 1280 px, 452 px an inch
    private val w = 2800 / 452.0 * 0.0254; private val h = 1280 / 452.0 * 0.0254
    private val vr = ViewSetup(true, w, h, Lens(), 0.57)

    /** Between its corners the mesh is straight: how far is that from the formula, in pixels of the screen? */
    @Test fun meshFollowsTheLens() {
        var worst = 0.0; val t = DoubleArray(2); val t2 = DoubleArray(2)
        for (eye in 0..1) {
            val m = vr.mesh(eye); val n = m.cells
            for (k in 0 until n * n * 2) {
                val c = (0..2).map { m.indices[k * 3 + it].toInt() * 4 }
                val mid = (0..3).map { o -> c.sumOf { m.vertices[it + o].toDouble() } / 3 }
                vr.tangents(eye, mid[0], mid[1], t)
                if (hypot(t[0], t[1]) > ViewSetup.VR_TAN) continue
                vr.tangents(eye, mid[0] + 1 / 700.0, mid[1], t2)       // one pixel further
                worst = maxOf(worst, hypot(t[0] - mid[2], t[1] - mid[3]) / hypot(t2[0] - t[0], t2[1] - t[1]))
            }
        }
        assertTrue("$worst px", worst < 0.5)
    }

    @Test fun bothEyesLookStraightAheadThroughTheirLens() {
        val t = DoubleArray(2); val half = w / 2; val at = (half - 0.0315) / half * 2 - 1
        vr.tangents(0, at, 0.0, t); assertEquals(0.0, t[0], 1e-9); assertEquals(0.0, t[1], 1e-9)
        vr.tangents(1, -at, 0.0, t); assertEquals(0.0, t[0], 1e-9)
    }

    @Test fun inTheHandNothingIsBent() {
        val hand = ViewSetup(false, w, h, Lens(), 0.57); val t = DoubleArray(2)
        hand.tangents(0, 1.0, 1.0, t); assertEquals(0.57, t[0], 1e-9); assertEquals(0.57 * 1280 / 2800, t[1], 1e-9); assertEquals(1, hand.eyes)
    }

    /** The user's phone: a sensor of 4096 x 3072 lying on its side. */
    @Test fun cameraAngle() {
        val c = CameraAngle.of(3317.6, 3315.6, 2057.7, 1526.1, 4096.0, 3072.0, 90, 4 / 3.0)
        assertEquals(2057.7 / 3317.6, c.top, 1e-9); assertEquals(-(4096 - 2057.7) / 3317.6, c.bottom, 1e-9)
        assertEquals(1526.1 / 3315.6, c.right, 1e-9); assertEquals(-(3072 - 1526.1) / 3315.6, c.left, 1e-9)
        val wide = CameraAngle.of(3317.6, 3315.6, 2057.7, 1526.1, 4096.0, 3072.0, 90, 16 / 9.0)
        assertEquals(c.top, wide.top, 1e-9); assertEquals(2304 / 3315.6, wide.right - wide.left, 1e-9)
        for (o in listOf(0, 90, 180, 270)) { val a = CameraAngle.of(1000.0, 1000.0, 510.0, 380.0, 1000.0, 750.0, o, 4 / 3.0); assertTrue("$o", a.left < 0 && a.right > 0 && a.bottom < 0 && a.top > 0) }
    }

    /** A thing in the room lands in the picture where its direction says. */
    @Test fun projection() {
        val m = FloatArray(16); val q = Quat.identity(); val tmp = DoubleArray(3)
        Projection.flat(1.2, 0.8, q, 0.3, 0.2, -2.0, 0.5, 0.25, tmp, m)
        fun at(x: Float, y: Float): Pair<Double, Double> { val r = (0..3).map { m[it] * x + m[4 + it] * y + m[12 + it] }; return Pair(r[0] / r[3].toDouble(), r[1] / r[3].toDouble()) }
        val (x, y) = at(1f, 1f)
        assertTrue(abs(x - 0.8 / 2 / 1.2) < 1e-6 && abs(y - 0.45 / 2 / 0.8) < 1e-6)
    }
}
