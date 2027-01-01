package io.github.kashyapdevansh.swapnaut.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CinemaTest {
    private class Room {
        val told = ArrayList<String>(); val opened = ArrayList<String>(); val touched = ArrayList<Pair<Double, Double>>()
        val desk = Desk(object : Desk.Out {
            override fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long) { if (a == PageTouch.Action.DOWN) { told.add("page ${w.id}"); touched.add(u to v) } }
            override fun back(w: WebWindow) = Unit
            override fun reload(w: WebWindow) = Unit
            override fun closed(w: WebWindow) { told.add("closed ${w.id}") }
            override fun open(app: App) { opened.add(app.id) }
            override fun full() = Unit
            override fun buzz() = Unit
            override fun hold(id: Int, on: Boolean) { told.add(if (on) "waits $id" else "goes on $id") }
            override fun stir(id: Int, on: Boolean) { told.add(if (on) "buttons" else "no buttons") }
            override fun turned(e: HandPointer.Event, late: Long) = Unit
            override fun cinema(on: Boolean, opening: Boolean) { told.add(if (!on) "over" else if (opening) "opening" else "at once") }
        }, 0.64, 2.0)
        val head = Quat.identity(); private val eye = DoubleArray(3); var t = 1000L
        fun go(ms: Int) = repeat(ms / 16) { desk.frame(t, head, eye, null, head, t); t += 16 }
        fun sign(look: String) { repeat(60) { i -> desk.frame(t, head, eye, if (i % 2 == 0) Fake.look(t, look) else null, head, t); t += 16 }; go(1500) }
        fun tap(x: Double, y: Double) { desk.finger(HandPointer.Event.DOWN, x, y); go(64); desk.finger(HandPointer.Event.UP, x, y); go(100) }
    }

    @Test fun theOpening() {
        val r = Room(); r.desk.open(1); r.go(2000); val w = r.desk.front!!; val c = r.desk.cinema; val far = w.far; val scale = w.scale; val yaw = w.yaw; val pitch = w.pitch
        r.desk.toggleCinema(); assertEquals(listOf("opening"), r.told); r.go(400); assertTrue("the room goes", c.dark in 0.1..0.9); assertTrue("the window closes to a line", c.high < 0.3); assertFalse(w.seated)
        r.go(800); assertEquals(1.0, c.dark, 1e-9); assertTrue(w.seated); assertEquals("nothing on the screen yet", 0.0, c.shown, 1e-9)
        val front = c.front(0); assertTrue(c.strength(0) > 0.5); r.go(400); assertTrue("the wave runs on", c.front(0) > front + 3); assertEquals("the next isn't there yet", 0.0, c.strength(1), 1e-9)
        r.go(2250); assertTrue("a moment of nothing", (0..4).all { c.strength(it) == 0.0 } && c.shown == 0.0)
        r.go(500); assertTrue("it bursts open", c.open in 0.1..0.99 && c.flash > 1.5 && c.reach > 1)
        r.go(5000); assertEquals(1.0, c.open, 1e-9); assertEquals(1.0, c.wide, 1e-9); assertEquals(Cinema.GLOW, c.lamps, 1e-9); assertEquals(1.0, c.flash, 0.01); assertEquals(Hall.BLACK.far, w.far, 1e-9); assertEquals(Hall.BLACK.wide, w.scale * WebWindow.W, 1e-9)
        r.desk.toggleCinema(); r.go(1500); assertFalse(c.on); assertEquals("over", r.told.last()); assertFalse(w.seated)
        assertEquals("as it was", far, w.far, 1e-6); assertEquals(scale, w.scale, 1e-9); assertEquals(yaw, w.yaw, 1e-3); assertEquals(pitch, w.pitch, 1e-3)
    }
    @Test fun theLineOfLight() {
        val r = Room(); r.desk.set(Settings(hall = 1)); r.desk.open(1); r.go(2000); val c = r.desk.cinema; r.desk.toggleCinema(); var t = 0
        assertTrue("chosen before: at once in it, never through the black hall", c.hall === Hall.RED && !c.moving); assertEquals("one opening, its own", listOf("opening"), r.told)
        fun at(ms: Long) { r.go((ms - t).toInt()); t += ((ms - t) / 16 * 16).toInt() }
        at(2500); assertTrue("all lamps", c.level > 0.99 && c.lamps > 0.75); assertEquals(0.0, c.shown, 1e-9); assertTrue((0..4).all { c.strength(it) == 0.0 })
        // every fall is a step: hardly anything between them, and each darker than before
        var was = c.level; for (f in Cinema.FALLS) { at(f - 20); assertTrue("$f still", was - c.level < 0.03); val b = c.level; at(f + 500); assertTrue("$f falls", c.level < b * 0.86); was = c.level }
        at(Cinema.LINE - 50); assertEquals("dark", 0.0, c.lamps, 0.01); assertEquals(0.0, c.shown, 1e-9)
        at(Cinema.OPENS - 100); assertTrue("a warm line, nearly as wide as the screen", c.shown > 0.99 && c.wide > 0.7 && c.open < 0.01 && c.warmth > 0.99); val little = c.cast
        at(Cinema.OPENS + 2000); assertTrue(c.open in 0.05..0.5 && c.warmth < 0.01 && c.cast > little); assertFalse(c.calm)
        // nowhere a jump: no flash
        var last = c.cast; while (t < Cinema.HIT + 300) { r.go(16); t += 16; assertTrue(c.cast - last in -1e-9..0.03); last = c.cast }
        assertEquals(1.0, c.open, 1e-9); r.go(3000); assertTrue(c.calm); assertEquals(Cinema.GLOW, c.lamps, 1e-6); assertEquals(1.0, c.cast, 1e-9); assertEquals(Hall.RED.far, c.film!!.far, 1e-9)
    }
    @Test fun theRise() {
        val r = Room(); r.desk.set(Settings(hall = 2)); r.desk.open(1); r.go(2000); val c = r.desk.cinema; r.desk.toggleCinema(); var t = 0; assertTrue(c.hall === Hall.GIANT)
        fun at(ms: Long) { r.go((ms - t).toInt()); t += ((ms - t) / 16 * 16).toInt() }
        at(2500); assertTrue("all its lamps", c.lamps > 0.75 && (0..7).all { c.top(it) > 1.5 }); assertEquals(0.0, c.shown, 1e-9)
        at(Cinema.UPS[0] - 50); assertEquals("dark at one stroke", 0.0, (0..7).maxOf { c.top(it) } * c.lamps, 1e-6)
        // from behind you to the front, each pair after the one before
        for (i in 1..7) { at(Cinema.UPS[i] + 300); assertTrue("pair $i climbs", c.top(i) in 0.1..1.03); if (i < 7) assertTrue(c.top(i) >= c.top(i + 1)); for (j in i + 1..7) if (Cinema.UPS[j] > t) assertEquals(0.0, c.top(j), 1e-9) }
        at(Cinema.SINKS - 50); assertTrue("all of them, and the lamps above", (0..7).all { c.top(it) > 1.5 }); assertEquals(0.0, c.shown, 1e-9)
        at(Cinema.SINKS + 1300); assertTrue("all sunk", (0..7).all { c.top(it) < 0.01 }); at(Cinema.RISES - 50); assertEquals(0.0, c.lamps, 1e-9)
        at(Cinema.RISES + 1500); assertTrue(c.open in 0.05..0.6 && c.wide == 1.0); assertEquals("it stands on the floor", 1.0, c.open + c.low, 1e-9)
        var last = c.cast; while (t < Cinema.RISEN + 300) { r.go(16); t += 16; assertTrue(c.cast - last in -1e-9..0.03); last = c.cast }
        assertEquals(1.0, c.open, 1e-9); assertEquals(0.0, c.low, 1e-9); r.go(3000); assertTrue(c.calm); assertEquals(Cinema.GLOW, c.lamps, 1e-6); assertEquals(24.5, c.film!!.scale * WebWindow.W, 1e-9)
    }
    @Test fun theGathering() {
        val r = Room(); r.desk.set(Settings(hall = 3)); r.desk.open(1); r.go(2000); val c = r.desk.cinema; assertTrue(c.gathering < 0); r.desk.toggleCinema(); var t = 0; assertTrue(c.hall === Hall.BIGGEST); val p = DoubleArray(3)
        fun at(ms: Long) { r.go((ms - t).toInt()); t += ((ms - t) / 16 * 16).toInt() }
        at(Cinema.SPARK - 30); assertTrue(c.gathering < 0); assertEquals(0.0, c.spark(p), 1e-9)
        // five times past your face, faster each time (the sound's whooshes), round you
        at(Cinema.SPARK + 60); val near = ArrayList<Long>(); var a = 9.0; var b = 9.0; while (t < Cinema.HOLDS - 300) { r.go(16); t += 16; c.spark(p); val d = p[2]; if (t < Cinema.HOLDS - 950) assertEquals("always round you", 2.8, kotlin.math.hypot(p[0], p[2] + 2.3), 1e-6); if (b < a && b < d && b < -2.3) near.add(t - 16L); a = b; b = d }
        assertEquals("$near", 5, near.size.coerceAtMost(5)); for (i in 2 until near.size) assertTrue("$near", near[i] - near[i - 1] < near[i - 1] - near[i - 2])
        at(Cinema.HOLDS + 20); assertEquals("dark", 0.0, c.lamps, 0.01); c.spark(p); assertEquals("and stops before you", -2.3, p[2], 0.02); assertEquals(0.1, p[1], 0.02); assertEquals(0.0, c.swarm, 1e-9)
        at(Cinema.BURSTS + 250); assertTrue("it bursts, not too bright", c.swarm in 0.3..0.67); at(Cinema.RUSH); assertTrue(c.piecing); assertEquals(0.0, c.shown, 1e-9); assertEquals(0.0, c.cast, 1e-9); assertFalse(c.calm)
        // the film's light grows with every piece, and once a little more as it's whole: never a hard flash
        var last = c.cast; var most = 0.0; while (t < Cinema.GROWN + 1600) { r.go(16); t += 16; assertTrue("$t ${c.cast - last}", c.cast - last in -0.02..0.15); last = c.cast; most = maxOf(most, last) }
        assertTrue("$most", most in 1.4..1.71); assertFalse("the film alone now", c.piecing); assertEquals(1.0, c.shown, 1e-9); assertTrue("embers still", c.gathering > 0 && c.calm)
        r.go(3500); assertTrue(c.gathering < 0); assertEquals(1.0, c.cast, 0.01); assertEquals(0.0, c.swarm + c.spark(p), 1e-9); assertEquals(Cinema.GLOW, c.lamps, 1e-6); assertEquals(52.0, c.film!!.scale * WebWindow.W, 1e-9)
    }
    @Test fun withoutTheOpening() {
        val r = Room(); r.desk.set(Settings().with(Choice.OPENING, 0)); r.desk.open(1); r.go(2000); r.desk.toggleCinema(); assertEquals(listOf("at once"), r.told); r.go(1600)
        val c = r.desk.cinema; assertEquals(1.0, c.shown, 1e-9); assertEquals(1.0, c.open, 1e-9); assertEquals(Cinema.GLOW, c.lamps, 1e-9)
    }
    @Test fun theFilmCanBeTouchedAndTheOthersAreAway() {
        val r = Room(); r.desk.open(1); r.go(1500); r.desk.open(2); r.go(1500); r.desk.toggleCinema(); r.go(7000); assertEquals(2, r.desk.cinema.film!!.id)
        r.tap(0.0, 0.0); assertEquals("page 2", r.told.last()); val (u, v) = r.touched.last(); assertEquals(WebWindow.W / 2.0, u, 5.0); assertEquals(WebWindow.H / 2.0, v, 5.0)
        // Left of the screen window 1 would be; below it the handle
        val n = r.told.size; r.tap(-0.95, 0.0); r.tap(0.0, 0.42); r.tap(0.0, 0.5); assertEquals(n, r.told.size); assertTrue(r.desk.cinema.film!!.seated)
    }
    @Test fun aNewWindowEndsIt() {
        val r = Room(); r.desk.open(1); r.go(1500); r.desk.toggleCinema(); r.go(7000); r.desk.open(2); r.go(1500); assertFalse(r.desk.cinema.on); assertEquals(2, r.desk.front!!.id); assertFalse(r.desk.windows.any { it.seated })
    }
    @Test fun closingTheFilmEndsIt() {
        val r = Room(); val w = r.desk.open(1); r.go(1500); r.desk.toggleCinema(); r.go(3000); r.desk.close(w); r.go(3000)
        assertFalse(r.desk.cinema.on); assertNull(r.desk.front); assertTrue("closed 1" in r.told); assertTrue("over" in r.told)
    }
    @Test fun aFilmOfYourOwnWaitsForTheOpening() {
        val r = Room(); val w = r.desk.open(1); r.desk.open(2); r.go(1500); assertFalse(r.desk.cinema.begins); r.desk.cinemaWith(1); assertSame(w, r.desk.cinema.film); r.go(2500); assertFalse("the lights and the sound first", r.desk.cinema.begins)
        r.go(9000); assertTrue(r.desk.cinema.begins); r.desk.toggleCinema(); assertFalse(r.desk.cinema.begins)
    }
    @Test fun twoFingersShowYourRoom() {
        val r = Room(); r.desk.open(1); r.go(1500); r.desk.toggleCinema(); r.go(12_000); r.told.clear(); r.sign("two"); assertTrue("still in the cinema", r.desk.cinema.on && r.desk.peeking); assertEquals(1.0, r.desk.peek.x, .01); assertEquals(listOf("waits 1"), r.told)
        r.tap(0.0, 0.0); assertEquals("nothing there to touch", listOf("waits 1"), r.told); r.sign("two"); assertFalse(r.desk.peeking); assertEquals(0.0, r.desk.peek.x, .01); assertEquals(listOf("waits 1", "goes on 1"), r.told)
        r.sign("two"); r.desk.toggleCinema(); r.go(3000); assertFalse("out of the cinema it's over", r.desk.peeking || r.desk.cinema.on || r.desk.hidden)
    }
    @Test fun aVideoAllRoundYou() {
        val r = Room(); r.desk.open(1); val w = r.desk.open(2); r.go(1500); Quat.axis(0.0, 1.0, 0.0, .5, r.head); r.desk.reel(2, Cut(Cut.Shape.ROUND)); r.go(2000); val d = r.desk; assertTrue(d.around); assertEquals(1.0, d.reel!!.show.x, .01); val v = DoubleArray(3); Quat.rotate(d.reel!!.turn, 0.0, 0.0, -1.0, v); assertEquals("its middle is where you looked", -kotlin.math.sin(.5), v[0], .01)
        assertEquals(0.0, w.bare.to, 0.0); d.controls(2, false); r.told.clear(); Quat.axis(0.0, 1.0, 0.0, 2.0, r.head); r.go(100); r.tap(0.0, 0.0); assertEquals("a pinch anywhere: the buttons, before you", listOf("buttons"), r.told); assertEquals(2.0, w.yaw, .01); assertTrue(d.reel!!.controls)
        r.told.clear(); r.tap(0.0, 0.05); assertTrue("then it's an ordinary page", "page 2" in r.told); Quat.axis(0.0, 1.0, 0.0, 3.0, r.head); r.go(100); r.told.clear(); r.tap(0.0, 0.0); assertEquals("beside it: away", listOf("no buttons"), r.told)
        r.told.clear(); r.sign("two"); assertTrue(d.peeking && !d.hidden); assertEquals(listOf("waits 2"), r.told); r.sign("two"); assertFalse(d.peeking); d.toFront(); r.go(100); Quat.rotate(d.reel!!.turn, 0.0, 0.0, -1.0, v); assertEquals(-kotlin.math.sin(3.0), v[0], .01)
        d.reel(2, null); assertFalse(d.around); r.go(2500); assertNull(d.reel); d.reel(1, Cut(eyes = Cut.Eyes.SIDE)); assertFalse("a 3D film stays on its screen", d.around); d.reel(1, null); assertNull(d.reel)
    }
    @Test fun withNothingOpenYouTubeComes() {
        val r = Room(); r.go(1500); r.desk.toggleCinema(); assertEquals(listOf(App.YOUTUBE), r.opened); assertFalse(r.desk.cinema.on)
        val w = r.desk.open(1, null, App.YOUTUBE); r.go(100); assertSame(w, r.desk.cinema.film); r.go(5000); assertTrue(w.seated)
    }
    @Test fun itTurnsToWhereYouLook() {
        val r = Room(); r.desk.open(1); r.go(1500); r.desk.toggleCinema(); r.go(7000); Quat.axis(0.0, 1.0, 0.0, 1.0, r.head); r.go(500); val w = r.desk.front!!; assertEquals("it stays", 0.0, w.yaw, 0.01)
        r.desk.toFront(); r.go(100); assertEquals(1.0, w.yaw, 0.01); assertEquals(0.0, w.pitch, 1e-9)
        Quat.axis(1.0, 0.0, 0.0, 0.8, r.head); r.desk.toFront(); r.go(100); assertEquals("lying down", 0.8, w.pitch, 0.01)
    }
    @Test fun theMenuHasIt() {
        val r = Room(); r.desk.open(1); r.go(1500); val m = r.desk.menu; assertSame(m.film, m.find(m.film.x, m.film.y)); assertTrue(m.film.x - m.film.halfW > -Menu.LEFT)
    }

    /** In the cinema the sign for walking shows your room too, and the film waits; the same again: back in your seat. */
    @Test fun walkingOutOfTheCinema() {
        val r = Room(); r.desk.open(1); r.go(1500); r.desk.toggleCinema(); r.go(12_000); r.told.clear(); r.sign("horns"); r.go(600)
        assertTrue(r.desk.cinema.on && r.desk.peeking && r.desk.walking); assertEquals(1, r.desk.room); assertEquals(listOf("waits 1"), r.told)
        r.sign("horns"); r.go(600); assertTrue(r.desk.cinema.on); assertFalse(r.desk.peeking || r.desk.walking)
        r.sign("horns"); r.sign("two"); r.go(600); assertFalse("two fingers: back as well", r.desk.peeking || r.desk.walking)
    }
}
