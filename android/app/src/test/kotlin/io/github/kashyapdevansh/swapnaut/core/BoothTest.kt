package io.github.kashyapdevansh.swapnaut.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class BoothTest {
    private class Room {
        val told = ArrayList<String>(); val kept = ArrayList<Settings>(); val heard = ArrayList<Pair<Double, Boolean>>(); val asked = ArrayList<Int>(); val pages = ArrayList<Int>()
        val desk: Desk = Desk(object : Desk.Out {
            override fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long) { if (a == PageTouch.Action.DOWN) pages.add(w.id) }
            override fun back(w: WebWindow) = Unit
            override fun reload(w: WebWindow) = Unit
            override fun closed(w: WebWindow) = Unit
            override fun open(app: App) = Unit
            override fun full() = Unit
            override fun buzz() = Unit
            override fun turned(e: HandPointer.Event, late: Long) = Unit
            override fun cinema(on: Boolean, opening: Boolean) { told.add(if (on) "on" else "over") }
            override fun changed(s: Settings) { kept.add(s) }
            override fun volume(v: Double, done: Boolean) { heard.add(v to done) }
            override fun seat(n: Int) { asked.add(n) }
            override fun again() { told.add("again") }
            override fun noSeat() { told.add("lost") }
        }, 0.64, 2.0)
        val booth get() = desk.booth; val cinema get() = desk.cinema
        val head = Quat.identity(); private val eye = DoubleArray(3); var t = 1000L
        fun go(ms: Int) = repeat(ms / 16) { desk.frame(t, head, eye, null, head, t); t += 16 }
        /** Looks from the head at a place on this sheet; then a finger there. (Fingers are given as on the glass: see Desk.) */
        fun sign(look: String, frames: Int = 60) = repeat(frames) { i -> desk.frame(t, head, eye, if (i % 2 == 0) Fake.look(t, look) else null, head, t); t += 16 }
        /** Looks right at a place on this window, so the middle of the view points at it; then a finger taps, or slides forward (to the right) by so much (tangent). */
        fun at(s: Booth.Stand, x: Double, y: Double) = at(s.sheet, x, y)
        fun tapGate(x: Double, y: Double) { at(booth.gate, x, y); desk.finger(HandPointer.Event.DOWN, 0.0, 0.0); go(64); desk.finger(HandPointer.Event.UP, 0.0, 0.0); go(32) }
        fun at(w: WebWindow, x: Double, y: Double) {
            val p = DoubleArray(3); val a = x * w.scale / w.bend; Quat.rotate(w.turn, kotlin.math.sin(a) * w.bend, -y * w.scale, -kotlin.math.cos(a) * w.bend, p); for (i in 0..2) p[i] += w.axis[i]
            val q = Quat.identity(); Quat.axis(0.0, 1.0, 0.0, atan2(-p[0], -p[2]), head); Quat.axis(1.0, 0.0, 0.0, atan2(p[1], hypot(p[0], p[2])), q); Quat.mul(head, q, head); go(48)
        }
        fun tap(s: Booth.Stand, x: Double, y: Double) { at(s, x, y); desk.finger(HandPointer.Event.DOWN, 0.0, 0.0); go(64); desk.finger(HandPointer.Event.UP, 0.0, 0.0); go(100) }
        fun pull(s: Booth.Stand, on: Double) { at(s, 0.0, Booth.WINDOW_Y); desk.finger(HandPointer.Event.DOWN, 0.0, 0.0); go(32); for (i in 1..20) { desk.finger(null, on * i / 20, 0.0); go(16) }; go(64); desk.finger(HandPointer.Event.UP, on, 0.0); go(64) }
        fun sit(): Room { desk.open(1); go(1500); desk.toggleCinema(); go(9000); return this }
        fun shown(): Room { sit(); desk.toggleBooth(); go(700); assertTrue(booth.open); return this }
    }

    @Test fun threeFingersOnlyInTheCinema() {
        val r = Room(); r.desk.open(1); r.go(1500); r.sign("point"); r.sign("three"); assertFalse("not in the room", r.booth.open)
        r.sign("point"); r.desk.toggleCinema(); r.go(2000); r.sign("three"); assertFalse("not while it opens", r.booth.open); r.go(8000)
        r.sign("point"); r.sign("three"); assertTrue(r.booth.open); r.sign("point"); r.sign("three"); assertFalse("again: away", r.booth.open)
        r.sign("point"); r.sign("three"); assertTrue(r.booth.open); r.sign("open", 6); r.sign("point"); r.sign("fist", 90); assertFalse("a fist closes it", r.booth.open); assertTrue(r.cinema.on)
        assertTrue("nothing went to the film", r.pages.isEmpty())
    }
    @Test fun itStandsBeforeYouAndTheRestToTheRight() {
        val r = Room().shown(); assertEquals(Booth.Tab.SEAT, r.booth.main.tab); assertTrue(r.booth.at === r.booth.main); assertEquals(0.0, r.booth.main.sheet.yaw, 0.02)
        assertEquals(1.0, r.booth.main.near.x, 0.05); Quat.axis(0.0, 1.0, 0.0, -0.8, r.head); r.go(900); assertTrue(r.booth.at === r.booth.side); assertEquals(1.0, r.booth.side.near.x, 0.05); assertEquals(0.0, r.booth.main.near.x, 0.05)
        // (their edges don't touch)
        assertTrue("a gap of 6 degrees at least", Booth.ASIDE > 2 * atan2(Booth.W / 2 * Booth.PIXEL, Booth.FAR * Booth.METRE) + 0.105)
    }
    @Test fun everySeatCanBeChosen() {
        assertEquals(listOf(8, 9, 13, 12), Hall.ALL.map { it.seats[Seat.USUAL].ticket })
        for (h in Hall.ALL) {
            assertEquals(Seat.COUNT, h.seats.size); assertEquals(0.0, h.seats[Seat.USUAL].aim, 1e-12); assertEquals((0..5).toList(), h.seats.map { it.view }.distinct().sorted())
            val b = Booth(); b.hall = h; for (i in h.seats.indices) { val p = h.seats[i].pixel; assertTrue("$i in the window", b.inside(p[0], p[1]) && p[1] < Booth.STRIP); assertEquals(i, b.find(b.main, p[0], p[1])!!.n); assertEquals("beside it: the nearest", i, b.find(b.main, p[0] + 30, p[1] - 12)!!.n) }
        }
        val r = Room().shown(); val s = Hall.BLACK.seats[2]; r.tap(r.booth.main, s.pixel[0], s.pixel[1])
        assertTrue(r.cinema.moving); assertEquals(2, r.kept.last().seat); r.go(500); assertEquals(listOf(2), r.asked); assertEquals("all dark", 1.0, r.cinema.veil, 1e-9); assertEquals(0.0, r.cinema.lamps, 1e-9)
        r.go(500); assertEquals("until the view is there", 1.0, r.cinema.veil, 1e-9); r.cinema.ready(); r.go(800); assertEquals(0.0, r.cinema.veil, 1e-9); assertEquals(2, r.cinema.seat); assertTrue(r.booth.open)
    }
    @Test fun fromEverySeatTheScreenIsWhereItStands() {
        for (h in Hall.ALL) for ((i, s) in h.seats.withIndex()) {
            val r = Room(); r.desk.set(Settings(seat = i, hall = h.number).with(Choice.OPENING, 0)); r.sit(); val w = r.cinema.film!!; assertEquals(i, r.cinema.seat); assertEquals(0, r.asked.size)
            // its middle is straight ahead, as far as it is from there; the curve is the same
            assertEquals("$i", 0.0, w.middle[0], 1e-6); assertEquals(hypot(s.side, h.far - h.pitch * s.row), -w.middle[2], 1e-6); assertEquals(h.rise * s.row, w.middle[1], 1e-9)
            assertTrue(w.meet(DoubleArray(3), doubleArrayOf(0.0, w.middle[1], w.middle[2]))); assertEquals(WebWindow.W / 2.0, w.u, 1.0); assertEquals(WebWindow.H / 2.0, w.v, 1.0)
        }
    }
    @Test fun aViewThatNeverComes() { val r = Room().sit(); r.cinema.move(0); r.go(3000); assertEquals(1.0, r.cinema.veil, 1e-9); r.go(2500); assertEquals(0.0, r.cinema.veil, 1e-9) }
    @Test fun afterTheSeatTheWindowIsAsItWas() {
        val r = Room(); r.desk.open(1); r.go(2000); val w = r.desk.front!!; val m = w.middle.copyOf(); r.desk.toggleCinema(); r.go(9000); r.cinema.move(6); r.go(500); r.cinema.ready(); r.go(800); r.desk.toggleCinema(); r.go(2000)
        assertFalse(r.cinema.on); for (i in 0..2) assertEquals(m[i], w.middle[i], 1e-3); assertEquals(0.0, abs(w.axis[0]) + abs(w.axis[1]) + abs(w.axis[2]), 1e-9)
    }
    @Test fun lampsSoundAndFilmLightArePulled() {
        val r = Room().shown(); r.desk.panel.heard(0.5); r.tap(r.booth.main, r.booth.main.x(Booth.Tab.LIGHTS), Booth.ROW_Y); assertEquals(Booth.Tab.LIGHTS, r.booth.main.tab)
        val was = r.desk.panel.now.lamps; r.pull(r.booth.main, 0.15); assertTrue("${r.desk.panel.now.lamps}", r.desk.panel.now.lamps > was + 0.05); r.go(500); assertEquals("the real hall too", r.desk.panel.now.lamps, r.cinema.lamps, 1e-6); assertEquals("kept once let go", r.desk.panel.now, r.kept.last())
        r.pull(r.booth.main, -0.9); assertEquals(0.0, r.desk.panel.now.lamps, 1e-9); r.go(100); assertEquals(0.0, r.cinema.lamps, 1e-9)
        r.tap(r.booth.main, r.booth.main.x(Booth.Tab.SOUND), Booth.ROW_Y); r.pull(r.booth.main, 0.9); assertEquals(1.0 to true, r.heard.last())
        r.tap(r.booth.side, r.booth.side.x(Booth.Tab.FILM), Booth.ROW_Y); assertEquals(Booth.Tab.FILM, r.booth.side.tab); r.pull(r.booth.side, 0.9); assertEquals(Booth.MOST_SPILL, r.cinema.spill, 1e-6); assertTrue(r.booth.open)
    }
    @Test fun aHandSlidesForwardAndBackward() {
        assertEquals("still", 0.5, Booth.slid(0.5, 0.0, 1.0), 1e-9); assertEquals("a guess of the camera", 0.5, Booth.slid(0.5, 0.0, 1.04), 1e-9)
        // (arm's bend to arm's length and back, in metres)
        assertTrue("forward is more", Booth.slid(0.2, 0.0, 0.52 / 0.42) > 0.6); assertTrue("backward is less", Booth.slid(0.8, 0.0, 0.42 / 0.52) < 0.4)
        assertEquals(1.0, Booth.slid(0.2, 0.0, 0.62 / 0.42), 1e-9); assertEquals(0.0, Booth.slid(0.9, 0.0, 0.42 / 0.62), 1e-9); assertEquals("along the window", 0.6, Booth.slid(0.5, 62.0, 1.0), 1e-9)
    }
    @Test fun theOpeningAndTheWayOut() {
        val r = Room().shown(); r.tap(r.booth.side, r.booth.side.x(Booth.Tab.OPENING), Booth.ROW_Y); r.tap(r.booth.side, 800.0, 590.0); assertEquals(0, r.kept.last()[Choice.OPENING]); assertTrue(r.booth.open)
        r.tap(r.booth.side, 0.0, 0.0); assertFalse(r.booth.open); assertEquals("again", r.told.last()); assertEquals("dark again", 0.0, r.cinema.shown, 1e-9); r.go(9000); assertEquals(1.0, r.cinema.shown, 1e-9); assertTrue(r.cinema.on)
    }
    @Test fun theDoorsAskOnceMore() {
        val r = Room().shown(); val b = r.booth; r.tap(b.main, b.main.x(Booth.Tab.WAY), Booth.ROW_Y); assertTrue(b.asking && b.open); r.go(700); assertEquals("only the doors", 0.0, b.main.sheet.shown.x, 1e-2); assertTrue(r.cinema.on)
        r.tapGate(-100.0, Booth.TICKET_Y); assertFalse(b.asking); assertTrue("back to the controls", b.open); assertTrue(r.cinema.on); r.go(700)
        r.tap(b.main, b.main.x(Booth.Tab.WAY), Booth.ROW_Y); r.go(700); r.tapGate(0.0, 900.0); assertTrue("beside them nothing happens", b.asking); r.tapGate(350.0, Booth.TICKET_Y); assertTrue("a short pinch tears it too", b.going && r.cinema.on)
        r.go(1000); assertTrue("they open, you walk", b.doors.x > 0.4 && b.walked > 0.0 && b.light < 0.3); r.desk.toggleBooth(); assertTrue("too late to turn back", b.going)
        r.go(1200); assertTrue(r.cinema.on.not() || r.cinema.leaving); assertEquals("behind the light", 1.0, b.light, 1e-6); r.go(2200); assertFalse(r.cinema.on); assertFalse(b.open); assertEquals(0.0, b.light, 1e-6); assertEquals("over", r.told.last())
        r.desk.toggleCinema(); r.go(9000); r.desk.toggleBooth(); r.go(700); assertTrue("next time as before", b.open && !b.asking); assertEquals(0.0, b.doors.x, 1e-3)
    }
    @Test fun theTicketTears() {
        // 1 px is so much of the view
        val r = Room().shown(); val b = r.booth; b.ask(0.0); r.go(700); val px = b.gate.scale / b.gate.far
        fun pull(vararg to: Double) { r.at(b.gate, 350.0, Booth.TICKET_Y); r.desk.finger(HandPointer.Event.DOWN, 0.0, 0.0); r.go(64); for (x in to) { r.desk.finger(null, x * px, 0.0); r.go(80) } }
        pull(40.0, 60.0); assertTrue("it gives a little", b.tear.x > 15 && !b.going); r.desk.finger(null, 20.0 * px, 0.0); r.go(80); r.desk.finger(HandPointer.Event.UP, 20.0 * px, 0.0); r.go(700); assertFalse("pushed back: you stay", b.going); assertEquals(0.0, b.tear.x, 0.5); assertTrue(b.asking)
        pull(60.0, 120.0, 200.0); assertTrue("off it comes while you pull", b.going); assertEquals(0.0, b.doors.x, 0.05); r.desk.finger(HandPointer.Event.UP, 200.0 * px, 0.0); r.go(4500); assertFalse(r.cinema.on); assertFalse(b.open)
    }
    @Test fun aFistSendsTheDoorsAway() { val r = Room().shown(); r.booth.ask(0.0); r.go(500); r.sign("point"); r.sign("fist", 90); assertFalse(r.booth.open); assertTrue(r.cinema.on) }
    @Test fun everyHallCanBeChosen() {
        val b = Booth(); b.turn(b.main, Booth.Tab.HALLS); for ((n, p) in listOf(-444.0 to -150.0, 444.0 to -150.0, -444.0 to 400.0, 444.0 to 400.0).withIndex()) assertEquals(n, b.find(b.main, p.first, p.second)!!.n)
        for (n in 2..3) { val r = Room().shown(); r.tap(r.booth.main, r.booth.main.x(Booth.Tab.HALLS), Booth.ROW_Y); r.tap(r.booth.main, if (n == 2) -444.0 else 444.0, 400.0); assertEquals(n, r.kept.last().hall); r.go(600); assertTrue(r.cinema.hall === Hall.ALL[n]); r.told.clear(); r.cinema.ready(); assertEquals(listOf("again"), r.told); r.go(18_000); assertTrue(r.cinema.calm) }
    }
    @Test fun intoTheOtherHall() {
        val r = Room().shown(); val c = r.cinema; r.tap(r.booth.main, r.booth.main.x(Booth.Tab.HALLS), Booth.ROW_Y); r.tap(r.booth.main, 444.0, -150.0)
        assertFalse(r.booth.open); assertTrue(c.moving); assertEquals(1, r.kept.last().hall); r.go(600); assertEquals(1.0, c.veil, 1e-9); assertTrue(c.hall === Hall.RED); assertEquals("its view is asked for once", listOf(Seat.USUAL), r.asked)
        val w = c.film!!; assertEquals(Hall.RED.far, w.far, 1e-9); assertEquals(Hall.RED.wide, w.scale * WebWindow.W, 1e-9); r.told.clear(); c.ready(); assertEquals("with its opening", listOf("again"), r.told)
        r.go(100); assertEquals(0.0, c.shown, 1e-9); r.go(1700); assertTrue("its lamps are on", c.lamps > 0.6); r.go(5500); assertEquals("and out", 0.0, c.lamps, 0.01); r.go(9000); assertTrue(c.calm); assertEquals(1.0, c.open, 1e-9)
        // back again: without the opening it's simply there
        r.desk.set(r.desk.panel.now.with(Choice.OPENING, 0)); r.told.clear(); r.desk.toggleBooth(); r.go(700); assertTrue(r.booth.open); r.tap(r.booth.main, r.booth.main.x(Booth.Tab.HALLS), Booth.ROW_Y); r.tap(r.booth.main, -444.0, -150.0); r.go(600); c.ready(); r.go(900)
        assertTrue(c.hall === Hall.BLACK); assertTrue(r.told.isEmpty()); assertEquals(1.0, c.shown, 1e-9); assertTrue(c.calm); assertEquals(Hall.BLACK.wide, w.scale * WebWindow.W, 1e-9)
    }
    /** A view that never comes (audit A01): back where you were, and never as if it were there. */
    @Test fun aLostViewLeavesYouWhereYouWere() {
        val r = Room().shown(); val c = r.cinema; val w = c.film!!; val far = w.far; val wide = w.scale
        r.tap(r.booth.main, r.booth.main.x(Booth.Tab.HALLS), Booth.ROW_Y); r.tap(r.booth.main, 444.0, -150.0); r.go(600); assertTrue(c.hall === Hall.RED); r.told.clear()
        r.go(5000); assertEquals("told once", 1, r.told.count { it == "lost" }); assertTrue(c.hall === Hall.BLACK); assertEquals(Seat.USUAL, c.seat); assertFalse(c.moving); assertEquals(0.0, c.veil, 1e-9); assertEquals(far, w.far, 1e-9); assertEquals(wide, w.scale, 1e-9); assertEquals(0, r.desk.panel.now.hall)
        assertTrue("no opening of a hall that isn't there", "again" !in r.told); c.ready(); assertTrue("too late", c.hall === Hall.BLACK); assertFalse(c.moving)
        c.move(c.seat, Hall.RED); r.go(600); c.ready(); r.go(900); assertTrue("and once more it works", c.hall === Hall.RED)
    }
    @Test fun betweenThemNothingCloses() { val r = Room().shown(); r.tap(r.booth.main, 1080.0, 0.0); assertTrue(r.booth.open) }
    @Test fun besideItItCloses() { val r = Room().shown(); r.tap(r.booth.main, 0.0, -700.0); assertFalse(r.booth.open); assertTrue(r.pages.isEmpty()) }
}
