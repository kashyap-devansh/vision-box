package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** From a hand in front of the camera to a touch on the website. */
class DeskTest {
    private class Room {
        val log = ArrayList<String>(); var lastU = 0.0; var lastV = 0.0; var buzzes = 0
        val desk = Desk(WebWindow(0.65, 1.4), object : Desk.Out {
            override fun page(a: PageTouch.Action, u: Double, v: Double, t: Long) { if (a != PageTouch.Action.MOVE || log.lastOrNull() != "MOVE") log.add(a.name); lastU = u; lastV = v }
            override fun back() { log.add("back") }
            override fun reload() { log.add("reload") }
            override fun buzz() { buzzes++ }
            override fun turned(e: HandPointer.Event, late: Long) = Unit
        })
        val head = Quat.identity(); val eye = DoubleArray(3); var t = 1000L
        /** n looks of 33 ms, two frames each. x, y: the wrist's place in metres, 45 cm away. */
        fun go(n: Int, pose: String?, x: Double = 0.0, y: Double = 0.0) = repeat(n) {
            desk.frame(t, head, eye, if (pose == null) HandLook((t - 50) * 1_000_000, null, null, 90) else Fake.look(t - 50, pose, x, y), head, t - 40); t += 16
            desk.frame(t, head, eye, null, head, t - 40); t += 17
        }
        fun frame() { desk.frame(t, head, eye, null, head, t); t += 16 }
        init { repeat(100) { frame() } }       // the window has found its place
    }
    // The fingertip of the made-up hand: this puts it on the page's middle, or on a part of the bar
    private val onPage = 0.03 to 0.09
    private val onBar = 0.055 to 0.198

    @Test fun aPinchIsATapOnThePage() {
        val r = Room(); r.go(12, "point", onPage.first, onPage.second); assertEquals(WebWindow.Part.PAGE, r.desk.over)
        val u = r.desk.window.u; val v = r.desk.window.v
        r.go(8, "pinch", onPage.first, onPage.second); r.go(8, "point", onPage.first, onPage.second)
        assertEquals(listOf("DOWN", "UP"), r.log); assertTrue("${r.lastU} for $u, ${r.lastV} for $v", abs(r.lastU - u) < 3 && abs(r.lastV - v) < 3)
    }

    @Test fun pinchAndMoveScrolls() {
        val r = Room(); r.go(12, "point", onPage.first, onPage.second); r.go(8, "pinch", onPage.first, onPage.second); val v = r.lastV
        for (i in 1..12) r.go(1, "pinch", onPage.first, onPage.second - i * 0.005)
        r.go(8, "point", onPage.first, onPage.second - 0.06)
        assertEquals(listOf("DOWN", "MOVE", "UP"), r.log); assertTrue("moved ${v - r.lastV}", v - r.lastV > 60)
    }

    /** A short scroll, the way people do it: moving while the fingers still close, and soon let go of. It never opens a video. */
    @Test fun aShortScrollIsNoTap() {
        for (looks in 3..8) for (mm in listOf(5, 8, 12)) {
            if (looks * mm < 20) continue       // as little as a tap
            val r = Room(); r.go(12, "point", onPage.first, onPage.second); r.go(2, "pinch", onPage.first, onPage.second)
            for (i in 1..looks) r.go(1, "pinch", onPage.first, onPage.second - i * mm / 1000.0)
            r.go(12, "point", onPage.first, onPage.second - looks * mm / 1000.0)
            assertTrue("$looks looks, $mm mm: ${r.log}", r.log == listOf("DOWN", "MOVE", "UP") || r.log == listOf("DOWN", "CANCEL"))
            if (looks * mm >= 24) assertEquals("it scrolls: $looks looks, $mm mm", "MOVE", r.log[1])
        }
    }

    @Test fun aHandThatTremblesStillTaps() {
        val r = Room(); r.go(12, "point", onPage.first, onPage.second)
        repeat(8) { i -> r.go(1, "pinch", onPage.first + (if (i % 2 == 0) 0.002 else -0.002), onPage.second + i * 0.0004) }
        r.go(8, "point", onPage.first, onPage.second + 0.004); assertEquals(listOf("DOWN", "UP"), r.log)
    }

    @Test fun aHandThatVanishesCancels() {
        val r = Room(); r.go(12, "point", onPage.first, onPage.second); r.go(8, "pinch", onPage.first, onPage.second); r.go(40, null)
        assertEquals(listOf("DOWN", "CANCEL"), r.log); assertFalse(r.desk.cursor)
    }

    @Test fun theBarMovesTheWindow() {
        val r = Room(); r.go(12, "point", onBar.first, onBar.second); assertEquals(WebWindow.Part.BAR, r.desk.over); val yaw = r.desk.window.yaw
        r.go(10, "pinch", onBar.first, onBar.second)
        for (i in 1..15) r.go(1, "pinch", onBar.first + i * 0.008, onBar.second)
        r.go(8, "pinch", onBar.first + 0.12, onBar.second); r.go(6, "point", onBar.first + 0.12, onBar.second)
        assertTrue("${yaw - r.desk.window.yaw}", yaw - r.desk.window.yaw in 0.2..0.3); assertTrue(r.log.isEmpty())
        val at = r.desk.window.yaw; r.go(10, "point"); assertEquals("let go", at, r.desk.window.yaw, 1e-9)
    }

