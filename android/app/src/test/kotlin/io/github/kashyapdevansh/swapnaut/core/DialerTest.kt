package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whom to call, with a finger on the made-up screen. */
class DialerTest {
    private val people = List(30) { Person("Person %02d".format(it), "98765432%02d".format(it)) } + Person("Asha", "9812345678", true)
    private inner class Room {
        val log = ArrayList<String>()
        val desk: Desk = Desk(object : Desk.Out {
            override fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long) { log.add("page") }
            override fun back(w: WebWindow) = Unit
            override fun reload(w: WebWindow) = Unit
            override fun closed(w: WebWindow) = Unit
            override fun buzz() = Unit
            override fun open(app: App) = Unit
            override fun full() = Unit
            override fun people() { log.add("people") }
            override fun dial(number: String, name: String?, sim: Int) { log.add("$number $name" + if (sim >= 0) " $sim" else "") }
            override fun type(id: Int, e: Keyboard.Edit, n: Int) { log.add("typed into a page") }
            override fun turned(e: HandPointer.Event, late: Long) = Unit
        }, 0.64, 2.0)
        val d = desk.dial; private val head = Quat.identity(); private val eye = DoubleArray(3); private var t = 1000L
        fun go(ms: Int) { val end = t + ms; while (t < end) { desk.frame(t, head, eye, null, head, t); t += 16 } }
        private fun on(s: WebWindow, x: Double, y: Double): Pair<Double, Double> { val a = x * s.scale / s.far; val at = DoubleArray(3); Quat.rotate(s.turn, sin(a) * s.far, -y * s.scale, -cos(a) * s.far, at); return at[0] / -at[2] to -at[1] / -at[2] }
        fun tap(s: WebWindow, x: Double, y: Double, ms: Int = 60) { val (a, b) = on(s, x, y); desk.finger(HandPointer.Event.DOWN, a, b); go(ms); desk.finger(HandPointer.Event.UP, a, b); go(60) }
        fun pull(x: Double, from: Double, to: Double) { val s = d.sheet; on(s, x, from).let { desk.finger(HandPointer.Event.DOWN, it.first, it.second) }; go(32); for (i in 1..10) { on(s, x, from + (to - from) * i / 10).let { desk.finger(null, it.first, it.second) }; go(16) }; go(300); on(s, x, to).let { desk.finger(HandPointer.Event.UP, it.first, it.second) }; go(900) }
        fun press(k: Dialer.Kind, n: Int = 0, ms: Int = 60) { val c = d.cards.first { it.kind == k && it.n == n }; tap(d.sheet, c.x, c.y, ms) }
        fun row(n: Int) = tap(d.sheet, Dialer.LEFT, Dialer.LIST + (n + 0.5) * Dialer.STEP)
        fun type(s: String) = s.forEach { press(Dialer.Kind.KEY, Dialer.KEYS.indexOf(it)) }
        init { desk.open(1); go(2000); desk.showMenu(); go(800); desk.menu.phone.let { tap(desk.menu.sheet, it.x, it.y) }; go(800)
            d.fill(people, listOf(Recent("+919812345678", null, Recent.Kind.MISSED, 5), Recent("198", null, Recent.Kind.OUT, 9)), false) }
    }

    @Test fun fromTheMenuToACall() {
        val r = Room(); assertTrue(r.d.open); assertFalse(r.desk.menu.open); assertEquals(listOf("people"), r.log); assertNull("nobody is chosen yet", r.d.number)
        r.row(1); assertEquals("known in spite of +91", "Asha", r.d.name); assertEquals("one pinch calls nobody", 1, r.log.size)
        r.press(Dialer.Kind.CALL); assertEquals("+919812345678 Asha", r.log.last()); assertTrue("it says so", r.d.open && r.d.calling && r.d.cards.none { it.kind == Dialer.Kind.CALL }); r.go(800); assertEquals("once", 2, r.log.size)
    }
    @Test fun pullingTheListPicksNobody() {
        val r = Room(); r.press(Dialer.Kind.TAB, 1); assertEquals(31, r.d.rows.size); r.pull(Dialer.LEFT, 300.0, -200.0); assertNull(r.d.phone.picked)
        val s = r.d.scroll.x; assertTrue("$s", s > 4 * Dialer.STEP); assertEquals("whole rows", 0.0, abs(s / Dialer.STEP - Math.round(s / Dialer.STEP)), 0.01)
        val first = Math.round(s / Dialer.STEP).toInt(); r.row(2); assertEquals(r.d.rows[first + 2].person, r.d.phone.picked)
        repeat(12) { r.pull(Dialer.LEFT, 380.0, -170.0) }; assertEquals("the end", 26 * Dialer.STEP, r.d.scroll.x, 1.0); repeat(12) { r.pull(Dialer.LEFT, -170.0, 380.0) }; assertEquals(0.0, r.d.scroll.x, 1.0)
    }
    /** What is typed is called, never somebody who only fits it. */
    @Test fun typingANumber() {
        val r = Room(); r.press(Dialer.Kind.TAB, 2); r.type("987"); assertEquals(2, r.d.hits.size); r.press(Dialer.Kind.CALL); assertEquals("987 null", r.log.last())
        val q = Room(); q.press(Dialer.Kind.TAB, 2); q.type("2742"); assertEquals("Asha", q.d.hits.first().name); q.press(Dialer.Kind.HIT); assertEquals("9812345678", q.d.number)
        q.type("5"); assertEquals("typing goes on", "27425", q.d.number); q.press(Dialer.Kind.DELETE, ms = 2500); assertEquals("", q.d.phone.typed); assertNull(q.d.number)
        q.press(Dialer.Kind.KEY, 10, 800); q.type("91"); assertEquals("held 0 is +", "+91", q.d.phone.typed); q.press(Dialer.Kind.TAB, 0); assertNull("another page: nothing chosen", q.d.number)
    }
    @Test fun besideItClosesAndCallsComeFirst() {
        val r = Room(); r.tap(r.d.sheet, 0.0, 700.0); assertFalse(r.d.open); assertTrue("not into the window behind", "page" !in r.log)
        val q = Room(); q.desk.call.set(Call.State.RINGING, null); q.go(1000); val c = q.desk.call.cards[0]; q.tap(q.desk.call.sheet, c.x, c.y); assertNull("the card above takes the pinch", q.d.phone.picked)
    }
    @Test fun lookingForSomebody() {
        val r = Room(); r.press(Dialer.Kind.SEARCH); r.go(800); assertTrue(r.desk.searching); assertEquals("among all", Dialer.Tab.CONTACTS, r.d.tab)
        val s = r.desk.keys.sheet; assertTrue("below the list", s.goalPitch + Keyboard.HALF_H * s.scale / s.goalFar < r.d.sheet.goalPitch - Dialer.HALF_H * r.d.sheet.pixel + 0.03)
        r.desk.heard("ash"); r.go(100); assertEquals("ash", r.d.query); assertTrue(r.desk.keys.words.isEmpty()); assertEquals(listOf("Asha"), r.d.rows.map { it.person.name }); assertTrue("no page gets it", "typed into a page" !in r.log)
        r.row(0); assertEquals("Asha", r.d.name); r.go(600); assertFalse("the keyboard goes", r.desk.keys.open); assertTrue(r.d.open)
        r.press(Dialer.Kind.CLEAR); assertEquals(31, r.d.rows.size); r.press(Dialer.Kind.TAB, 0); assertEquals("", r.d.query)
        r.d.search("5432 07"); assertEquals(listOf("Person 07"), r.d.rows.map { it.person.name }); r.d.search("zz"); assertTrue(r.d.rows.isEmpty())
    }
    @Test fun twoSims() {
        val r = Room(); r.d.fill(people, listOf(Recent("198", null, Recent.Kind.OUT, 9)), false, listOf("One", "Two")); r.row(0); r.press(Dialer.Kind.CALL, 1); assertEquals("198 null 1", r.log.last())
        r.d.fail(7); assertEquals(7, r.d.message); assertTrue("again", r.d.cards.count { it.kind == Dialer.Kind.CALL } == 2); r.press(Dialer.Kind.CALL, 0); assertEquals("198 null 0", r.log.last()); assertEquals(0, r.d.message)
    }
    @Test fun nothingLiesOnAnother() {
        val r = Room()
        fun check() { val all = r.d.cards; for (a in all) { assertTrue("$a", abs(a.x) + a.halfW <= Dialer.HALF_W && abs(a.y) + a.halfH <= Dialer.HALF_H); for (b in all) if (a != b) assertTrue("$a $b", abs(a.x - b.x) >= a.halfW + b.halfW || abs(a.y - b.y) >= a.halfH + b.halfH) } }
        check(); r.row(0); check(); r.d.fill(people, emptyList(), false, listOf("One", "Two")); r.d.search("a"); r.row(0); check(); r.press(Dialer.Kind.TAB, 2); r.type("987"); check(); r.press(Dialer.Kind.HIT); check()
        assertTrue("the list stays inside", Dialer.LIST + Dialer.ROWS * Dialer.STEP < Dialer.HALF_H); val m = r.desk.menu; for (o in listOf(m.star, m.gear)) assertTrue(abs(o.x - m.phone.x) > o.halfW + m.phone.halfW)
    }
}
