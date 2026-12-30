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
            override fun turned(e: HandPointer.Event, late: Long) = Unit
            override fun cinema(on: Boolean, opening: Boolean) { told.add(if (!on) "over" else if (opening) "opening" else "at once") }
        }, 0.64, 2.0)
        val head = Quat.identity(); private val eye = DoubleArray(3); var t = 1000L
        fun go(ms: Int) = repeat(ms / 16) { desk.frame(t, head, eye, null, head, t); t += 16 }
        fun tap(x: Double, y: Double) { desk.finger(HandPointer.Event.DOWN, x, y); go(64); desk.finger(HandPointer.Event.UP, x, y); go(100) }
    }

    @Test fun theOpening() {
        val r = Room(); r.desk.open(1); r.go(2000); val w = r.desk.front!!; val c = r.desk.cinema; val far = w.far; val scale = w.scale; val yaw = w.yaw; val pitch = w.pitch
        r.desk.toggleCinema(); assertEquals(listOf("opening"), r.told); r.go(400); assertTrue("the room goes", c.dark in 0.1..0.9); assertTrue("the window closes to a line", c.high < 0.3); assertFalse(w.seated)
        r.go(800); assertEquals(1.0, c.dark, 1e-9); assertTrue(w.seated); assertEquals("nothing on the screen yet", 0.0, c.shown, 1e-9)
        val front = c.front(0); assertTrue(c.strength(0) > 0.5); r.go(400); assertTrue("the wave runs on", c.front(0) > front + 3); assertEquals("the next isn't there yet", 0.0, c.strength(1), 1e-9)
        r.go(2250); assertTrue("a moment of nothing", (0..4).all { c.strength(it) == 0.0 } && c.shown == 0.0)
        r.go(500); assertTrue("it bursts open", c.open in 0.1..0.99 && c.flash > 1.5 && c.reach > 1)
        r.go(5000); assertEquals(1.0, c.open, 1e-9); assertEquals(1.0, c.wide, 1e-9); assertEquals(Cinema.GLOW, c.lamps, 1e-9); assertEquals(1.0, c.flash, 0.01); assertEquals(Cinema.FAR, w.far, 1e-9); assertEquals(Cinema.WIDE, w.scale * WebWindow.W, 1e-9)
        r.desk.toggleCinema(); r.go(1500); assertFalse(c.on); assertEquals("over", r.told.last()); assertFalse(w.seated)
        assertEquals("as it was", far, w.far, 1e-6); assertEquals(scale, w.scale, 1e-9); assertEquals(yaw, w.yaw, 1e-3); assertEquals(pitch, w.pitch, 1e-3)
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
}