    @Test fun aFingerOnTheScreen() {
        val r = Room()
        r.desk.finger(HandPointer.Event.DOWN, 0.0, 0.05); r.desk.finger(HandPointer.Event.UP, 0.0, 0.05); repeat(4) { r.frame() }
        assertEquals("a quick tap", listOf("DOWN", "UP"), r.log); assertEquals(WebWindow.W / 2.0, r.lastU, 1.0); r.log.clear()
        r.desk.finger(HandPointer.Event.DOWN, -0.1485, 0.2635); r.frame(); assertEquals(WebWindow.Part.BACK, r.desk.pressed)
        r.desk.finger(HandPointer.Event.UP, -0.1485, 0.2635); r.frame(); assertEquals(listOf("back"), r.log); assertEquals(WebWindow.Part.NONE, r.desk.pressed)
        Quat.axis(0.0, 1.0, 0.0, 1.0, r.head); r.desk.finger(HandPointer.Event.DOWN, 0.0, 0.0); r.frame(); r.desk.finger(HandPointer.Event.UP, 0.0, 0.0); r.frame(); r.frame()
        val soon = r.desk.window.yaw; repeat(120) { r.frame() }
        assertTrue("it glides: $soon", soon > 0 && soon < 0.5); assertEquals("beside it: back in front", 1.0, r.desk.window.yaw, 1e-3)
    }

    /** Scrolls like a real hand: seen every 40 ms, a frame every 16, 0.75 pixels a ms; then the fingers open (and pull back), or
     *  the hand stops first. Gives what the page gets. */
    private fun scroll(stop: Boolean): List<Triple<PageTouch.Action, Double, Long>> {
        val sent = ArrayList<Triple<PageTouch.Action, Double, Long>>(); val t = PageTouch({ a, _, v, at -> sent.add(Triple(a, v, at)) }, 600.0, 900.0, 1000)
        var now = 1000L; var hand = 900.0
        repeat(38) { now += 16; hand = 900 - 0.75 * ((now - 1000) / 40 * 40); t.move(600.0, hand, now) }
        if (stop) repeat(40) { now += 16; t.move(600.0, hand, now) }
        repeat(6) { now += 16; hand += 14; t.move(600.0, hand, now, opening = true) }
        if (!t.end(false, now)) do now += 16 while (!t.leave(now))
        return sent
    }

    @Test fun scrollingIsEvenAndGlidesOn() {
        val sent = scroll(stop = false); assertEquals(PageTouch.Action.UP, sent.last().first)
        assertTrue("times only go forward", sent.zipWithNext().all { (a, b) -> b.third >= a.third })
        val moves = sent.filter { it.first == PageTouch.Action.MOVE }; val steps = moves.zipWithNext { a, b -> (a.second - b.second) / (b.third - a.third) }.drop(18)
        assertTrue("even, never back or standing still: $steps", steps.all { it in 0.75 * PageTouch.GAIN * 0.7..0.75 * PageTouch.GAIN * 1.3 })
        val end = moves.takeLast(4); assertEquals("let go of at its speed", 0.75 * PageTouch.GAIN, (end.first().second - end.last().second) / (end.last().third - end.first().third), 0.25)
    }

    @Test fun aScrollThatStoppedStaysThere() {
        val sent = scroll(stop = true); val at = sent.last { it.third <= 1000 + 78 * 16 }.second      // as the fingers begin to open
        assertTrue("moved on by ${at - sent.last().second}", abs(at - sent.last().second) < 4); assertEquals(PageTouch.Action.UP, sent.last().first)
    }

    @Test fun plusAndMinus() {
        val r = Room(); val before = r.desk.window.scale
        // The round buttons at the side, for a finger on the screen
        fun press(up: Boolean) { val w = r.desk.window; val a = WebWindow.SIDE_X * w.scale / w.far; val y = (if (up) 50 else -50) * w.scale; val p = w.pitch
            val z = -kotlin.math.cos(a) * w.far; val yy = y * kotlin.math.cos(p) - z * kotlin.math.sin(p); val zz = y * kotlin.math.sin(p) + z * kotlin.math.cos(p); val x = kotlin.math.sin(a) * w.far
            r.desk.finger(HandPointer.Event.DOWN, x / -zz, yy / zz); r.frame(); r.desk.finger(HandPointer.Event.UP, x / -zz, yy / zz); repeat(90) { r.frame() } }
        press(true); assertEquals(before * WebWindow.STEP, r.desk.window.scale, before * 1e-3)
        press(false); assertEquals(before, r.desk.window.scale, before * 1e-3)
        repeat(20) { press(true) }; assertEquals(before * WebWindow.BIGGEST, r.desk.window.scale, before * 1e-3); assertTrue(r.log.isEmpty())
    }

    @Test fun aClearPinchCountsAtOnce() {
        val r = Room(); r.go(12, "point", onPage.first, onPage.second); val from = r.t; var at = 0L
        for (i in 1..4) { r.go(1, "pinch", onPage.first, onPage.second); if (r.log.isNotEmpty() && at == 0L) at = r.t - from }
        assertTrue("after $at ms", at in 1..70)
    }

    @Test fun aSpringArrives() {
        val s = Spring(0.0, 0.3, 0.8); s.to = 1.0; var most = 0.0; repeat(90) { most = maxOf(most, s.step(16)) }
        assertEquals(1.0, s.x, 1e-3); assertTrue("a little too far: $most", most in 1.001..1.05)
    }
}
