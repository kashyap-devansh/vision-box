package io.github.kashyapdevansh.swapnaut.core

import java.io.File
import java.util.Random
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardTest {
    private val english = Words(File("src/main/res/raw/words_en.txt").readLines()); private val hindi = Words(File("src/main/res/raw/words_hi.txt").readLines())
    private fun board(f: Field = Field("")) = Keyboard(1.0).also { it.latin = english; it.devanagari = hindi; it.show(1, f) }
    private fun Keyboard.key(s: String) = keys.first { it.kind == Keyboard.Kind.LETTER && textOf(it) == s }
    private fun Keyboard.key(k: Keyboard.Kind) = (keys + rounds).first { it.kind == k }
    private fun Keyboard.type(s: String) { for (c in s) press(if (c == ' ') key(Keyboard.Kind.SPACE) else key(c.toString())) }

    @Test fun everyKeyIsFoundAndNoneLiesOnAnother() {
        for (p in 0..2) {
            val b = board(); if (p == 1) b.press(b.key(Keyboard.Kind.TONGUE)); if (p == 2) b.press(b.key(Keyboard.Kind.SIGNS)); val all = b.keys + b.rounds + (0..2).map(b::chip)
            for (k in b.keys + b.rounds) { assertEquals("${b.page} ${k.text}", k, b.find(k.x, k.y)); assertTrue(b.covers(k.x - k.halfW, k.y - k.halfH) && b.covers(k.x + k.halfW, k.y + k.halfH)) }
            for (k in all) for (o in all) if (k !== o) assertTrue("${b.page}: ${k.kind} ${k.text} on ${o.kind} ${o.text}", abs(k.x - o.x) >= k.halfW + o.halfW - 0.01 || abs(k.y - o.y) >= k.halfH + o.halfH - 0.01)
        }
    }

    @Test fun typingShiftAndDelete() {
        val b = board(); b.press(b.key(Keyboard.Kind.SHIFT)); b.type("H"); b.type("ello"); assertEquals("Hello", b.field.before); assertEquals(Keyboard.Shift.OFF, b.shift)
        assertEquals(1, b.press(b.key(Keyboard.Kind.DELETE))!!.away); assertEquals("Hell", b.field.before)
        val e = board(); assertNotNull("the page may know more", e.press(e.key(Keyboard.Kind.DELETE))); assertEquals("", e.field.before)
    }

    @Test fun wordsAreOfferedAndTaken() {
        val b = board(); b.type("lofi mus"); assertTrue("${b.words}", "music" in b.words); assertTrue(b.words.size <= 3)
        val i = b.words.indexOf("music"); val e = b.press(b.chip(i))!!; assertEquals(3, e.away); assertEquals("music ", e.text); assertEquals("lofi music ", b.field.before)
        b.type("Mus".lowercase()); assertTrue(b.words.isNotEmpty())
        val h = board(); h.type("kais"); assertTrue("Hinglish: ${h.words}", h.words.any { it.startsWith("kais") })
        val d = board(); d.press(d.key(Keyboard.Kind.TONGUE)); d.type("नह"); assertTrue("${d.words}", "नहीं" in d.words)
    }

    @Test fun aPasswordStaysSecret() {
        val b = board(Field("•••", "", true)); assertTrue(b.words.isEmpty()); assertEquals("", b.rest); b.type("mus"); assertTrue(b.words.isEmpty())
    }

    @Test fun anOldAnswerChangesNothing() {
        val b = board(); b.type("ab"); b.take(Field("a"), 1); assertEquals("ab", b.field.before); b.take(Field("abc"), 2); assertEquals("abc", b.field.before)
    }

    /** From the plan: a trembling fingertip types 20 sentences, under 5% wrong. */
    @Test fun aTremblingFingerTypesWell() {
        val said = listOf("lofi music for study", "how to make biryani at home", "cricket live score today", "best phone under twenty thousand", "weather in delhi tomorrow", "new hindi movie trailer", "what is the time in london", "funny cat videos", "learn python in one hour", "train to mumbai",
            "old songs of kishore kumar", "how far is the moon", "easy drawing for kids", "news in english", "cheap flights to goa", "why is the sky blue", "guitar lesson for beginners", "yoga for back pain", "history of india", "space station live")
        val r = Random(7); var wrong = 0; var plain = 0; var all = 0
        for (s in said) { val b = board(); for (c in s) {
            val k = if (c == ' ') b.key(Keyboard.Kind.SPACE) else b.key(c.toString()); val x = k.x + r.nextGaussian() * 58; val y = k.y + r.nextGaussian() * 42; all++
            b.point(null); if (b.find(x, y) !== k) wrong++; if (k.away(x, y) > 10) plain++; b.press(k) } }
        println("wrong $wrong, without help $plain, of $all"); assertTrue("$wrong of $all wrong", wrong < all * 0.05); assertTrue("the help helps", wrong < plain)
    }

    private class Room(halfW: Double = 1.0, size: Double = 1.0, reach: Double = 2.0) {
        val places = ArrayList<Keyboard.Place?>(); val typed = ArrayList<String>(); var entered = 0; var gone = 0
        val desk = Desk(object : Desk.Out {
            override fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long) = Unit
            override fun back(w: WebWindow) = Unit
            override fun reload(w: WebWindow) = Unit
            override fun closed(w: WebWindow) = Unit
            override fun open(app: App) = Unit
            override fun full() = Unit
            override fun buzz() = Unit
            override fun turned(e: HandPointer.Event, late: Long) = Unit
            override fun type(id: Int, e: Keyboard.Edit, n: Int) { typed.add("${e.away}${e.text}") }
            override fun enter(id: Int) { entered++ }
            override fun typed(id: Int, left: Boolean) { gone++ }
            override fun placed(p: Keyboard.Place?) { places.add(p) }
        }, halfW, 2.0, size).also { it.reach = reach; it.open(1) }
        val head = Quat.identity(); val eye = DoubleArray(3); var t = 1000L
        fun go(n: Int) = repeat(n) { desk.frame(t, head, eye, null, head, t); t += 16 }
        init { go(100); desk.field(1, Field("", go = Field.Go.SEARCH), 0, true); go(60) }
        /** A finger on the screen, where this key is seen. */
        fun at(k: Keyboard.Key): DoubleArray {
            val s = desk.keys.sheet; val x = k.x * s.scale; val p = DoubleArray(3); val a = x / s.bend
            Quat.rotate(s.turn, kotlin.math.sin(a) * s.bend, -k.y * s.scale, -kotlin.math.cos(a) * s.bend, p); for (i in 0..2) p[i] += s.axis[i]
            return doubleArrayOf(p[0] / -p[2], -p[1] / -p[2])
        }
        fun press(k: Keyboard.Key, frames: Int = 5) { val p = at(k); desk.finger(HandPointer.Event.DOWN, p[0], p[1]); go(frames); desk.finger(HandPointer.Event.UP, p[0], p[1]); go(3) }
    }

    @Test fun theBentBoardIsHitWhereItIsSeen() {
        val r = Room(); val k = r.desk.keys; assertTrue(k.open); assertTrue("below the window", k.sheet.goalPitch < r.desk.front!!.goalPitch - 0.3)
        for (c in "qpzm") r.press(k.keys.first { it.text == c.toString() }); assertEquals(listOf("0q", "0p", "0z", "0m"), r.typed)
        r.press(k.keys.first { it.kind == Keyboard.Kind.DELETE }, 60); assertTrue("held it goes on: ${r.typed}", r.typed.count { it == "1" } > 3)
        r.press(k.keys.first { it.kind == Keyboard.Kind.GO }); assertEquals(1, r.entered); assertFalse(k.open); assertEquals(1, r.gone)
    }

    /** Every key can be seen, on a phone's low screen too. */
    @Test fun inTheHandAllOfItIsOnTheScreen() {
        val d = Room(0.64, 0.86, 0.42); val lowest = d.desk.keys.keys.maxOf { val p = d.at(Keyboard.Key(it.kind, "", "", it.x, Keyboard.HALF_H, 1.0, 1.0)); p[1] }
        assertTrue("$lowest", lowest < kotlin.math.tan(0.42)); assertTrue("not far above it either", lowest > 0.33)
    }

    /** Taken by the bar below it, moved by so much (radians, about). */
    private fun Room.move(right: Double, up: Double) {
        val a = at(Keyboard.Key(Keyboard.Kind.SPACE, "", "", 0.0, Keyboard.GRAB_Y, 1.0, 1.0)); desk.finger(HandPointer.Event.DOWN, a[0], a[1]); go(3)
        for (i in 1..20) { desk.finger(null, a[0] + right * i / 20, a[1] - up * i / 20); go(1) }; go(30); desk.finger(HandPointer.Event.UP, a[0] + right, a[1] - up); go(80)
    }

    @Test fun itStaysWhereYouPutItAndTypesThere() {
        val r = Room(); val s = r.desk.keys.sheet; val yaw = s.yaw; val pitch = s.pitch; val window = r.desk.front!!.goalYaw; r.move(0.4, 0.3)
        assertTrue("to the right: ${s.yaw - yaw}", s.yaw - yaw < -0.2); assertTrue("up: ${s.pitch - pitch}", s.pitch - pitch > 0.15); assertEquals("the window stays", window, r.desk.front!!.goalYaw, 1e-6); assertTrue(r.typed.isEmpty())
        val there = s.yaw; r.go(100); assertEquals(there, s.yaw, 0.001); r.press(r.desk.keys.keys.first { it.text == "q" }); r.press(r.desk.keys.keys.first { it.text == "m" }); assertEquals(listOf("0q", "0m"), r.typed)
        r.desk.endTyping(); r.go(30); r.desk.field(1, Field(""), 0, true); r.go(60); assertEquals("again there", there, s.yaw, 0.001); assertEquals(1, r.places.size); assertNotNull(r.places[0])
    }

    @Test fun nearItsOwnPlaceItGoesBackToIt() {
        val r = Room(); val s = r.desk.keys.sheet; val yaw = s.yaw; val pitch = s.pitch; r.move(0.03, 0.02); assertNull(r.places.single()); assertEquals(yaw, s.yaw, 0.001); assertEquals(pitch, s.pitch, 0.001)
    }

    @Test fun itComesOnlyWhenAskedAndLeavesWithItsWindow() {
        val r = Room(); r.desk.endTyping(); r.desk.field(1, Field("x"), 0, false); assertFalse(r.desk.keys.open)
        r.desk.field(1, Field("x"), 0, true); assertTrue(r.desk.keys.open); r.desk.showMenu(); assertFalse(r.desk.keys.open)
        r.desk.field(1, Field("x"), 0, true); assertFalse("not under the menu", r.desk.keys.open); r.desk.hideMenu(); r.go(40)
        r.desk.field(1, Field("x"), 0, true); assertTrue(r.desk.keys.open); r.desk.close(r.desk.front!!); r.go(3); assertFalse(r.desk.keys.open)
        assertNull(r.desk.front)
    }

    /** A password is never readable, not even until the page answers (audit S02). */
    @Test fun aPasswordIsOnlyEverCounted() {
        val k = Keyboard(1.0); k.show(1, Field("", "", true)); fun letter(s: String) = Keyboard.Key(Keyboard.Kind.LETTER, s, s, 0.0, 0.0, 1.0, 1.0)
        assertEquals("the page gets it", "x", k.press(letter("x"))!!.text); assertEquals("\u2022", k.field.before); k.press(letter("7")); assertEquals("\u2022\u2022", k.field.before)
        val said = k.say("word"); assertEquals("nothing put before it", "word", said.text); assertEquals("\u2022".repeat(6), k.field.before)
        k.press(Keyboard.Key(Keyboard.Kind.DELETE, "", "", 0.0, 0.0, 1.0, 1.0)); assertEquals("\u2022".repeat(5), k.field.before); assertTrue(k.words.isEmpty()); assertEquals("", k.rest)
        k.take(Field("open", "ly", true), k.sent); assertEquals("whatever the page says", "\u2022".repeat(4), k.field.before); assertEquals("\u2022\u2022", k.field.after)
    }
}
