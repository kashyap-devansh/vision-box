package io.github.kashyapdevansh.swapnaut.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Someone's very first minute. */
class WelcomeTest {
    private class Person {
        val sounds = ArrayList<Welcome.Sound>(); var films = 0; var done = 0; var buzzes = 0; var t = 1000L; val q = Quat.identity(); private val eye = DoubleArray(3)
        val desk: Desk = Desk(object : Desk.Out {
            override fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long) = Unit
            override fun back(w: WebWindow) = Unit
            override fun reload(w: WebWindow) = Unit
            override fun closed(w: WebWindow) = Unit
            override fun buzz() = Unit
            override fun open(app: App) = Unit
            override fun full() = Unit
            override fun turned(e: HandPointer.Event, late: Long) = Unit
        }, 0.64, 2.0)
        val w: Welcome = Welcome(desk, 0.64, 2.0, object : Welcome.Out {
            override fun films() { films++; desk.open(0); for (i in 1..2) desk.open(-i, Desk.Place(-i, 2.0, 1.0)) }
            override fun sound(s: Welcome.Sound) { sounds += s }
            override fun buzz(strong: Boolean) { buzzes++ }
            override fun done() { done++ }
        })
        /** ms of it; pose null: no hand. */
        fun go(ms: Int, pose: String? = null, x: (Int) -> Double = { 0.0 }, y: Double = 0.0, until: () -> Boolean = { false }) {
            var i = 0
            while (i * 33 < ms && !until()) {
                val l = pose?.let { Fake.look(t - 50, it, x(i), y) }
                desk.frame(t, q, eye, l, q, t - 40); w.frame(t, q); t += 16; desk.frame(t, q, eye, null, q, t - 40); w.frame(t, q); t += 17; i++
            }
        }
        fun until(s: Welcome.Step, ms: Int, pose: String? = null) { go(ms, pose) { w.step == s }; assertEquals(s, w.step) }
        private fun go(ms: Int, pose: String?, u: () -> Boolean) = go(ms, pose, { 0.0 }, 0.0, u)
    }

    @Test fun theGlobeBecomesWindows() {
        val p = Person(); p.go(5200); assertEquals(Welcome.Say.LOGO, p.w.words); assertTrue("dark", p.w.dark.x > 0.99); p.until(Welcome.Step.GLOBE, 7000); p.go(4000)
        val g = p.w.globe; fun off(i: Int) = kotlin.math.sqrt((0..2).sumOf { val d = g.at[i * 3 + it] - g.middle[it]; d * d })
        for (i in 0 until Globe.N) { assertEquals("a globe", 0.6 * 0.64, off(i), 0.01); assertTrue(g.show[i] > 0.99) }
        fun far(i: Int) = (0..2).sumOf { g.at[i * 3 + it] * g.at[i * 3 + it] }
        for (i in 1 until Globe.N) assertTrue("far ones first", far(g.order[i - 1]) >= far(g.order[i]))
        p.until(Welcome.Step.OPEN, 3000); assertEquals(3, p.desk.windows.size); for (i in 0..2) assertEquals("not yet", 0.0, p.w.reveal(-i), 0.0)
        // Never two pictures of different size at once
        var n = 0; while (p.w.reveal(-2) < 1.0 && n++ < 200) { p.go(16); for (c in 0..2) if (p.w.reveal(-c) > 0.02) { val w = p.desk.windows.first { it.id == -c }; assertEquals("window $c", w.far * kotlin.math.tan(w.scale * WebWindow.W / 2 / w.far), g.halfW[g.chosen[c]], 0.02) } }
        assertTrue("they come", n in 20..199)
        // Where a screen turns into its window, both are at one place, as large, turned alike
        for (c in 0..2) {
            val w = p.desk.windows.first { it.id == -c }; val i = g.chosen[c]; if (c == 0) { for (k in 0..2) assertEquals(w.middle[k], g.at[i * 3 + k], 0.03); assertEquals(w.far * kotlin.math.tan(w.scale * WebWindow.W / 2 / w.far), g.halfW[i], 0.01); assertTrue(Quat.angle(w.turn, g.turn[i]) < 0.02) }
        }
        p.go(1500); for (i in 0..2) assertEquals(1.0, p.w.reveal(-i), 0.0); assertEquals("nothing is asked yet", null, p.w.words); assertEquals(1, p.films)
    }

    @Test fun thenTheLesson() {
        val p = Person(); p.until(Welcome.Step.HAND, 24_000); p.go(2000); assertEquals(Welcome.Say.HAND, p.w.words); p.until(Welcome.Step.GRAB, 2000, "open"); p.go(1500, "open"); assertFalse("an open palm opens no menu yet", p.desk.menu.open)
        p.until(Welcome.Step.APPS, 17_000); p.go(1500, "open"); assertTrue(p.desk.menu.open)
        p.until(Welcome.Step.FIST, 4500); p.go(700, "point"); assertEquals(Welcome.Say.FIST, p.w.words); assertTrue(p.desk.menu.open)
        p.until(Welcome.Step.TWO, 3000, "fist"); assertFalse(p.desk.menu.open); p.go(900, "point"); assertEquals(Welcome.Say.TWO, p.w.words)
        p.go(2500, "two"); assertTrue(p.desk.hidden); p.go(900, "point"); assertEquals(Welcome.Say.TWO_BACK, p.w.words); p.until(Welcome.Step.CROSS, 3000, "two"); assertFalse(p.desk.hidden)
        p.go(900, "point"); assertEquals(Welcome.Say.CROSS, p.w.words); assertEquals(3, p.desk.windows.size)
        p.until(Welcome.Step.NAME, 3000, "crossed"); assertTrue(p.desk.windows.isEmpty()); assertEquals("dark all through the lesson", Welcome.DULL, p.w.dark.x, 0.02); assertFalse(p.desk.menu.open); p.until(Welcome.Step.DONE, 9500); p.go(4000)
        assertTrue(p.w.over); assertEquals(1, p.done); assertEquals(Desk.Allow.ALL, p.desk.allow); assertTrue("and now: choose", p.desk.menu.open)
        assertEquals(listOf(Welcome.Sound.BOOT, Welcome.Sound.COME, Welcome.Sound.OPEN, Welcome.Sound.LAND, Welcome.Sound.TICK, Welcome.Sound.APPS, Welcome.Sound.TICK, Welcome.Sound.TICK, Welcome.Sound.NAME), p.sounds); assertEquals(2, p.buzzes)
    }

    @Test fun movingTheWindowGoesOn() {
        val p = Person(); p.until(Welcome.Step.HAND, 24_000); p.until(Welcome.Step.GRAB, 2000, "point")
        // By its bar, below the page. (Fake's hand is given by its wrist: the finger points 8 cm above and 3 cm beside it)
        val w = p.desk.windows.first { it.id == 0 }; val y = kotlin.math.tan(w.pixel * WebWindow.BAR_Y - w.pixel * WebWindow.H / 2 - w.pitch) * 0.45 + 0.077
        p.go(600, "point", { 0.034 }, y); assertEquals(WebWindow.Part.BAR, p.desk.over); p.go(300, "pinch", { 0.034 }, y); assertTrue(p.desk.carrying)
        p.go(1000, "pinch", { 0.034 + it * 0.003 }, y); p.go(400, "point", { 0.124 }, y); p.until(Welcome.Step.APPS, 2000)
    }

    @Test fun aPhoneLyingFlatIsPickedUpFirst() {
        val p = Person(); Quat.axis(1.0, 0.0, 0.0, -1.4, p.q); p.go(12_500); assertEquals(Welcome.Step.QUIET, p.w.step); assertEquals(Welcome.Say.UP, p.w.words)
        Quat.axis(1.0, 0.0, 0.0, -0.1, p.q); p.until(Welcome.Step.GLOBE, 1500); p.go(1000); assertEquals(null, p.w.words)
    }

    @Test fun withoutAnyHandTheButtonIsEnough() {
        val p = Person(); p.until(Welcome.Step.HAND, 24_000); p.go(9000); assertEquals(Welcome.Step.HAND, p.w.step); assertEquals(Welcome.Say.HAND_HELP, p.w.words)
        repeat(16) { p.w.next(); p.go(3000) }; assertEquals(1, p.done); assertEquals(1, p.films)
    }

    @Test fun whoDoesNothingGetsThroughToo() {
        val p = Person(); p.until(Welcome.Step.APPS, 75_000); p.until(Welcome.Step.FIST, 20_000); p.until(Welcome.Step.TWO, 15_000); p.until(Welcome.Step.CROSS, 23_000); p.until(Welcome.Step.NAME, 15_000); p.go(14_000)
        assertEquals(1, p.done); assertFalse(p.desk.hidden); assertEquals(3, p.desk.windows.size)
    }
}
