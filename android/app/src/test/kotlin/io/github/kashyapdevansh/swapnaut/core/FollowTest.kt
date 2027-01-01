package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Windows that come along, and what there is to do with a window's website. */
class FollowTest {
    private class Room {
        val log = ArrayList<String>()
        val desk: Desk = Desk(object : Desk.Out {
            override fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long) { log.add(a.name) }
            override fun back(w: WebWindow) = Unit
            override fun reload(w: WebWindow) = Unit
            override fun closed(w: WebWindow) = Unit
            override fun buzz() = Unit
            override fun open(app: App) { log.add("open ${app.id}") }
            override fun full() = Unit
            override fun more(w: WebWindow) { log.add("more ${w.id}") }
            override fun site(i: Panel.Item, id: Int) { log.add("$i $id") }
            override fun answer(yes: Boolean) { log.add("$yes") }
            override fun clear() { log.add("clear") }
            override fun turned(e: HandPointer.Event, late: Long) = Unit
        }, 0.64, 2.0)
        val head = Quat.identity(); private val eye = DoubleArray(3); private var t = 1000L; var yaw = 0.0; var pitch = 0.0
        fun go(ms: Int) { val end = t + ms; while (t < end) { desk.frame(t, head, eye, null, head, t); t += 16 } }
        /** The head turns there in that time. */
        fun look(y: Double, p: Double = 0.0, ms: Int = 600) {
            val y0 = yaw; val p0 = pitch; val n = ms / 16; val a = Quat.identity(); val b = Quat.identity()
            for (i in 1..n) { yaw = y0 + (y - y0) * i / n; pitch = p0 + (p - p0) * i / n; Quat.axis(0.0, 1.0, 0.0, yaw, a); Quat.axis(1.0, 0.0, 0.0, pitch, b); Quat.mul(a, b, head); go(16) }
        }
        fun tap(s: WebWindow, x: Double, y: Double) {
            // Where that is, as the screen in the hand sees it
            val a = x * s.scale / s.far; val at = DoubleArray(3); val back = DoubleArray(3); val undo = DoubleArray(4) { if (it < 3) -head[it] else head[it] }
            Quat.rotate(s.turn, sin(a) * s.far, -y * s.scale, -kotlin.math.cos(a) * s.far, at); Quat.rotate(undo, at[0], at[1], at[2], back)
            val fx = back[0] / -back[2]; val fy = -back[1] / -back[2]
            desk.finger(HandPointer.Event.DOWN, fx, fy); go(60); desk.finger(HandPointer.Event.UP, fx, fy); go(60)
        }
        fun button(w: WebWindow, p: WebWindow.Part) { tap(w, w.buttonX(p).toDouble(), w.buttonY(p).toDouble()); go(700) }
        init { desk.open(1); go(2000) }
    }

    @Test fun aPinnedWindowComesAlong() {
        val r = Room(); val a = r.desk.windows[0]; r.button(a, WebWindow.Part.FOLLOW); assertTrue(a.follow); assertEquals(0.0, a.yaw, 0.01)
        r.look(0.12); r.go(1500); assertEquals("a small turn: it stays", 0.0, a.yaw, 0.01)
        r.look(1.4); r.go(1500); assertEquals(1.4, a.yaw, 0.03); r.look(-2.9, ms = 1500); r.go(1500); assertEquals("the short way round", 0.0, Leash.turn(a.yaw + 2.9), 0.03)
        r.button(a, WebWindow.Part.FOLLOW); assertFalse(a.follow); val y = a.yaw; r.look(0.0, ms = 1500); r.go(1500); assertEquals("now it stays", y, a.yaw, 0.03)
    }

    @Test fun withoutThePinItStays() { val r = Room(); r.look(1.4); r.go(1500); assertEquals(0.0, r.desk.windows[0].yaw, 0.01) }

    @Test fun theOthersStayWhereTheyAre() {
        val r = Room(); val a = r.desk.windows[0]; val b = r.desk.open(2); r.go(1500); r.desk.open(3); r.go(1500); val was = b.yaw
        assertTrue(abs(a.yaw) > 0.3); r.button(a, WebWindow.Part.FOLLOW); assertTrue(a.follow); val aside = a.yaw; assertEquals("where it was", aside, a.yaw, 0.02)
        r.look(1.5); r.go(1500); assertEquals(was, b.yaw, 0.02); assertEquals("beside you, as before", 1.5 + aside, a.yaw, 0.05); assertEquals("no nearer than before", b.far, a.far, 0.01)
        r.look(0.0); r.go(1500); assertEquals(aside, a.yaw, 0.05)
    }

    @Test fun aNewWindowDoesntHideBehindIt() {
        val r = Room(); val a = r.desk.windows[0]; r.button(a, WebWindow.Part.FOLLOW); r.look(1.2); r.go(1500); val b = r.desk.open(2); r.go(1500)
        assertEquals(1.2, b.yaw, 0.03); assertTrue("aside", abs(Leash.turn(a.yaw - b.yaw)) > 0.5); assertTrue(a.follow)
        r.desk.toFront(); r.go(1000); assertEquals(1.2, b.yaw, 0.03)
    }

    @Test fun allOfThemFollowIfWished() {
        val r = Room(); r.desk.set(Settings().with(Choice.FOLLOW, 1)); val b = r.desk.open(2); r.go(1500); val a = r.desk.windows.first { it.id == 1 }
        r.look(a.yaw); r.go(1500); assertEquals("you can look at each of them", 0.0, b.yaw, 0.01)
        r.look(2.5, ms = 1500); r.go(1500); assertEquals("past the last one: they come", 2.5, b.yaw, 0.05); val apart = Leash.turn(a.yaw - b.yaw); assertTrue(abs(apart) > 0.5)
        r.look(2.5, -0.9); r.go(1500); assertTrue("down too", b.pitch < -0.7)
    }

    @Test fun itIsKeptForTheNextTime() {
        val r = Room(); r.button(r.desk.windows[0], WebWindow.Part.FOLLOW); r.desk.open(2); r.go(1000); val p = r.desk.places(); assertEquals(listOf(true, false), p.sortedBy { it.id }.map { it.follow })
        val n = Room(); n.desk.close(n.desk.front!!); n.go(1000); p.asReversed().forEach { n.desk.open(it.id, it) }; n.go(1500); assertTrue(n.desk.windows.first { it.id == 1 }.follow)
        n.look(1.5); n.go(1500); assertTrue(abs(Leash.turn(n.desk.windows.first { it.id == 1 }.yaw)) > 0.7); assertEquals(0.0, n.desk.windows.first { it.id == 2 }.yaw, 0.02)
    }

    @Test fun moreAboutAWebsite() {
        val r = Room(); r.button(r.desk.windows[0], WebWindow.Part.MORE); assertEquals(listOf("more 1"), r.log); r.log.clear()
        val p = r.desk.panel; fun card(i: Panel.Item) = p.cards.first { it.item == i }
        r.desk.showSite(Panel.Site(1, "bbc.com", kept = false, full = false, desktop = false)); r.go(700); r.tap(p.sheet, card(Panel.Item.KEEP).x, card(Panel.Item.KEEP).y); r.tap(p.sheet, card(Panel.Item.DESKTOP).x, card(Panel.Item.DESKTOP).y)
        assertEquals(listOf("KEEP 1", "DESKTOP 1"), r.log); assertTrue(p.open); r.tap(p.sheet, card(Panel.Item.BACK).x, card(Panel.Item.BACK).y); assertFalse("back to the window", p.open)
        r.desk.ask("bbc.com wants to save a file", "a.pdf"); r.go(700); r.log.clear(); r.tap(p.sheet, card(Panel.Item.NO).x, card(Panel.Item.NO).y); assertEquals(listOf("false"), r.log); assertFalse(p.open)
    }

    @Test fun clearingTakesTwoPinches() {
        val r = Room(); r.desk.showPanel(); r.go(700); val p = r.desk.panel; val c = p.cards.first { it.page == Panel.Page.PRIVACY }; r.tap(p.sheet, c.x, c.y); val k = p.cards.first { it.item == Panel.Item.CLEAR }
        r.tap(p.sheet, k.x, k.y); assertTrue(r.log.isEmpty()); r.go(6000); r.tap(p.sheet, k.x, k.y); assertTrue("too late: asked again", r.log.isEmpty()); r.tap(p.sheet, k.x, k.y); assertEquals(listOf("clear"), r.log)
        r.tap(p.sheet, k.x, k.y); assertEquals("once", 1, r.log.size)
    }

    @Test fun yourOwnWebsites() {
        val r = Room(); val m = r.desk.menu; m.sites = (1..12).map { App.own("site $it", "https://a$it.com") }; r.desk.showMenu(); r.go(700); assertEquals(App.ALL.size - 1, m.cards.size)
        r.tap(m.sheet, m.star.x, m.star.y); assertTrue(m.open && m.own); assertEquals(12, m.cards.size)
        assertEquals(1, m.pages); assertEquals(0, m.page)
        for (a in m.cards.filter { it.page == 0 }) { assertTrue(abs(a.x) + a.halfW <= Menu.LEFT + 1e-6 && a.y + a.halfH < Menu.PILL_Y - Menu.PILL_H); for (b in m.cards.filter { it.page == 0 }) if (a !== b) assertTrue(maxOf(abs(a.x - b.x) - a.halfW - b.halfW, abs(a.y - b.y) - a.halfH - b.halfH) >= 20) }
        r.tap(m.sheet, m.cards[4].x, m.cards[4].y); assertEquals(listOf("open own:https://a5.com"), r.log); assertFalse(m.open); r.desk.showMenu(); assertFalse("the apps first", m.own)
    }

    @Test fun addressesAsPeopleTypeThem() {
        assertEquals("https://bbc.com", App.address(" bbc.com ")); assertEquals("https://www.bbc.com/News?a=B", App.address("http://WWW.bbc.com/News?a=B")); assertEquals("https://a-b.co.in:8443/x", App.address("https://a-b.co.in:8443/x"))
        for (no in listOf("", "bbc", "hello world.com", "javascript:alert(1)", "file:///sdcard", "https://", "a..com", "user@bbc.com", "-a.com")) assertNull(no, App.address(no))
    }
}
