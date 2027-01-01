package io.github.kashyapdevansh.swapnaut.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.cos

class PanelTest {
    private class Room {
        val told = ArrayList<Settings>(); val answers = ArrayList<Boolean>(); val again = ArrayList<Panel.Item>(); var rests = 0; var opened = 0; val volumes = ArrayList<Double>(); var dones = 0
        val desk = Desk(object : Desk.Out {
            override fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long) { throw AssertionError("a page behind it was touched") }
            override fun back(w: WebWindow) = Unit
            override fun reload(w: WebWindow) = Unit
            override fun closed(w: WebWindow) = Unit
            override fun open(app: App) { opened++ }
            override fun full() = Unit
            override fun buzz() = Unit
            override fun turned(e: HandPointer.Event, late: Long) = Unit
            override fun changed(s: Settings) { told.add(s) }
            override fun again(i: Panel.Item) { again.add(i) }
            override fun rest() { rests++ }
            override fun answer(yes: Boolean) { answers.add(yes) }
            override fun volume(v: Double, done: Boolean) { volumes.add(v); if (done) dones++ }
        }, 0.64, 2.0).also { it.open(1) }
        val head = Quat.identity(); private val eye = DoubleArray(3); var t = 1000L
        fun go(ms: Int) = repeat(ms / 16) { desk.frame(t, head, eye, null, head, t); t += 16 }
        /** A finger at a place on the sheet, in its pixels from the middle. */
        fun touch(w: WebWindow, e: HandPointer.Event?, x: Double, y: Double) {
            val a = x * w.scale / w.far; desk.finger(e, sin(a) / cos(a), (y * w.scale / w.far - w.pitch) / cos(a)); go(32)
        }
        fun tap(w: WebWindow, x: Double, y: Double) { touch(w, HandPointer.Event.DOWN, x, y); go(64); touch(w, HandPointer.Event.UP, x, y); go(100) }
        fun tap(c: Panel.Card) = tap(desk.panel.sheet, c.x, c.y)
        fun card(c: Choice) = desk.panel.cards.first { it.choice == c }
        fun card(i: Panel.Item) = desk.panel.cards.first { it.item == i }
        init { go(2000) }
    }

    @Test fun theGearOpensThem() {
        val r = Room(); r.desk.showMenu(); r.go(600); val g = r.desk.menu.gear; r.tap(r.desk.menu.sheet, g.x, g.y)
        assertTrue(r.desk.panel.open); assertFalse(r.desk.menu.open); assertEquals("as large as the menu", r.desk.menu.sheet.scale, r.desk.panel.sheet.scale, 0.0); assertEquals(0, r.opened)
        r.go(600); r.tap(r.desk.panel.sheet, 0.0, 740.0); assertFalse("beside it: away", r.desk.panel.open)
    }

    /** Every question gets exactly one answer, also when it's only put away (audit S03). */
    @Test fun everyQuestionIsAnsweredOnce() {
        Room().let { r -> r.desk.ask("a", "b"); r.go(600); assertTrue(r.answers.isEmpty()); r.tap(r.card(Panel.Item.YES)); r.go(600); assertEquals(listOf(true), r.answers) }
        Room().let { r -> r.desk.ask("a", "b"); r.go(600); r.tap(r.card(Panel.Item.NO)); r.go(600); assertEquals(listOf(false), r.answers) }
        Room().let { r -> r.desk.ask("a", "b"); r.go(600); r.tap(r.desk.panel.sheet, 0.0, 740.0); r.go(600); assertFalse(r.desk.panel.open); assertEquals("put away: no", listOf(false), r.answers)
            r.desk.ask("c", "d"); r.go(600); r.tap(r.card(Panel.Item.YES)); r.go(600); assertEquals("and the next one is its own", listOf(false, true), r.answers) }
    }

    @Test fun cardsSwitchAndEverythingGoesBack() {
        val r = Room(); val old = Settings().with(Choice.REST, 4); r.desk.set(old); r.desk.showPanel(); r.go(600); val p = r.desk.panel
        val undo = r.card(Panel.Item.UNDO); assertNull("nothing to undo yet", p.find(undo.x, undo.y))
        r.tap(r.card(Choice.NIGHT)); assertEquals(1, p.now[Choice.NIGHT]); r.tap(r.card(Choice.REST)); assertEquals(0, p.now.rest); r.tap(r.card(Choice.REST)); assertEquals(15, p.now.rest)
        r.go(3000); assertEquals(0.5, p.night.x, 0.01); r.tap(undo); assertEquals(old, p.now); assertEquals(old, r.told.last()); assertFalse(p.changed)
        r.tap(r.card(Panel.Item.RESET)); assertEquals(Settings(), p.now); assertNull("all as at the start", p.find(r.card(Panel.Item.RESET).x, r.card(Panel.Item.RESET).y))
    }

    @Test fun everyChoiceComesRoundAgain() {
        val r = Room(); r.desk.showPanel(); r.go(600); val p = r.desk.panel; val seen = HashSet<Choice>()
        for (page in Panel.Page.entries - Panel.Page.SITE - Panel.Page.ASK) {
            if (page != Panel.Page.MAIN) { r.tap(p.cards.first { it.page == page }); assertEquals(page, p.page) }
            for (c in p.cards) { val h = c.choice ?: continue; seen.add(h); val all = HashSet<Int>(); repeat(h.count) { r.tap(c); all.add(p.now[h]) }; assertEquals("$h", h.count, all.size); assertEquals("$h", h.usual, p.now[h]) }
            if (page != Panel.Page.MAIN) r.tap(r.card(Panel.Item.BACK))
        }
        assertEquals("each is somewhere", Choice.entries.toSet(), seen); assertEquals(Settings(), p.now); assertTrue(p.open)
    }

    @Test fun theStyleIsForAllWindowsAtOnce() {
        val r = Room(); for (i in 2..4) { r.desk.open(i); r.go(1500) }; r.desk.showPanel(); r.go(600); val p = r.desk.panel; r.tap(p.cards.first { it.page == Panel.Page.LOOK }); val w = r.desk.windows; val wide = w[0].right
        for ((a, b) in p.cards.flatMap { a -> p.cards.filter { it !== a }.map { a to it } }) assertTrue("${a.choice} ${b.choice}", a.away(b.x, b.y) >= minOf(b.halfW, b.halfH)); assertTrue(p.cards.all { kotlin.math.abs(it.y) + it.halfH <= Panel.HALF_H })
        r.tap(r.card(Choice.STYLE)); assertTrue(w.all { it.thin }); assertTrue("narrower: no plus and minus beside it", w[0].right < wide); assertTrue("a new one too", r.desk.open(5).thin); r.go(1500)
        r.desk.showPanel(); r.go(600); r.tap(p.cards.first { it.page == Panel.Page.LOOK }); val glow = r.card(Choice.GLOW); assertNull("it has no light", p.find(glow.x, glow.y)); assertFalse(p.on(glow))
        r.tap(r.card(Choice.STYLE)); r.go(2000); assertTrue(w.none { it.thin }); val o = w.sortedBy { it.yaw }; for ((a, b) in o.zipWithNext()) assertTrue("${a.id} and ${b.id} overlap", a.yaw + a.left <= b.yaw - b.right + 1e-6)
        val back = Room(); back.desk.set(Settings().with(Choice.STYLE, 1)); assertTrue("as kept", back.desk.windows.all { it.thin })
    }

    @Test fun theDotBringsTheControls() {
        val r = Room(); r.desk.set(Settings().with(Choice.STYLE, 1)); r.go(1500); val w = r.desk.front!!; fun tap(p: WebWindow.Part) { r.tap(w, w.buttonX(p).toDouble(), w.buttonY(p).toDouble()); r.go(900) }
        tap(WebWindow.Part.DOT); assertEquals(1.0, w.tools.x, 1e-3); val size = w.grow.to; tap(WebWindow.Part.BIGGER); assertTrue("they work", w.grow.to > size); assertEquals("and stay", 1.0, w.tools.x, 1e-3)
        tap(WebWindow.Part.DOT); assertEquals("and away again", 0.0, w.tools.x, 1e-3); val now = w.grow.to; tap(WebWindow.Part.BIGGER); assertEquals("nothing there to press", now, w.grow.to, 0.0); assertFalse(w.closing)
    }

    @Test fun windowsFollowAtOnce() {
        val r = Room(); r.desk.open(2); r.desk.showPanel(); r.go(600); val p = r.desk.panel; r.tap(p.cards.first { it.page == Panel.Page.WINDOWS })
        r.tap(r.card(Choice.SIZE)); r.tap(r.card(Choice.FAR)); r.go(2000); for (w in r.desk.windows) { assertEquals(1.25, w.grow.x, 0.01); assertEquals(2.8, w.far, 0.02) }
        assertEquals("a new one too", 1.25, r.desk.open(3).grow.to, 0.0)
    }

    @Test fun theLightFollowsTheFinger() {
        val r = Room(); r.desk.showPanel(); r.go(600); val p = r.desk.panel; val y = Panel.BAR_Y
        r.touch(p.sheet, HandPointer.Event.DOWN, Panel.LIGHT_X, y); assertEquals((1 + Panel.DARKEST) / 2, p.now.light, 0.02)
        r.touch(p.sheet, null, Panel.LIGHT_X - 500, y); assertEquals("never quite dark", Panel.DARKEST, p.now.light, 0.001); assertTrue(r.told.isEmpty())
        r.touch(p.sheet, HandPointer.Event.UP, Panel.LIGHT_X - 500, y); assertEquals(1, r.told.size); assertTrue("still open", p.open)
        r.go(2000); assertEquals(0.0, p.full, 0.01); assertTrue(r.volumes.isEmpty())
    }

    @Test fun theVolumeFollowsTheFinger() {
        val r = Room(); r.desk.showPanel(); r.go(600); val p = r.desk.panel; val y = Panel.BAR_Y; p.heard(0.3); r.go(1000); assertEquals("as the phone says", 0.3, p.volume.x, 0.01)
        r.touch(p.sheet, HandPointer.Event.DOWN, Panel.VOLUME_X, y); assertEquals(0.5, r.volumes.last(), 0.02); p.heard(0.9); assertEquals("not torn from your hand", 0.5, p.volume.to, 0.02)
        r.touch(p.sheet, null, Panel.LIGHT_X, y); assertEquals("quite silent, and the brightness stays", 0.0, r.volumes.last(), 0.0); assertEquals(1.0, p.now.light, 0.0)
        r.touch(p.sheet, HandPointer.Event.UP, Panel.LIGHT_X, y); assertEquals(1, r.dones); assertFalse("not a thing to undo", p.changed); assertTrue(r.told.isEmpty()); p.heard(0.1); assertEquals(0.1, p.volume.to, 0.0)
    }

    @Test fun theBoxAndTheFirstMinuteAgain() {
        val r = Room(); r.desk.showPanel(); r.go(600); r.tap(r.card(Panel.Item.FIT)); assertEquals(listOf(Panel.Item.FIT), r.again); assertFalse(r.desk.panel.open)
    }

    @Test fun privacyIsReadAndLeft() {
        val r = Room(); r.desk.showPanel(); r.go(600); val p = r.desk.panel; r.tap(p.cards.first { it.page == Panel.Page.PRIVACY }); assertEquals(Panel.Page.PRIVACY, p.page); r.tap(r.card(Panel.Item.TEXT)); assertTrue(p.page == Panel.Page.PRIVACY && p.open)
        r.tap(r.card(Panel.Item.BACK)); assertEquals(Panel.Page.MAIN, p.page); assertTrue(p.open); assertTrue(r.told.isEmpty())
    }

    @Test fun nothingOverlaps() {
        val p = Panel(0.64)
        for (page in Panel.Page.entries) {
            when (page) { Panel.Page.SITE -> p.about(Panel.Site(1, "a", false, false, false)); Panel.Page.ASK -> p.ask("a", "b"); else -> p.cards.firstOrNull { it.page == page }?.let(p::press) }; assertEquals(page, p.page)
            for (a in p.cards) { assertTrue(abs(a.x) + a.halfW < Panel.HALF_W && abs(a.y) + a.halfH < Panel.HALF_H); for (b in p.cards) if (a !== b) assertTrue(abs(a.x - b.x) >= a.halfW + b.halfW || abs(a.y - b.y) >= a.halfH + b.halfH) }
            (p.cards.firstOrNull { it.item == Panel.Item.BACK } ?: p.also { it.show() }.cards[0].takeIf { false })?.let(p::press)
        }
    }

    @Test fun aBreakAfterHalfAnHour() {
        val rest = Rest(0.64); val head = Quat.identity(); var t = 5000L; var n = 0
        fun go(minutes: Double, of: Int) { val end = t + (minutes * 60_000).toLong(); while (t < end) { if (rest.frame(t, of, head)) n++; t += 50 } }
        go(29.9, 30); assertEquals(0, n); go(0.15, 30); assertEquals(1, n); assertTrue(rest.sheet.shown.x > 0.9); go(0.3, 30); assertTrue("it goes by itself", rest.sheet.shown.x < 0.01)
        go(29.8, 30); assertEquals("and again", 2, n)
        go(20.0, 30); t += 6 * 60_000; go(20.0, 30); assertEquals("you were away", 2, n)
        go(100.0, 0); assertEquals("switched off", 2, n)
    }
}
