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

    /** The user's box and camera: the room fills the height, and keeps its shape. */
    @Test fun theRoomFillsTheBox() {
        val v = ViewSetup(true, w, h, Lens.MONSTER, 0.57); val half = 0.4603; val up = DoubleArray(2); val mid = Lens.MONSTER.apart / w * 2 - 1
        v.tangents(1, mid, 1.0, up); assertEquals(0.0, up[0], 1e-9); val full = v.filling(half); assertTrue("$full", full in 1.6..2.0 && half * full >= up[1])
        assertTrue("the picture reaches the edge", v.tanY > up[1] && v.tanY < up[1] * 1.1); val x = v.tanX; val y = v.tanY; val px = v.pixelsPerTan(2800) * x
        v.zoom = full; assertEquals(x / y, v.tanX / v.tanY, 1e-9); assertEquals("as sharp as before", px, v.pixelsPerTan(2800) * v.tanX, 1e-6)
        assertEquals("small enough already", 1.0, v.filling(1.5), 0.0)
    }

    /** All is shown larger: a window made smaller by that looks as before, and is pointed at in the same place. */
    @Test fun windowsKeepTheirSize() {
        for (round in listOf(null, 0.9)) {
            val a = WebWindow(1.0, 2.0, bend = round, tilt = if (round == null) 0.0 else 0.15); val b = WebWindow(1.0, 2.0, bend = round, tilt = if (round == null) 0.0 else 0.15); a.put(0.2, 0.1); b.put(0.2, 0.1); b.less = 0.64
            assertEquals(a.scale * 0.64, b.scale, 1e-12); assertEquals(a.pixel * 0.64, b.pixel, 1e-12)
            val eye = DoubleArray(3); val d = doubleArrayOf(b.middle[0], b.middle[1], b.middle[2]); assertTrue(b.meet(eye, d)); assertEquals(WebWindow.W / 2.0, b.u, 1e-6); assertEquals(WebWindow.H / 2.0, b.v, 1e-6)
            b.less = 1.0; assertEquals(a.scale, b.scale, 1e-12)
        }
    }

    /** A laptop 50 cm before the camera is as wide as your eyes, 8.5 cm further back, would see it. */
    @Test fun theCameraSeesFromYourEyes() {
        val c = CameraAngle(-0.46, 0.46, -0.61, 0.62); val e = c.fromEyes(); val half = 0.16
        val inPicture = half / 0.5 / c.top                 // so far from the middle of the picture, as part of its half
        assertEquals(half / 0.585, inPicture * e.top, 1e-9); assertEquals(c.left / c.top, e.left / e.top, 1e-9)
    }
}
