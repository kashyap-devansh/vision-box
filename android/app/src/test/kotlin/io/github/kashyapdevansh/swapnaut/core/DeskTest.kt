package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** From a hand in front of the camera to a touch on the website. */
class DeskTest {
    private class Room(halfW: Double = 0.65, far: Double = 1.4) {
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
        }, halfW, far).also { it.open(1) }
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

    @Test fun anOpenPalmBringsTheApps() {
        val r = Room(); r.go(12, "point", onPage.first, onPage.second); r.go(8, "open"); assertFalse("too short", r.desk.menu.open)
        r.go(15, "open"); assertTrue(r.desk.menu.open); r.go(60, "open"); assertTrue("told once", r.desk.menu.open)
        r.go(12, "point"); r.go(28, "open"); assertFalse("again: away with it", r.desk.menu.open); assertTrue(r.log.isEmpty())
        r.go(12, "point"); r.go(60, "back"); assertFalse("the back of the hand", r.desk.menu.open)
        r.go(60, "point", onPage.first, onPage.second); r.go(8, "pinch", onPage.first, onPage.second); r.go(40, "pinch", onPage.first, onPage.second - .05); assertFalse(r.desk.menu.open)
    }

    @Test fun anEmptyRoomStaysEmptyUntilYouAsk() {
        val r = Room(); r.desk.close(r.desk.front!!); repeat(200) { r.frame() }; assertTrue(r.desk.windows.isEmpty()); assertFalse(r.desk.menu.open)
        Quat.axis(0.0, 1.0, 0.0, 1.2, r.head); repeat(30) { r.frame() }; r.go(30, "open"); assertTrue(r.desk.menu.open); assertEquals(1.2, r.desk.menu.sheet.yaw, 0.01)
        r.go(12, "point"); r.go(30, "open"); assertFalse("and away again", r.desk.menu.open)
    }

    @Test fun aPinchIsATapOnThePage() {
        val r = Room(); r.go(12, "point", onPage.first, onPage.second); assertEquals(WebWindow.Part.PAGE, r.desk.over)
        val u = r.desk.front!!.u; val v = r.desk.front!!.v
        r.go(8, "pinch", onPage.first, onPage.second); r.go(8, "point", onPage.first, onPage.second)
        assertEquals(listOf("DOWN", "UP"), r.log); assertTrue("${r.lastU} for $u, ${r.lastV} for $v", abs(r.lastU - u) < 3 && abs(r.lastV - v) < 3)
    }

    @Test fun whileAVideoPlaysOnlyThePictureIsLeft() {
        val r = Room(); val w = r.desk.front!!; r.go(12, "point", onPage.first, onPage.second); r.desk.playing(1, true)
        r.go(60, "point", onPage.first, onPage.second); assertEquals("not at once", 1.0, w.bare.to, 0.0)
        r.go(60, "point", onPage.first, onPage.second); assertEquals("a hand that rests is no wish", 0.0, w.bare.to, 0.0); assertEquals("the cursor too", 0.0, r.desk.finds.to, 0.0)
        r.go(6, "point", onPage.first - .05, onPage.second); assertEquals("it moves: all is back", 1.0, w.bare.to, 0.0); assertEquals(1.0, r.desk.finds.to, 0.0)
        r.go(130, null); assertEquals(0.0, w.bare.to, 0.0); r.go(8, "point", onPage.first, onPage.second); assertEquals("the hand comes", 1.0, w.bare.to, 0.0)
        r.go(130, null); r.desk.playing(1, false); assertEquals("it stands still", 1.0, w.bare.to, 0.0); r.go(130, null); assertEquals(1.0, w.bare.to, 0.0)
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

    /** Pointing at the bar, and with the fingers closing a little off it: the bar is meant. Far off it: nothing. */
    @Test fun aPinchJustBesideTheBarTakesIt() {
        val beside = (1..60).map { onBar.second + it * 0.001 }.first { y -> Room().let { r -> r.go(12, "point", onBar.first, y); r.desk.over == WebWindow.Part.NONE } } + 0.003
        val r = Room(); r.go(12, "point", onBar.first, onBar.second); r.go(3, "point", onBar.first, beside); r.go(8, "pinch", onBar.first, beside); assertTrue("just beside", r.desk.carrying)
        val f = Room(); f.go(12, "point", onBar.first, onBar.second); f.go(30, "point", onBar.first, beside + 0.06); f.go(8, "pinch", onBar.first, beside + 0.06); assertFalse("far off", f.desk.carrying)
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

    /** More than one thing within a single picture: each happens where it happened, in order (audit L03). */
    private val down = HandPointer.Event.DOWN; private val up = HandPointer.Event.UP; private val off = HandPointer.Event.CANCEL; private val bx = -0.1726; private val by = 0.2635
    @Test fun aQuickFingerPressesWhereItCameDown() {
        val r = Room(); r.desk.finger(down, bx, by); r.desk.finger(null, 0.0, 0.0); r.desk.finger(off, 0.0, 0.0); r.frame(); assertEquals(WebWindow.Part.BACK, r.desk.pressed)
        repeat(6) { r.frame() }; assertTrue("called off: nothing " + r.log, r.log.isEmpty()); assertEquals(WebWindow.Part.NONE, r.desk.pressed)
    }
    @Test fun aQuickFingerCalledOffAndBackAgain() {
        val r = Room(); r.desk.finger(down, 0.0, 0.05); r.desk.finger(off, 0.0, 0.05); r.desk.finger(down, bx, by); r.desk.finger(up, bx, by); repeat(8) { r.frame() }
        assertEquals("the second one counts, once: " + r.log, 1, r.log.count { it == "back" }); assertFalse("the first was called off: " + r.log, "UP" in r.log); assertEquals(WebWindow.Part.NONE, r.desk.pressed)
    }
    @Test fun twoQuickTapsAreTwo() { val r = Room(); repeat(2) { r.desk.finger(down, bx, by); r.desk.finger(up, bx, by) }; repeat(8) { r.frame() }; assertEquals(listOf("back", "back"), r.log) }
    @Test fun farTooManyFingersLeaveNothingPressed() {
        val r = Room(); repeat(40) { r.desk.finger(down, bx, by); r.desk.finger(up, bx, by) }; r.desk.finger(down, bx, by); repeat(90) { r.frame() }; r.desk.finger(up, bx, by); repeat(4) { r.frame() }; assertEquals(WebWindow.Part.NONE, r.desk.pressed); assertFalse(r.desk.closed)
    }
    @Test fun anEndWithoutABeginningIsNothing() { val r = Room(); r.desk.finger(up, bx, by); r.desk.finger(null, bx, by); repeat(4) { r.frame() }; assertTrue(r.log.isEmpty()); assertFalse(r.desk.closed) }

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
        Quat.axis(0.0, 1.0, 0.0, yaw, r.head); r.tap(one, 0.0, 0.0); assertEquals("its page works where it stands", listOf("DOWN", "UP"), r.log); assertEquals(1, r.desk.front!!.id); assertEquals(yaw, one.yaw, 1e-6); assertEquals(0.0, r.desk.windows[0].yaw, 1e-6); assertTrue(yaw != 0.0)
        r.log.clear(); r.tap(one, WebWindow.Part.CLOSE); assertEquals(listOf("closed 1"), r.log); assertEquals(listOf(2), r.desk.windows.map { it.id })
        Quat.identity().copyInto(r.head); r.tap(r.desk.front!!, WebWindow.Part.CLOSE); assertTrue(r.desk.windows.isEmpty()); assertEquals(null, r.desk.at)
        repeat(3) { r.frame() }; assertFalse("only when asked for", r.desk.menu.open); r.desk.showMenu(); repeat(60) { r.frame() }; r.log.clear()
        r.desk.finger(HandPointer.Event.DOWN, 5.0, 0.0); r.frame(); r.desk.finger(HandPointer.Event.UP, 5.0, 0.0); r.frame(); assertFalse("beside it: away", r.desk.menu.open); assertTrue(r.log.isEmpty())
        r.desk.open(3); repeat(60) { r.frame() }; assertEquals(3, r.desk.front!!.id)
    }

    /** Drags the front window by its handle, a finger on the screen, by so much to the left. */
    private fun Room.drag(w: WebWindow, by: Double) {
        Quat.axis(0.0, 1.0, 0.0, w.yaw, head); tap(w, 0.0, WebWindow.GRAB_Y - WebWindow.H / 2.0, up = false)
        val y = (WebWindow.GRAB_Y - WebWindow.H / 2.0) * w.scale / w.far
        for (i in 0..20) { desk.finger(null, -kotlin.math.tan(by * i / 20), y / kotlin.math.cos(by * i / 20)); frame() }
        repeat(30) { frame() }; desk.finger(HandPointer.Event.UP, -kotlin.math.tan(by), y / kotlin.math.cos(by)); repeat(120) { frame() }
    }

    /** Nothing of a window, its bar and handle included, lies over another's page. */
    private fun clear(ws: List<WebWindow>) {
        val d = DoubleArray(3); val eye = DoubleArray(3)
        for (w in ws) for (i in -10..10) for (k in 0..12) {
            val low = k > 8; val x = i / 10.0 * (if (low) WebWindow.BAR_W / 2 else WebWindow.W / 2 + 20)
            val y = if (low) WebWindow.H / 2 + (k - 8) / 4.0 * (WebWindow.BELOW - WebWindow.H / 2) else (k / 4.0 - 1) * (WebWindow.H / 2)
            val a = x * w.scale / w.far
            Quat.rotate(w.turn, kotlin.math.sin(a) * w.far, -y * w.scale, -kotlin.math.cos(a) * w.far, d)
            for (o in ws) if (o !== w) assertFalse("${w.id} lies on ${o.id} at $x $y; ${ws.map { "%d: %.2f %.2f (%.2f %.2f)".format(it.id, it.yaw, it.pitch, it.left, it.right) }}", o.meet(eye, d) && o.covers(o.u, o.v))
        }
    }

    private fun spots(r: Room, but: WebWindow? = null) = r.desk.windows.filter { it !== but }.associate { it.id to listOf(it.yaw, it.pitch, it.far, it.size) }
    private fun same(what: String, a: Map<Int, List<Double>>, b: Map<Int, List<Double>>) { assertEquals(what, a.keys, b.keys); for ((id, p) in a) for (k in p.indices) assertEquals("$what: $id", p[k], b.getValue(id)[k], 1e-6) }

    /** In the headset, and in the hand (see RoomView). */
    @Test fun newOnesFindAPlaceAroundYouThenAbove() = listOf(1.0, 0.64).forEach { size ->
        val r = Room(size, 2.0); val w = r.desk.windows
        fun low() = w.filter { it.pitch < 0.2 }
        for (i in 2..9) {
            val before = spots(r); r.desk.open(i); repeat(120) { r.frame() }; clear(w)
            assertEquals("the new one before you", 0.0, w.last().yaw, 1e-3); assertEquals(minOf(5, i), low().size)
            assertEquals("only the one in the way moved", 1, before.count { (id, p) -> val o = w.first { it.id == id }; abs(o.yaw - p[0]) > 1e-6 || abs(o.pitch - p[1]) > 1e-6 })
            if (i == 5) assertEquals("two on each side", listOf(2, 2), listOf(w.count { it.yaw > 0.1 }, w.count { it.yaw < -0.1 }))
        }
        assertTrue("all as big as before", w.all { it.size == 1.0 && it.goalFar == 2.0 })
        // closing: nobody moves
        while (w.size > 1) { val gone = w[w.size / 2]; val before = spots(r, gone); r.desk.close(gone); repeat(120) { r.frame() }; same("closed ${gone.id}", before, spots(r)) }
    }

    @Test fun aDraggedWindowMovesAlone() {
        val r = Room(); for (i in 2..4) { r.desk.open(i); repeat(120) { r.frame() } }; val c = r.desk.front!!; val before = spots(r, c)
        for ((n, by) in listOf(0.15, 0.6, -1.3, 1.2).withIndex()) { val yaw = c.yaw; r.drag(c, by); assertEquals("there it stays", 0.0, Leash.turn(c.yaw - yaw - by), 0.02); same("drag $n", before, spots(r, c)) }
        // one at the side as well: the one before you stays; and plus and minus move nobody
        val o = r.desk.windows.first { it !== c }; val rest = spots(r, o); val yaw = o.yaw; r.drag(o, 0.4); assertEquals(0.0, Leash.turn(o.yaw - yaw - 0.4), 0.02); same("side", rest, spots(r, o))
        Quat.axis(0.0, 1.0, 0.0, o.yaw, r.head); r.tap(o, WebWindow.Part.BIGGER); assertTrue(o.size > 1.05); same("bigger", rest, spots(r, o))
    }

    @Test fun aFistBringsThemAsTheyStand() {
        val r = Room(); for (i in 2..4) { r.desk.open(i); repeat(120) { r.frame() } }; val c = r.desk.windows[1]; r.drag(c, 0.5); val a = r.desk.front!!; assertEquals(c, a)
        val was = r.desk.windows.associate { it.id to (Leash.turn(it.yaw - a.yaw) to it.pitch - a.pitch) }; Quat.axis(0.0, 1.0, 0.0, -2.2, r.head); r.desk.toFront(); repeat(200) { r.frame() }
        assertEquals("the one you use before you", 0.0, Leash.turn(a.yaw + 2.2), 1e-3); for (w in r.desk.windows) { assertEquals("${w.id}", was.getValue(w.id).first, Leash.turn(w.yaw - a.yaw), 1e-3); assertEquals(was.getValue(w.id).second, w.pitch - a.pitch, 1e-3) }
    }

    @Test fun whereYouPutThemTheyComeBack() {
        val r = Room(); for (i in 2..4) { r.desk.open(i); repeat(120) { r.frame() } }; r.drag(r.desk.windows[0], 0.7); r.drag(r.desk.windows[1], -0.35); Quat.identity().copyInto(r.head); r.desk.toFront(); repeat(200) { r.frame() }
        val n = Room(); n.desk.close(n.desk.front!!); repeat(60) { n.frame() }; r.desk.places().asReversed().forEach { n.desk.open(it.id, it) }; repeat(120) { n.frame() }
        val a = spots(r); val b = spots(n); for ((id, p) in a) for (k in p.indices) assertEquals("$id", 0.0, Leash.turn(p[k] - b.getValue(id)[k]), 1e-3)
    }

    @Test fun allLargerFindPlacesAnew() {
        val r = Room(); for (i in 2..5) { r.desk.open(i); repeat(120) { r.frame() } }; r.desk.showPanel(); repeat(60) { r.frame() }; val p = r.desk.panel
        val page = p.cards.first { it.page == Panel.Page.WINDOWS }; r.tap(p.sheet, page.x, page.y); val c = p.cards.first { it.choice == Choice.SIZE }; r.tap(p.sheet, c.x, c.y); repeat(120) { r.frame() }
        assertEquals(1.25, r.desk.windows[0].size, 1e-3); clear(r.desk.windows)
    }

    /** The room is shown larger, the windows smaller: side by side they stay. */
    @Test fun aLargerRoomKeepsThemSideBySide() {
        val r = Room(1.0, 2.0); for (i in 2..4) { r.desk.open(i); repeat(120) { r.frame() } }; val w = r.desk.windows; val yaw = w.maxOf { it.yaw }
        r.desk.larger(1.8); repeat(200) { r.frame() }; clear(w); assertEquals("nearer by as much as they're smaller", yaw * w[0].less, w.maxOf { it.yaw }, 0.03)
    }

    private fun Room.sign(pose: String, n: Int = 40) { go(12, "point"); go(n, pose); go(12, "point"); log.remove("UP") }

    @Test fun twoFingersHideTheWindowsAndBringThemBack() {
        val r = Room(); for (i in 2..6) { r.desk.open(i); repeat(90) { r.frame() } }; val before = r.desk.windows.map { listOf(it.id.toDouble(), it.yaw, it.pitch, it.far, it.size) }
        r.sign("two"); assertTrue(r.desk.hidden); assertEquals(0.0, r.desk.view.x, 1e-2); assertEquals(6, r.desk.places().size)
        r.go(12, "point", onPage.first, onPage.second); r.go(8, "pinch", onPage.first, onPage.second); r.go(8, "point", onPage.first, onPage.second); assertTrue("nothing there to press: ${r.log}", r.log.isEmpty()); assertTrue(r.desk.hidden)
        repeat(600) { r.frame() }; r.sign("two"); assertFalse(r.desk.hidden); assertEquals(1.0, r.desk.view.x, 1e-2)
        assertEquals("where they were", before, r.desk.windows.map { listOf(it.id.toDouble(), it.yaw, it.pitch, it.far, it.size) })
        // nothing else brings them back, but a window opened or chosen
        r.sign("two"); r.sign("fist"); r.desk.finger(HandPointer.Event.DOWN, 0.0, 0.0); r.frame(); r.desk.finger(HandPointer.Event.UP, 0.0, 0.0); repeat(60) { r.frame() }; assertTrue(r.desk.hidden); assertTrue(r.log.isEmpty()); r.sign("two"); assertFalse(r.desk.hidden)
        r.sign("two"); r.desk.open(7); assertFalse(r.desk.hidden)
    }

    @Test fun aSignForWalkingAndBack() {
        val r = Room(); r.desk.panel.set(Settings().with(Choice.ZOOM, 4)); assertEquals(4, r.desk.room)
        r.sign("horns"); assertEquals("as large as it is", 1, r.desk.room); assertTrue(r.desk.walking); repeat(90) { r.frame() }; assertEquals("windows only faintly", 0.2, r.desk.faint, 0.01); assertFalse(r.desk.hidden); assertFalse(r.desk.menu.open); assertEquals("nothing closed or pressed: ${r.log}", 0, r.log.size)
        r.go(12, "point", onPage.first, onPage.second); r.go(8, "pinch", onPage.first, onPage.second); r.go(8, "point", onPage.first, onPage.second); assertTrue("nothing there to press: ${r.log}", r.log.isEmpty())
        for (other in listOf("two", "two", "fist", "crossed")) { r.sign(other); assertEquals(other, 1, r.desk.room) }
        r.sign("horns"); assertEquals("as chosen", 4, r.desk.room); repeat(90) { r.frame() }; assertEquals(1.0, r.desk.faint, 0.01); r.sign("horns", 5); assertEquals("only in passing", 4, r.desk.room)
        r.sign("horns"); r.desk.open(7); assertFalse("who opens a window wants to see it", r.desk.walking)
        r.desk.panel.set(Settings().with(Choice.WALK, 0)); r.sign("horns"); assertEquals("switched off", 4, r.desk.room)
    }

    @Test fun noSignIsTakenForAnother() {
        for (pose in listOf("point", "pinch", "two", "crossed", "flat", "together", "fist", "open")) assertFalse(pose, Hand.horns(Fake.shape(pose)))
        val l = Fake.look(0, "horns"); assertTrue(Hand.horns(l.shape!!)); assertFalse(Hand.two(l.shape)); assertEquals(0, Hand.crossed(l.points!!, l.shape)); assertFalse(Hand.palm(l.points, l.shape, false, DoubleArray(4)))
    }

    @Test fun crossedFingersCloseThemAllForGood() {
        for (away in listOf(false, true)) {
            val r = Room(); r.desk.open(2); repeat(90) { r.frame() }; if (away) { r.sign("two"); assertTrue(r.desk.hidden) }
            r.sign("crossed"); assertEquals(setOf("closed 1", "closed 2"), r.log.toSet()); assertTrue(r.desk.windows.isEmpty()); assertTrue(r.desk.places().isEmpty()); assertFalse(r.desk.menu.open)
            r.log.clear(); r.sign("two"); r.sign("crossed"); assertFalse("they don't come back", r.desk.hidden); assertTrue(r.desk.windows.isEmpty() && r.log.isEmpty())
            r.desk.open(3); repeat(60) { r.frame() }; assertEquals(3, r.desk.front!!.id); assertEquals(1.0, r.desk.view.x, 1e-3)
        }
    }

    @Test fun menuCardsAreApart() {
        val m = Menu(1.0); m.show((1..9).map { WebWindow(1.0, 2.0, it) }); 
        assertEquals(9, m.windows.size)
        assertEquals(2, m.pages); assertEquals(App.ALL.size - 1, m.apps.size)
        for (p in 0 until m.pages) { m.turn(p, true); val all = m.apps.filter { it.page == p } + m.windows; if (p < m.pages - 1) assertEquals(17 + 9, all.size)
        for (a in all) { assertTrue("${a.app?.id} inside", abs(a.x) + a.halfW <= Menu.LEFT + 1e-6 && a.y - a.halfH > Menu.HIGH && a.y + a.halfH < Menu.PILL_Y - Menu.PILL_H)
            assertEquals(a, m.find(a.x, a.y)); for (b in all) if (a !== b) assertTrue("${a.app?.id} ${b.app?.id}", maxOf(abs(a.x - b.x) - a.halfW - b.halfW, abs(a.y - b.y) - a.halfH - b.halfH) >= 20) } }
    }

    @Test fun theMenuSlides() {
        val r = Room(); val m = r.desk.menu; r.desk.showMenu(); repeat(60) { r.frame() }; r.log.clear(); assertEquals(0, m.page); val first = m.apps[1]; val next = m.apps.first { it.page == 1 }
        assertEquals(1.0, first.show, 0.0); assertEquals("the next page isn't seen", 0.0, next.show, 0.0)
        // Pulled: it comes along, flies on to the next, one page at a time
        m.grab(r.t); for (i in 1..10) { m.pull(-i * 60.0, r.t + i * 16L); m.step(16) }; assertEquals(600 / Menu.PAGE, m.slid.x, 1e-6); assertTrue(next.show > 0); m.letGo(); repeat(90) { r.frame() }; assertEquals(1, m.page); assertEquals(1.0, m.slid.x, 0.01); assertEquals(1.0, next.show, 0.01); assertEquals(0.0, first.show, 0.0)
        val end = m.pages - 1; m.turn(end, true); m.grab(r.t); for (i in 1..10) { m.pull(-i * 150.0, r.t + i * 16L); m.step(16) }; assertTrue("past the end it gives way", m.slid.x - end in .05..0.45); m.letGo(); repeat(90) { r.frame() }; assertEquals(end, m.page)
        m.grab(r.t); m.pull(60.0, r.t + 300); m.letGo(); assertEquals("a little isn't enough", end, m.page); val d = m.dots; assertEquals(m.pages, d.size); repeat(60) { r.frame() }; r.tap(m.sheet, d[0].x, d[0].y); assertEquals(0, m.page)
        m.arrange(mapOf("maps" to 9, "imdb" to 3)); assertEquals(listOf("youtube", "gallery", "dinosaurs", "maps", "imdb"), m.apps.take(5).map { it.app!!.id })
    }

    @Test fun pullingTheMenuOpensNothing() {
        val r = Room(); r.desk.showMenu(); repeat(60) { r.frame() }; r.log.clear(); r.go(12, "point", .06, .09); assertNotNull(r.desk.menu.hot?.app); r.go(8, "pinch", .06, .09)
        for (i in 1..14) r.go(1, "pinch", .06 - i * .008, .09); r.go(8, "point", -.052, .09); assertTrue("${r.log}", r.log.isEmpty()); assertTrue(r.desk.menu.open); assertEquals(1, r.desk.menu.page)
    }

    @Test fun theMenuOpensThings() {
        val r = Room(); val m = r.desk.menu; r.desk.showMenu(); repeat(60) { r.frame() }; assertTrue(m.open); r.log.clear(); val wiki = m.apps.first { it.app!!.id == "spotify" }
        r.tap(m.sheet, wiki.x, wiki.y); assertEquals(listOf("open spotify"), r.log); assertTrue(!m.open)
        r.desk.open(2, app = "spotify"); repeat(90) { r.frame() }; r.desk.open(3); repeat(90) { r.frame() }; r.log.clear()
        r.desk.showMenu(); repeat(60) { r.frame() }; r.tap(m.sheet, wiki.x, wiki.y)
        assertTrue("it's there already", r.log.isEmpty()); assertEquals(2, r.desk.front!!.id); assertEquals("before you", 0.0, r.desk.front!!.yaw, 1e-3); apart(r.desk.windows)
        r.desk.showMenu(); repeat(60) { r.frame() }; val c = m.windows.first { it.window!!.id == 1 }; r.tap(m.sheet, c.x, c.y); assertEquals(1, r.desk.front!!.id)
        r.desk.showMenu(); repeat(60) { r.frame() }; r.tap(m.sheet, -Menu.LEFT - 200, 0.0); assertTrue("beside it: away", !m.open); assertEquals(listOf<String>(), r.log)
        for (i in 4..9) r.desk.open(i); repeat(90) { r.frame() }; r.log.clear(); r.desk.showMenu(); repeat(60) { r.frame() }; r.tap(m.sheet, m.apps[1].x, m.apps[1].y); assertEquals(listOf("full"), r.log)
    }

    @Test fun placesComeBack() {
        val r = Room(); for (i in 2..7) { r.desk.open(i); repeat(60) { r.frame() } }; r.desk.windows[0].set(0.8, 3.0); r.desk.toFront(); repeat(120) { r.frame() }
        val n = Room(); n.desk.close(n.desk.front!!); repeat(60) { n.frame() }; r.desk.places().asReversed().forEach { n.desk.open(it.id, it) }; repeat(120) { n.frame() }
        for (w in r.desk.windows) { val o = n.desk.windows.first { it.id == w.id }; assertEquals("${w.id}", w.yaw, o.yaw, 1e-3); assertEquals(w.pitch, o.pitch, 1e-3); assertEquals(w.far, o.far, 1e-9); assertEquals(w.size, o.size, 1e-9) }
        assertEquals("the same one before you", 7, n.desk.windows.minBy { abs(it.yaw) + abs(it.pitch) }.id)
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
