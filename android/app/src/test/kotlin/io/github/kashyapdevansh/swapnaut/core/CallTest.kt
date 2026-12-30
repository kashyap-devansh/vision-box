package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Somebody calls while the box is on. */
class CallTest {
    private class Room {
        val log = ArrayList<String>()
        val desk: Desk = Desk(object : Desk.Out {
            override fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long) { log.add(a.name) }
            override fun back(w: WebWindow) = Unit
            override fun reload(w: WebWindow) = Unit
            override fun closed(w: WebWindow) = Unit
            override fun buzz() = Unit
            override fun open(app: App) = Unit
            override fun full() = Unit
            override fun call(b: Call.Button) { log.add(b.name) }
            override fun turned(e: HandPointer.Event, late: Long) = Unit
        }, 0.64, 2.0)
        val head = Quat.identity(); private val eye = DoubleArray(3); private var t = 1000L
        fun go(ms: Int) { val end = t + ms; while (t < end) { desk.frame(t, head, eye, null, head, t); t += 16 } }
        fun look(yaw: Double) { Quat.axis(0.0, 1.0, 0.0, yaw, head); go(1500) }
        fun tap(s: WebWindow, x: Double, y: Double) {
            val a = x * s.scale / s.far; val at = DoubleArray(3); val back = DoubleArray(3); val undo = DoubleArray(4) { if (it < 3) -head[it] else head[it] }
            Quat.rotate(s.turn, sin(a) * s.far, -y * s.scale, -cos(a) * s.far, at); Quat.rotate(undo, at[0], at[1], at[2], back)
            val fx = back[0] / -back[2]; val fy = -back[1] / -back[2]
            desk.finger(HandPointer.Event.DOWN, fx, fy); go(60); desk.finger(HandPointer.Event.UP, fx, fy); go(60)
        }
        fun press(b: Call.Button) { val c = desk.call.cards.first { it.button == b }; tap(desk.call.sheet, c.x, c.y) }
        init { desk.open(1); go(2000) }
    }

    @Test fun aPinchAnswersAndEnds() {
        val r = Room(); assertTrue(r.desk.call.set(Call.State.RINGING, null)); r.go(1000); assertFalse("told once", r.desk.call.set(Call.State.RINGING, "Asha")); assertEquals("Asha", r.desk.call.name)
        r.press(Call.Button.ANSWER); assertEquals(listOf("ANSWER"), r.log); r.press(Call.Button.ANSWER); assertEquals("not twice", 1, r.log.count { it == "ANSWER" }); r.log.clear()
        r.desk.call.set(Call.State.TALKING, null); assertEquals("still her", "Asha", r.desk.call.name); r.go(5000); assertEquals(5, r.desk.call.seconds)
        r.press(Call.Button.END); assertEquals(listOf("END"), r.log); r.desk.call.set(Call.State.NONE, null); r.go(1500); assertFalse(r.desk.call.open); assertTrue(r.desk.call.sheet.shown.x < 0.01)
        r.desk.call.set(Call.State.RINGING, null); assertEquals("somebody else", null, r.desk.call.name)
    }

    @Test fun decliningIsNoAnswer() { val r = Room(); r.desk.call.set(Call.State.RINGING, "Asha"); r.go(1000); r.press(Call.Button.DECLINE); assertEquals(listOf("DECLINE"), r.log) }

    /** The card comes while you're about to pinch something else. */
    @Test fun aPinchOnItsWayAnswersNothing() { val r = Room(); r.desk.call.set(Call.State.RINGING, null); r.go(200); r.press(Call.Button.ANSWER); assertFalse("${r.log}", "ANSWER" in r.log) }

    @Test fun windowsStayUsableWhileYouTalk() {
        val r = Room(); r.desk.call.set(Call.State.TALKING, "Asha"); r.go(2000); val w = r.desk.windows[0]; val s = r.desk.call.sheet
        assertTrue("above the window", s.goalPitch - Call.HALF_H * s.pixel > w.goalPitch + WebWindow.H / 2 * w.pixel)
        r.tap(w, 0.0, 0.0); assertEquals(listOf("DOWN", "UP"), r.log.filter { it != "MOVE" })
    }

    @Test fun itComesOverEverything() {
        val r = Room(); r.desk.showPanel(); r.go(800); r.desk.call.set(Call.State.RINGING, null); r.go(1000); r.press(Call.Button.ANSWER); assertEquals(listOf("ANSWER"), r.log); assertTrue("the settings stay", r.desk.panel.open)
        val q = Room(); q.desk.allow = Desk.Allow.NOTHING; q.desk.call.set(Call.State.RINGING, null); q.go(1000); q.press(Call.Button.DECLINE); assertEquals("in the first minute too", listOf("DECLINE"), q.log)
        val h = Room(); h.desk.view.set(0.0); h.desk.call.set(Call.State.RINGING, null); h.go(1000); h.press(Call.Button.ANSWER); assertEquals("with hidden windows", listOf("ANSWER"), h.log)
    }

    @Test fun itFindsYouWhereYouLook() {
        val r = Room(); r.desk.call.set(Call.State.RINGING, null); r.go(1000); r.look(1.8); assertEquals(1.8, r.desk.call.sheet.goalYaw, 0.02); r.press(Call.Button.ANSWER); assertEquals(listOf("ANSWER"), r.log)
        r.desk.call.set(Call.State.TALKING, null); r.look(-2.8); assertEquals(0.0, Leash.turn(r.desk.call.sheet.goalYaw + 2.8), 0.02)
    }

    /** Every look, chosen in the settings: its buttons do what they say, and none lies on another. */
    @Test fun allLooksWork() {
        for (n in 0..2) {
            val r = Room(); r.desk.panel.set(Settings().with(Choice.RING, n).with(Choice.TALK, n)); val c = r.desk.call
            fun apart() { for (a in c.cards) { assertTrue("inside", kotlin.math.abs(a.x) + a.halfW <= c.inkW && kotlin.math.abs(a.y) + a.halfH <= c.inkH); for (b in c.cards) if (a !== b) assertTrue("$n ${a.button} ${b.button}", kotlin.math.abs(a.x - b.x) >= a.halfW + b.halfW || kotlin.math.abs(a.y - b.y) >= a.halfH + b.halfH) } }
            c.set(Call.State.RINGING, "Asha"); r.go(1000); assertEquals(n, c.look); apart(); r.press(Call.Button.ANSWER); assertEquals(1.0, c.hush.x, 0.05)
            c.set(Call.State.TALKING, null); r.go(1500); assertEquals(0.0, c.hush.x, 0.05); apart(); r.press(Call.Button.MUTE); r.go(500); r.press(Call.Button.END); assertEquals("look $n", listOf("ANSWER", "MUTE", "END"), r.log)
        }
    }

    @Test fun besideTheWindowNotOnIt() {
        val r = Room(); r.desk.panel.set(Settings().with(Choice.TALK, 1)); r.desk.call.set(Call.State.TALKING, "Asha"); r.go(2000); val w = r.desk.windows[0]; val s = r.desk.call.sheet
        assertTrue("at the left", s.goalYaw - r.desk.call.inkW * s.pixel > w.goalYaw + WebWindow.W / 2 * w.pixel); assertEquals(w.goalPitch, s.goalPitch, 0.01)
    }
}
