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
        val desk = Desk(object : Desk.Out {
            override fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long) { if (a != PageTouch.Action.MOVE || log.lastOrNull() != "MOVE") log.add(a.name); lastU = u; lastV = v }
            override fun back(w: WebWindow) { log.add("back") }
            override fun reload(w: WebWindow) { log.add("reload") }
            override fun closed(w: WebWindow) { log.add("closed ${w.id}") }
            override fun open(app: App) { log.add("open ${app.id}") }
            override fun full() { log.add("full") }
            override fun buzz() { buzzes++ }
            override fun turned(e: HandPointer.Event, late: Long) = Unit
        }, 0.65, 1.4).also { it.open(1) }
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
        val u = r.desk.front!!.u; val v = r.desk.front!!.v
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
        val r = Room(); r.go(12, "point", onBar.first, onBar.second); assertEquals(WebWindow.Part.BAR, r.desk.over); val yaw = r.desk.front!!.yaw
        r.go(10, "pinch", onBar.first, onBar.second)
        for (i in 1..15) r.go(1, "pinch", onBar.first + i * 0.008, onBar.second)
        r.go(8, "pinch", onBar.first + 0.12, onBar.second); r.go(6, "point", onBar.first + 0.12, onBar.second)
        assertTrue("${yaw - r.desk.front!!.yaw}", yaw - r.desk.front!!.yaw in 0.2..0.3); assertTrue(r.log.isEmpty())
        val at = r.desk.front!!.yaw; r.go(10, "point"); assertEquals("let go", at, r.desk.front!!.yaw, 1e-9)
    }

    /** Two hands: the first holds the bar; the model names them in any order. */
    private fun Room.two(n: Int, first: String?, x: Double, second: String?, flip: Boolean = false) = repeat(n) { i ->
        val a = if (first == null) null else Fake.look(t - 50, first, onBar.first, onBar.second); val b = if (second == null) null else Fake.look(t - 50, second, x, onBar.second)
        val (p, q) = if (flip && i % 2 == 0) b to a else a to b; val one = p ?: q
        fun with(l: HandLook, o: HandLook?) = HandLook(l.taken, l.points, l.shape, l.rotation, l.cut, l.tall, o)
        desk.frame(t, head, eye, if (one == null) HandLook((t - 50) * 1_000_000, null, null, 90) else with(one, if (p != null) q else null), head, t - 40); t += 16
        desk.frame(t, head, eye, null, head, t - 40); t += 17
    }

    @Test fun twoHandsResize() {
        for (flip in listOf(false, true)) {
            val r = Room(); val w = r.desk.front!!; r.go(12, "point", onBar.first, onBar.second); assertTrue(!r.desk.wantsBoth); r.go(10, "pinch", onBar.first, onBar.second); assertTrue("holding: a second hand helps", r.desk.wantsBoth)
            val yaw = w.yaw; val x = onBar.first + 0.2
            r.two(8, "pinch", x, "point", flip); assertEquals("only one pinches", 1.0, w.size, 1e-3)
            r.two(8, "pinch", x, "pinch", flip); assertEquals(1.0, w.size, 0.02)
            for (i in 1..10) r.two(1, "pinch", x + i * 0.006, "pinch", flip); r.two(20, "pinch", x + 0.06, "pinch", flip)
            assertEquals("1.3 times as far apart", 1.3, w.size, 0.03); assertEquals("it stays where it is", yaw, w.goalYaw, 0.01)
            r.two(8, "pinch", x + 0.06, "point", flip); assertEquals("let go", 1.3, w.size, 0.03); assertTrue(!r.desk.wantsBoth)
            r.two(8, "point", x, "point", flip); r.go(10, "point"); assertEquals(1.3, w.size, 0.03); assertTrue(r.log.isEmpty())
        }
    }

    @Test fun aHandThatVanishesEndsTheResizing() {
        for (gone in 0..2) {
            val r = Room(); val w = r.desk.front!!; r.go(12, "point", onBar.first, onBar.second); r.go(10, "pinch", onBar.first, onBar.second); val x = onBar.first + 0.2
            r.two(8, "pinch", x, "point"); r.two(12, "pinch", x, "pinch"); assertTrue(r.desk.wantsBoth)
            r.two(30, if (gone == 1) null else "pinch", x, if (gone == 0) "pinch" else null); if (gone == 0) assertTrue(r.desk.wantsBoth) else assertTrue("$gone", !r.desk.wantsBoth)
            r.two(30, null, x, null); assertTrue(!r.desk.wantsBoth); assertEquals(1.0, w.size, 0.03)
            r.go(12, "point", onPage.first, onPage.second); r.go(8, "pinch", onPage.first, onPage.second); r.go(8, "point", onPage.first, onPage.second); assertEquals("and works on", listOf("DOWN", "UP"), r.log)
        }
    }

    @Test fun aFingerOnTheScreen() {
        val r = Room()
        r.desk.finger(HandPointer.Event.DOWN, 0.0, 0.05); r.desk.finger(HandPointer.Event.UP, 0.0, 0.05); repeat(4) { r.frame() }
        assertEquals("a quick tap", listOf("DOWN", "UP"), r.log); assertEquals(WebWindow.W / 2.0, r.lastU, 1.0); r.log.clear()
        r.desk.finger(HandPointer.Event.DOWN, -0.1726, 0.2635); r.frame(); assertEquals(WebWindow.Part.BACK, r.desk.pressed)
        r.desk.finger(HandPointer.Event.UP, -0.1726, 0.2635); r.frame(); assertEquals(listOf("back"), r.log); assertEquals(WebWindow.Part.NONE, r.desk.pressed)
        Quat.axis(0.0, 1.0, 0.0, 1.0, r.head); r.desk.finger(HandPointer.Event.DOWN, 0.0, 0.0); r.frame(); r.desk.finger(HandPointer.Event.UP, 0.0, 0.0); r.frame(); r.frame()
        val soon = r.desk.front!!.yaw; repeat(120) { r.frame() }
        assertTrue("it glides: $soon", soon > 0 && soon < 0.5); assertEquals("beside it: back in front", 1.0, r.desk.front!!.yaw, 1e-3)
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

    /** A finger on the screen at a place of a window (from its middle, in the page's pixels), wherever you look. */
    private fun Room.tap(w: WebWindow, x: Double, y: Double, up: Boolean = true) {
        val a = x * w.scale / w.far; val d = DoubleArray(3); val back = doubleArrayOf(-head[0], -head[1], -head[2], head[3])
        Quat.rotate(w.turn, kotlin.math.sin(a) * w.far, -y * w.scale, -kotlin.math.cos(a) * w.far, d); Quat.rotate(back, d[0], d[1], d[2], d)
        desk.finger(HandPointer.Event.DOWN, d[0] / -d[2], d[1] / d[2]); frame(); if (up) { desk.finger(HandPointer.Event.UP, d[0] / -d[2], d[1] / d[2]); repeat(90) { frame() } }
    }
    private fun Room.tap(w: WebWindow, p: WebWindow.Part) = tap(w, w.buttonX(p).toDouble(), w.buttonY(p).toDouble())
    private fun apart(ws: List<WebWindow>) { val o = ws.sortedBy { it.yaw }; for ((a, b) in o.zipWithNext()) assertTrue("${a.id} and ${b.id} overlap", a.yaw + a.left <= b.yaw - b.right + 1e-6) }

    @Test fun windowsMakeRoomForEachOther() {
        val r = Room(); r.desk.open(2); repeat(120) { r.frame() }; r.desk.open(3); repeat(120) { r.frame() }
        val w = r.desk.windows; assertEquals(listOf(1, 2, 3), w.map { it.id }); assertEquals("the new one before you", 0.0, w[2].yaw, 1e-6); apart(w)
        assertTrue("one on each side", w[0].yaw * w[1].yaw < 0); assertEquals(1.0, w[2].front.x, 1e-3); assertEquals(0.0, w[0].front.x, 1e-3)
        // Everything in front again: as it stands
        val apart = w[0].yaw - w[2].yaw; Quat.axis(0.0, 1.0, 0.0, 2.5, r.head); r.desk.toFront(); repeat(150) { r.frame() }
        assertEquals(2.5, w[2].yaw, 1e-3); assertEquals(apart, w[0].yaw - w[2].yaw, 1e-3)
    }

    @Test fun theOneYouUseComesForwardAndClosing() {
        val r = Room(); r.desk.open(2); repeat(120) { r.frame() }; val one = r.desk.windows[0]; val yaw = one.yaw
        Quat.axis(0.0, 1.0, 0.0, yaw, r.head); r.tap(one, 0.0, 0.0); assertEquals(listOf("DOWN", "UP"), r.log); assertEquals(1, r.desk.front!!.id); assertEquals("it stays where it is", yaw, one.yaw, 1e-9)
        r.log.clear(); r.tap(one, WebWindow.Part.CLOSE); assertEquals(listOf("closed 1"), r.log); assertEquals(listOf(2), r.desk.windows.map { it.id })
        Quat.identity().copyInto(r.head); r.tap(r.desk.front!!, WebWindow.Part.CLOSE); assertTrue(r.desk.windows.isEmpty()); assertEquals(null, r.desk.at)
        repeat(3) { r.frame() }; assertTrue("never an empty room", r.desk.menu.open); r.log.clear()
        r.desk.finger(HandPointer.Event.DOWN, 5.0, 0.0); r.frame(); r.desk.finger(HandPointer.Event.UP, 5.0, 0.0); r.frame(); assertTrue("nothing else to go to: it stays", r.desk.menu.open); assertTrue(r.log.isEmpty())
        r.desk.open(3); repeat(60) { r.frame() }; assertEquals(3, r.desk.front!!.id)
    }

    @Test fun draggedNearAnotherItSnaps() {
        val r = Room(); r.desk.open(2); repeat(120) { r.frame() }; val a = r.desk.windows[0]; val b = r.desk.windows[1]
        b.put(a.yaw + (if (a.yaw < 0) 1 else -1) * (0.1 + if (a.yaw < 0) a.left + b.right else a.right + b.left), a.pitch + 0.03)
        Quat.axis(0.0, 1.0, 0.0, b.yaw, r.head); r.tap(b, 0.0, WebWindow.GRAB_Y - WebWindow.H / 2.0, up = false)
        // the finger 0.06 towards the other
        val s = if (a.yaw < b.yaw) 1 else -1; val y0 = b.pitch
        val d = DoubleArray(3); Quat.rotate(b.turn, 0.0, -(WebWindow.GRAB_Y - WebWindow.H / 2.0) * b.scale, -b.far, d); val back = doubleArrayOf(-r.head[0], -r.head[1], -r.head[2], r.head[3]); Quat.rotate(back, d[0], d[1], d[2], d)
        val x = d[0] / -d[2]; val y = d[1] / d[2]
        for (i in 1..10) { r.desk.finger(null, x + s * 0.006 * i, y); r.frame() }; repeat(60) { r.frame() }
        assertEquals("same height", a.pitch, b.pitch, 1e-4); assertEquals("side by side", 0.02, abs(b.yaw - a.yaw) - (if (a.yaw < b.yaw) a.left + b.right else a.right + b.left), 1e-3)
        for (i in 1..20) { r.desk.finger(null, x + s * 0.06 - s * 0.02 * i, y); r.frame() }; r.desk.finger(HandPointer.Event.UP, x - s * 0.34, y); repeat(60) { r.frame() }
        assertTrue("and comes loose again: ${b.pitch} $y0", abs(b.pitch - y0) < 0.02)
    }

    @Test fun menuCardsAreApart() {
        val m = Menu(1.0); m.show((1..6).map { WebWindow(1.0, 2.0, it) }); val all = m.apps + m.windows
        assertEquals(6, m.windows.size)
        for (a in all) { assertTrue("${a.app?.id} inside", abs(a.x) + a.halfW <= Menu.LEFT + 1e-6 && a.y - a.halfH > Menu.HIGH && a.y + a.halfH < Menu.PILL_Y - Menu.PILL_H)
            assertEquals(a, m.find(a.x, a.y)); for (b in all) if (a !== b) assertTrue("${a.app?.id} ${b.app?.id}", maxOf(abs(a.x - b.x) - a.halfW - b.halfW, abs(a.y - b.y) - a.halfH - b.halfH) >= 20) }
    }

    @Test fun theSmallBarStaysBelowTheWindow() {
        for (pitch in listOf(0.4, 0.0, -0.6, -1.0, -1.3)) {
            val r = Room(); Quat.axis(1.0, 0.0, 0.0, pitch, r.head); repeat(120) { r.frame() }; val w = r.desk.front!!; val m = r.desk.menu.dock
            val low = w.pitch - (WebWindow.GRAB_Y + 20 - WebWindow.H / 2.0) * w.scale / w.far; assertTrue("$pitch: $low ${m.pitch}", m.pitch + Menu.DOCK_H * m.scale / m.far < low)
        }
    }

    @Test fun theMenuOpensThings() {
        val r = Room(); val m = r.desk.menu; r.tap(m.dock, 0.0, 0.0); assertTrue(m.open); r.log.clear()
        r.tap(m.sheet, m.apps[4].x, m.apps[4].y); assertEquals(listOf("open wikipedia"), r.log); assertTrue(!m.open)
        r.desk.open(2, app = "wikipedia"); repeat(90) { r.frame() }; r.desk.open(3); repeat(90) { r.frame() }; r.log.clear()
        r.desk.showMenu(); repeat(60) { r.frame() }; r.tap(m.sheet, m.apps[4].x, m.apps[4].y)
        assertTrue("it's there already", r.log.isEmpty()); assertEquals(2, r.desk.front!!.id); assertEquals("before you", 0.0, r.desk.front!!.yaw, 1e-3); apart(r.desk.windows)
        r.desk.showMenu(); repeat(60) { r.frame() }; val c = m.windows.first { it.window!!.id == 1 }; r.tap(m.sheet, c.x, c.y); assertEquals(1, r.desk.front!!.id)
        r.desk.showMenu(); repeat(60) { r.frame() }; r.tap(m.sheet, Menu.LEFT + 200, 0.0); assertTrue("beside it: away", !m.open); assertEquals(listOf<String>(), r.log)
        for (i in 4..6) r.desk.open(i); repeat(90) { r.frame() }; r.log.clear(); r.desk.showMenu(); repeat(60) { r.frame() }; r.tap(m.sheet, m.apps[1].x, m.apps[1].y); assertEquals(listOf("full"), r.log)
    }

    @Test fun placesComeBack() {
        val r = Room(); r.desk.open(2); repeat(120) { r.frame() }; r.desk.windows[0].set(0.8, 3.0); val p = r.desk.places()
        val n = Room(); n.desk.close(n.desk.front!!); repeat(60) { n.frame() }; n.desk.open(9); n.desk.open(8, p[0]); repeat(120) { n.frame() }
        val w = n.desk.windows.first { it.id == 8 }; assertEquals(r.desk.windows[0].yaw - r.desk.windows[1].yaw, w.yaw - n.desk.front!!.yaw, 1e-6); assertEquals(3.0, w.far, 1e-9); assertEquals(0.8, w.size, 1e-9)
    }

    @Test fun plusAndMinus() {
        val r = Room(); val before = r.desk.front!!.scale
        fun press(up: Boolean) = r.tap(r.desk.front!!, if (up) WebWindow.Part.BIGGER else WebWindow.Part.SMALLER)
        press(true); assertEquals(before * WebWindow.STEP, r.desk.front!!.scale, before * 1e-3)
        press(false); assertEquals(before, r.desk.front!!.scale, before * 1e-3)
        repeat(20) { press(true) }; assertEquals(before * WebWindow.BIGGEST, r.desk.front!!.scale, before * 1e-3); assertTrue(r.log.isEmpty())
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
