package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A made-up hand, pointing up: 21 points in metres, and as seen from a place in front of the camera. */
object Fake {
    private val base = mapOf(0 to (0.0 to 0.0), 1 to (-.3 to -.25), 2 to (-.5 to -.45), 3 to (-.62 to -.65), 5 to (-.3 to -.95), 9 to (0.0 to -1.0), 13 to (.25 to -.9), 17 to (.45 to -.8))
    private val curled = mapOf(10 to (0.0 to -1.35), 11 to (.05 to -1.15), 12 to (.05 to -.95), 14 to (.28 to -1.25), 15 to (.28 to -1.05), 16 to (.27 to -.88), 18 to (.5 to -1.05), 19 to (.48 to -.9), 20 to (.46 to -.78))
    private val point = base + curled + mapOf(4 to (-.95 to -.9), 6 to (-.35 to -1.35), 7 to (-.38 to -1.6), 8 to (-.4 to -1.85))
    private val pinch = base + curled + mapOf(4 to (-.45 to -1.45), 6 to (-.35 to -1.3), 7 to (-.42 to -1.42), 8 to (-.46 to -1.47))
    private val fist = base + curled + mapOf(4 to (.05 to -.6), 6 to (-.35 to -1.2), 7 to (-.42 to -1.0), 8 to (-.45 to -.8), 12 to (.05 to -.85), 16 to (.27 to -.82), 20 to (.46 to -.76))
    private val open = base + mapOf(4 to (-.95 to -.9), 6 to (-.35 to -1.4), 7 to (-.38 to -1.65), 8 to (-.4 to -1.88), 10 to (0.0 to -1.5), 11 to (0.0 to -1.8), 12 to (0.0 to -2.05), 14 to (.3 to -1.38), 15 to (.33 to -1.66), 16 to (.35 to -1.9), 18 to (.55 to -1.15), 19 to (.6 to -1.35), 20 to (.64 to -1.55))
    private val two = fist + mapOf(6 to (-.38 to -1.4), 7 to (-.46 to -1.65), 8 to (-.54 to -1.88), 10 to (0.0 to -1.5), 11 to (0.0 to -1.8), 12 to (.02 to -2.05))
    private val crossed = two + mapOf(7 to (-.24 to -1.62), 8 to (-.12 to -1.86), 11 to (-.1 to -1.76), 12 to (-.24 to -2.0))
    private val three = fist + mapOf(6 to (-.38 to -1.4), 7 to (-.42 to -1.65), 8 to (-.46 to -1.88), 10 to (.0 to -1.5), 11 to (.0 to -1.8), 12 to (.0 to -2.05), 14 to (.3 to -1.4), 15 to (.34 to -1.68), 16 to (.37 to -1.92))
    private val horns = fist + mapOf(6 to (-.38 to -1.4), 7 to (-.42 to -1.65), 8 to (-.46 to -1.88), 18 to (.55 to -1.15), 19 to (.6 to -1.35), 20 to (.64 to -1.55))
    private val flat = open + mapOf(7 to (-.33 to -1.62), 8 to (-.32 to -1.88))
    private val together = two + mapOf(7 to (-.33 to -1.62), 8 to (-.32 to -1.88))
    private const val PALM = 0.085

    fun shape(pose: String) = (if (pose == "pinch") pinch else if (pose == "two") two else if (pose == "horns") horns else if (pose == "three") three else if (pose == "crossed") crossed else if (pose == "flat") flat else if (pose == "together") together else if (pose == "fist") fist else if (pose == "open" || pose == "back") open else point).let { m -> DoubleArray(63).also { a -> for (i in 0..20) { a[i * 3] = m.getValue(i).first * PALM; a[i * 3 + 1] = m.getValue(i).second * PALM + 0.08; a[i * 3 + 2] = 0.01 * (i % 4) } } }

    /** x, y: where the wrist's middle is (m); z: how far away. */
    fun look(t: Long, pose: String, x: Double = 0.0, y: Double = 0.0, z: Double = 0.45, cut: Boolean = false, tall: Double = 0.3): HandLook {
        val w = shape(pose.removeSuffix(" sideways")); val p = DoubleArray(42)
        // (turned about its length, so that its edge is to you)
        if (pose.endsWith(" sideways")) for (i in 0..20) { val a = w[i * 3]; val b = w[i * 3 + 2]; w[i * 3] = a * 0.2 - b * 0.98; w[i * 3 + 2] = a * 0.98 + b * 0.2 }
        for (i in 0..20) { val d = w[i * 3 + 2] + z; p[i * 2] = (w[i * 3] + x) / d; p[i * 2 + 1] = (w[i * 3 + 1] + y) / d }
        return HandLook(t * 1_000_000, p, w, 90, cut, tall, left = pose == "open")
    }
}

class HandTest {
    private val still = Quat.identity()

    @Test fun theHandsPlaceInMetres() {
        val r = Random(3); val at = DoubleArray(3)
        repeat(200) {
            val x = r.nextDouble(-.2, .2); val y = r.nextDouble(-.1, .1); val z = r.nextDouble(.2, .7)
            val l = Fake.look(0, "point", x, y, z); val p = l.points!!
            assertTrue(Hand.place(p, l.shape!!, at))
            assertEquals(x, at[0], 1e-9); assertEquals(y, at[1], 1e-9); assertEquals(z, at[2], 1e-9)
            for (i in p.indices) p[i] += r.nextDouble(-.002, .002)     // a pixel or two of trembling
            Hand.place(p, l.shape, at); assertEquals(z, at[2], z * 0.04)
        }
    }

    /** Runs a hand through: every 33 ms a look, two frames each. steps: pose, how many looks. */
    private class Run(val h: HandPointer = HandPointer(), val q: DoubleArray = Quat.identity()) {
        var t = 1000L; val events = ArrayList<HandPointer.Event>(); val xs = ArrayList<Double>()
        fun go(n: Int, holding: Boolean = false, look: (Long) -> HandLook) { repeat(n) {
            var e = h.look(look(t - 50), q, t)
            repeat(2) { e = h.frame(t, t - 40, holding, e); e?.let(events::add); e = null; if (h.visible) xs.add(h.pointer.x); t += 16 }
        } }
        fun pose(p: String, n: Int, x: Double = 0.0, holding: Boolean = false) = go(n, holding) { Fake.look(it, p, x) }
    }

    @Test fun aNewHandHasToBeSeenThreeTimes() {
        val r = Run(); r.pose("point", 2); assertFalse(r.h.visible); r.go(1) { HandLook(it * 1_000_000, null, null, 90) }
        r.pose("point", 2); assertFalse(r.h.visible); r.pose("point", 1); assertTrue(r.h.visible)
    }

    @Test fun aPinchIsOneClickWhereYouPointedBefore() {
        val r = Run(); r.pose("point", 12); val x = r.h.pointer.x; val y = r.h.pointer.y
        r.pose("pinch", 8); assertEquals(listOf(HandPointer.Event.DOWN), r.events)
        assertTrue("held on its spot", hypot(r.h.pointer.x - x, r.h.pointer.y - y) < 1)
        r.pose("point", 6); assertEquals(listOf(HandPointer.Event.DOWN, HandPointer.Event.UP), r.events)
        r.pose("point", 20); assertTrue("back on the fingertip", hypot(r.h.pointer.x - x, r.h.pointer.y - y) < 1)
    }

    @Test fun pinchingAndMovingDrags() {
        val r = Run(); r.pose("point", 12); val x = r.h.pointer.x; r.pose("pinch", 10)
        var hand = 0.0; r.go(15) { hand += 0.008; Fake.look(it, "pinch", hand) }
        r.pose("pinch", 8, hand)
        assertEquals("as far as the hand went", kotlin.math.atan(hand / 0.45) * HandPointer.POINTS, r.h.pointer.x - x, 8.0)
        assertTrue("no jumps", r.xs.zipWithNext().all { (a, b) -> abs(b - a) < 14 })
    }

    @Test fun whatIsntTrustedCantPinch() {
        for (bad in listOf<(Long) -> HandLook>({ Fake.look(it, "pinch", cut = true) }, { Fake.look(it, "pinch", tall = 0.7) })) {
            val r = Run(); r.pose("point", 10); r.go(10, look = bad); assertTrue(r.events.isEmpty())
        }
        val r = Run(); r.go(20) { l -> Fake.look(l, "point").let { HandLook(it.taken, it.points, DoubleArray(63) { i -> it.shape!![i] * 3 }, 90) } }
        assertFalse("bones of a giant", r.h.visible)
    }

    @Test fun aPinchThatStartedMayReachTheEdge() {
        val r = Run(); r.pose("point", 10); r.pose("pinch", 6); r.go(6) { Fake.look(it, "pinch", cut = true) }
        assertEquals(listOf(HandPointer.Event.DOWN), r.events)
    }

    @Test fun anotherHandIsNotAMovement() {
        val r = Run(); r.pose("point", 10); r.pose("pinch", 6); r.go(2) { Fake.look(it, "pinch", 0.3, 0.0, 0.7) }
        assertEquals(listOf(HandPointer.Event.DOWN, HandPointer.Event.CANCEL), r.events); assertFalse(r.h.visible)
    }

    @Test fun aLostHandNeverClicks() {
        val r = Run(); r.pose("point", 10); r.pose("pinch", 6)
        r.go(10, true) { HandLook(it * 1_000_000, null, null, 90) }; assertEquals("still held", listOf(HandPointer.Event.DOWN), r.events)
        r.go(15, true) { HandLook(it * 1_000_000, null, null, 90) }; assertEquals(listOf(HandPointer.Event.DOWN, HandPointer.Event.CANCEL), r.events)
    }

    @Test fun aHeldFistIsToldOnce() {
        val r = Run(); r.pose("point", 25); r.pose("fist", 20); assertFalse(r.h.fistHeld); r.pose("fist", 20); assertTrue(r.h.fistHeld)
        r.h.fistTaken(); r.pose("fist", 40); assertFalse(r.h.fistHeld); assertTrue(r.events.isEmpty())
    }

    @Test fun theCursorStaysInTheRoomWhenTheHeadTurns() {
        val h = HandPointer(); val q = Quat.identity(); var t = 1000L; val seen = ArrayList<Double>()
        repeat(40) { n ->
            val a = if (n < 10) 0.0 else (n - 10) * 0.02            // the head turns left, the finger stays on one spot in the room
            Quat.axis(0.0, 1.0, 0.0, a, q)
            val l = Fake.look(t - 50, "point"); val p = l.points!!; val tip = kotlin.math.atan(p[16])
            val shift = kotlin.math.tan(tip + a) - p[16]; for (i in 0..20) p[i * 2] += shift
            h.look(l, q, t); h.frame(t, t - 40, false, null); if (h.visible && n > 5) seen.add(h.pointer.x); t += 33
        }
        assertTrue("${seen.max() - seen.min()} points", seen.max() - seen.min() < 30)
    }

    @Test fun fingersTogetherInThePictureOnlyAreNoPinch() {
        val g = PinchGate(); val w = Fake.shape("pinch"); w[4 * 3 + 2] += 0.06; val p = Fake.look(0, "pinch").points!!
        for (i in 0..20) assertNull(g.step(p, w, i * 33L))
    }

    /** Runs fingers through a gate, their tips this many mm apart, one look every 33 ms: at which looks it closed and opened. */
    private fun gate(gaps: List<Int>, carry: Boolean = false, slide: Boolean = false): List<String> {
        val g = PinchGate(); val out = ArrayList<String>()
        gaps.forEachIndexed { i, mm -> val w = Fake.shape("pinch"); for (k in 0..2) w[12 + k] = w[24 + k]; w[14] += mm / 1000.0
            val p = Fake.look(0, "pinch").points!!; p[8] = p[16] + mm * 0.012 * hypot(p[0] - p[18], p[1] - p[19]); p[9] = p[17]     // (seen apart, as much as they are)
            g.step(p, w, 1000 + i * 33L)?.let { out.add("$it $i"); g.carrying = carry && it == PinchGate.Turn.DOWN; g.sliding = slide && it == PinchGate.Turn.DOWN } }
        return out
    }

    /** Taps of a real hand (29 December 2026), one look about every 35 ms. [ and ]: where version 0.4 saw it close and open. */
    private val taps = listOf(
        "31 34 38 40 42 41 42 42 39 36 36 31 22 [106 11 9 3 8 4 11 18 ]110 42 45 53 54 56 59",
        "31 [84 10 10 9 6 5 6 25 ]65 35 44 49 50 50 52 54 56 58 60 62 64 67 64 67 67 67 66 65 66 64",
        "38 20 [70 5 14 14 6 4 18 34 ]105 39 43 45 50 52 54 56 58 59 60 60 60 60 61 61 62 61 61 63 62 62 62",
        "44 43 41 39 24 [119 6 7 8 12 22 25 27 29 29 29 ]133 31 32 34 36 36 36 36",
        "45 41 35 [103 16 14 14 29 23 23 19 23 31 ]115 37 39 41 41 44 46 45 46 46 45 44 42 44 47",
        "52 51 52 50 51 49 45 40 36 21 [131 21 12 14 14 11 15 24 32 ]131 35 40 43 45",
        "52 63 69 73 69 39 [126 15 9 7 7 5 10 12 24 26 ]124 30 34 38 41 43 43 44 45 45 46",
        "62 60 57 44 36 [113 15 25 15 11 18 9 13 24 ]75 41 45 47 46 48 49 50 52 52 54 56 55 57 58 56 55 48",
        "67 67 68 69 69 69 68 65 56 [113 14 8 4 3 7 ]129 39 50 54 56 59 62 65 64 66 67 65",
        "75 74 75 73 73 72 73 66 63 40 20 [136 16 12 7 10 18 ]121 41 52 59 63 64 66 66 67")

    /** The user's hand at 4K: the tips met, but were measured 32 to 41 mm apart. flat: what the picture showed between them. */
    @Test fun aPinchMeasuredTooWideCountsToo() {
        fun run(gaps: List<Int>, flat: Double): List<String> { val g = PinchGate(); val out = ArrayList<String>(); val p = Fake.look(0, "pinch").points!!.copyOf(); p[8] = p[16] + flat * hypot(p[0] - p[18], p[1] - p[19]); p[9] = p[17]
            gaps.forEachIndexed { i, mm -> val w = Fake.shape("pinch"); for (k in 0..2) w[12 + k] = w[24 + k]; w[14] += mm / 1000.0; g.step(p, w, 1000 + i * 35L)?.let { out.add("$it $i") } }; return out }
        val real = listOf(66, 65, 68, 70, 71, 70, 69, 69, 68, 61, 59, 52, 50, 43, 38, 35, 35, 32, 36, 38, 41, 39, 37, 36, 29, 20, 6, 10, 13, 7, 9, 18, 32, 39, 42, 42)
        val got = run(real, 0.12); assertEquals("$got", listOf("DOWN", "UP"), got.map { it.split(' ')[0] }); assertTrue("$got", got[0].split(' ')[1].toInt() in 14..17)
        assertTrue("seen apart in the picture: later, as before", run(real, 0.4)[0].split(' ')[1].toInt() >= 24)
        assertTrue("a hand at rest", run(List(60) { 36 + it % 3 }, 0.12).isEmpty())
        assertTrue("fingers slowly sinking", run((0..80).map { 60 - it * 24 / 80 }, 0.2).isEmpty())
    }

    /** From pointing to a pinch in n looks, the palm still or moving (metres a look): how far from where you pointed it lands. */
    private fun closes(n: Int, step: Double = 0.0): Double {
        val r = Run(); r.pose("point", 14); val x = r.h.pointer.x; val y = r.h.pointer.y; var hand = 0.0; var i = 0
        r.go(n) { i++; hand += step; val a = Fake.look(it, "point", hand); val b = Fake.look(it, "pinch", hand); val k = i.toDouble() / n
            HandLook(a.taken, DoubleArray(42) { j -> a.points!![j] * (1 - k) + b.points!![j] * k }, DoubleArray(63) { j -> a.shape!![j] * (1 - k) + b.shape!![j] * k }, 90, tall = 0.3) }
        r.pose("pinch", 2, hand); assertEquals(listOf(HandPointer.Event.DOWN), r.events)
        return hypot(r.h.pointer.x - x - kotlin.math.atan(hand / 0.45) * HandPointer.POINTS, r.h.pointer.y - y)
    }
    @Test fun closingTheFingersDoesNotMoveTheCursor() {
        for (n in listOf(2, 4, 6, 9, 12)) { val d = closes(n); println("closing in $n looks: $d points off"); assertTrue("in $n looks: $d", d < 5) }
        val d = closes(8, 0.004); assertTrue("moving on meanwhile: $d", d < 18)
    }

    /** A minute and a half of the user's hand (29 December 2026, version 0.12.1): mm between the tips / in the picture. [ and ]: seen then. */
    private fun recorded(file: String): Map<String, Int> {
        val g = PinchGate(); var t = 1000L; var old = 0; var new = 0; var held = 0; val text = StringBuilder()
        for (row in javaClass.getResource("/$file.txt")!!.readText().trim().lines()) {
            text.append(row.substringBefore(' ')).append(' ')
            for (x in row.split(' ').drop(1)) {
                if (x == "[") { old++; text.append("( "); continue }; if (x == "]") { text.append(") "); continue }
                val mm = x.substringBefore('/').toInt(); val f = x.substringAfter('/', "").toIntOrNull()?.div(100.0) ?: (mm * 0.0135)
                val w = Fake.shape("pinch"); for (k in 0..2) w[12 + k] = w[24 + k]; w[14] += mm / 1000.0
                val p = Fake.look(0, "pinch").points!!; p[8] = p[16] + f * hypot(p[0] - p[18], p[1] - p[19]); p[9] = p[17]
                held = if (g.on) held + 1 else 0; g.sliding = held > 10      // (the long ones were scrolls)
                when (g.step(p, w, t)) { PinchGate.Turn.DOWN -> { new++; text.append("[ ") }; PinchGate.Turn.UP -> text.append("] "); null -> Unit }; t += 33
                text.append(x).append(' ')
            }
            text.append('\n')
        }
        println("$file: $old pinches seen before, $new now\n$text")
        return text.lines().associate { it.substringBefore(' ') to it.count { c -> c == '[' } }
    }
    @Test fun aRealMinute() {
        val rows = recorded("pinches")
        for ((at, n) in listOf("09:06" to 6, "09:07" to 3, "09:11" to 2, "08:31" to 1, "08:33" to 1, "08:54" to 1, "09:20" to 1)) assertTrue("$at: ${rows[at]}", rows[at]!! >= n)
        for (at in listOf("08:28", "08:30", "08:34", "08:38", "08:41", "08:44", "08:46", "08:48", "08:52", "08:55", "09:01", "09:04", "09:16", "09:24", "09:26")) assertEquals("nothing pinched at $at", 0, rows[at])
    }
    @Test fun anotherRealMinute() {
        val rows = recorded("pinches2")
        assertEquals("a hand on its way to crossed fingers", 0, rows["19:22"]); assertEquals("hidden from the side", true, rows["19:06"]!! <= 3)
        for (at in listOf("18:25", "18:42", "18:45", "18:56", "19:30", "19:45", "19:58", "20:05")) assertEquals("nothing pinched at $at", 0, rows[at] ?: 0)
    }

    /** Version 0.12.3: fingers near each other for two seconds, never together; and a keyboard being let go of. */
    @Test fun aThirdRealMinute() {
        val rows = recorded("pinches3"); assertEquals("only resting near each other", 0, rows["27:27"])
        for (at in listOf("27:09", "27:11", "27:12", "27:13")) assertTrue("keys at $at: ${rows[at]}", rows[at]!! >= 3)
        val mm = listOf(66, 60, 48, 37, 26, 23, 14, 21, 13, 23, 12, 21, 11, 23, 11, 12, 10, 16, 28, 36, 41, 42, 45, 45, 46, 47, 46, 48); val got = gate(mm, carry = true)
        assertTrue("let go of soon: $got", got.last().startsWith("UP") && got.last().split(' ')[1].toInt() <= 21)
        assertEquals("one wrong look doesn't drop it", 1, gate(listOf(66, 60, 48, 37, 26, 21, 14, 25, 17, 40, 24, 19, 17, 42, 25, 18, 30, 24), carry = true).size)
    }

    @Test fun realTaps() {
        var saved = 0; var most = 0
        for (row in taps) {
            var old = 0; val gaps = ArrayList<Int>()
            for (w in row.split(' ')) if (w[0] == ']') old = gaps.size else if (w[0] != '[') gaps.add(w.toInt())
            val got = gate(gaps); assertEquals("one tap, not more or less: $row -> $got", listOf("DOWN", "UP"), got.map { it.split(' ')[0] })
            val s = old - got[1].split(' ')[1].toInt(); assertTrue("later than before: $row -> $got", s >= 0); saved += s; most = maxOf(most, s)
        }
        println("let go sooner by ${saved * 35 / taps.size} ms, at most ${most * 35}")
    }

    @Test fun whatIsHeldStaysHeld() {
        val start = listOf(66, 60, 48, 37, 26); val real = start + listOf(15, 11, 8, 9, 8, 10, 7, 8, 5, 7, 15, 8, 11, 8, 12, 6, 3, 8, 8)
        assertEquals("a real hand holding", 1, gate(real).size); assertEquals(1, gate(real, slide = true).size)
        val loose = start + listOf(12, 11, 12, 19, 25, 19, 12, 20, 26, 18, 11); assertEquals("a loose grip goes on scrolling", 1, gate(loose, slide = true).size)
        for (shaky in listOf(listOf(20, 17, 10, 27, 19, 16, 13, 12, 10, 8, 9), listOf(11, 11, 15, 23, 9, 13, 10, 5), listOf(15, 7, 15, 23, 17, 13, 14, 12), listOf(14, 10, 14, 10, 11, 12, 19, 21, 13, 21, 17, 9, 10)))
            assertEquals("a real hand, one look wrong: $shaky", 1, gate(start + shaky).size)
        val wide = start + listOf(12, 11, 13, 25, 34, 40, 44, 40, 35, 30); assertEquals("what's carried isn't dropped at once", 1, gate(start + listOf(12, 11, 13, 25, 34, 40, 38, 25, 14, 12), carry = true).size); assertEquals("but fingers that stay apart let go", 2, gate(wide, carry = true).size)
        assertEquals("a scroll ends too", "UP 9", gate(wide, slide = true).last())
        assertEquals("fingers that stay near aren't a second tap", 2, gate(start + listOf(12, 11, 13, 25, 27, 26, 25, 24, 23, 24, 25, 24, 23, 24)).size)
    }

    @Test fun sensorToScreen() {
        val c = CameraAngle.of(1000.0, 1000.0, 500.0, 375.0, 1000.0, 750.0, 90, 4 / 3.0); val o = DoubleArray(2)
        c.onScreen(1.0, 0.0, 90, 90, o, 0); assertEquals("phone on its left side: the sensor's picture is upright", 0.5, o[0], 1e-9); assertEquals(-0.375, o[1], 1e-9)
        c.onScreen(1.0, 0.0, 90, 270, o, 0); assertEquals(-0.5, o[0], 1e-9); assertEquals(0.375, o[1], 1e-9)
        val f = CameraAngle.of(1000.0, 1000.0, 500.0, 375.0, 1000.0, 750.0, 270, 4 / 3.0)
        f.onScreen(1.0, 0.0, 270, 270, o, 0); assertEquals(0.5, o[0], 1e-9); assertEquals(-0.375, o[1], 1e-9)
    }

    @Test fun theThinStylesStrip() {
        val w = WebWindow(0.65, 1.4); w.thin = true; val all = WebWindow.ON_STRIP; fun at(p: WebWindow.Part) = w.part(WebWindow.W / 2.0 + w.buttonX(p), WebWindow.H / 2.0 + w.buttonY(p))
        for (p in all) assertFalse("$p: not there yet", at(p) == p); assertEquals(WebWindow.Part.DOT, at(WebWindow.Part.DOT)); assertEquals(WebWindow.Part.HANDLE, w.part(1020.0, w.grabY))
        w.tools.to = 1.0; for (p in all + WebWindow.Part.DOT) assertEquals(p, at(p)); assertEquals("the bar made room", WebWindow.Part.HANDLE, w.part(1020.0, w.grabY)); assertTrue(w.grabY < WebWindow.BELOW + WebWindow.H / 2)
        for ((a, b) in all.zipWithNext()) assertTrue("$a, $b: air between them", w.buttonX(b) - w.buttonX(a) >= 2 * WebWindow.THIN_R + 20)
        assertEquals("no border", WebWindow.Part.NONE, w.part(-30.0, 500.0)); assertEquals("its upper edge", WebWindow.Part.BAR, w.part(960.0, -40.0)); assertEquals(WebWindow.Part.PAGE, w.part(10.0, 300.0)); assertEquals(WebWindow.Part.NONE, w.part(WebWindow.W + 92.0, 490.0))
    }

    @Test fun windowAndPageTouch() {
        val w = WebWindow(0.65, 1.4); w.put(0.5, 0.2); val eye = doubleArrayOf(0.0, 0.0, 0.0)
        assertTrue(w.meet(eye, w.middle)); assertEquals(WebWindow.W / 2.0, w.u, 1e-6); assertEquals(WebWindow.H / 2.0, w.v, 1e-6)
        for (p in listOf(WebWindow.Part.BACK, WebWindow.Part.RELOAD, WebWindow.Part.BIGGER, WebWindow.Part.SMALLER, WebWindow.Part.CLOSE)) assertEquals(p, w.part(WebWindow.W / 2.0 + w.buttonX(p), WebWindow.H / 2.0 + w.buttonY(p)))
        assertEquals(WebWindow.Part.BAR, w.part(1056.0, 1164.0)); assertEquals(WebWindow.Part.HANDLE, w.part(960.0, 1232.0))
        assertEquals(WebWindow.Part.PAGE, w.part(10.0, 300.0)); assertEquals(WebWindow.Part.NONE, w.part(-1.0, 300.0)); assertEquals(WebWindow.Part.NONE, w.part(20.0, 1164.0))
        val d = DoubleArray(3); HandPointer.direction(-0.5 * HandPointer.POINTS, -0.2 * HandPointer.POINTS, d); w.meet(eye, d); assertEquals(WebWindow.W / 2.0, w.u, 1e-6); assertEquals(WebWindow.H / 2.0, w.v, 1e-6)
        // The same place on the curved sheet from anywhere in the head
        w.put(0.0, 0.0); val a = 0.3; val at = doubleArrayOf(kotlin.math.sin(a) * 1.4, 0.1, -kotlin.math.cos(a) * 1.4); val from = doubleArrayOf(0.04, 0.02, -0.08)
        assertTrue(w.meet(from, DoubleArray(3) { at[it] - from[it] })); assertEquals(WebWindow.W / 2 + a * 1.4 / w.scale, w.u, 1e-6); assertEquals(WebWindow.H / 2 - 0.1 / w.scale, w.v, 1e-6)
        val log = ArrayList<String>(); fun touch() = PageTouch({ k, u, v, _ -> log.add("$k ${u.toInt()} ${v.toInt()}") }, 100.0, 100.0, 0)
        touch().run { move(120.0, 130.0, 16); assertTrue(end(false, 32)) }; assertEquals("a tap", listOf("DOWN 100 100", "UP 100 100"), log); log.clear()
        touch().run { move(150.0, 180.0, 16, opening = true); assertTrue(end(false, 32)) }; assertEquals("opening the fingers isn't a scroll", listOf("DOWN 100 100", "UP 100 100"), log); log.clear()
        touch().run { for (i in 1..60) move(100.0, 100.0 - minOf(i, 20) * 10, i * 16L); end(false, 976) }
        assertEquals("no jump at the start, then all the way", "UP 100 ${(100 - (200 - PageTouch.SLIP) * PageTouch.GAIN).toInt()}", log.last()); assertTrue(log[1], log[1].split(' ')[2].toInt() > 90); log.clear()
        touch().run { move(100.0, 0.0, 16); assertTrue(end(true, 32)) }; assertTrue(log.last().startsWith("CANCEL"))
    }

    @Test fun twoFingersApartAndCrossed() {
        for ((pose, looks) in listOf("two" to 20, "crossed" to 12, "crossed sideways" to 22)) {
            fun held(r: Run) = if (pose == "two") r.h.twoHeld else r.h.crossHeld
            val r = Run(); r.pose("point", 25); r.pose(pose, looks / 2); assertFalse("too short", held(r)); r.pose(pose, looks / 2 + 4); assertTrue(pose, held(r))
            assertFalse(r.h.palmHeld || r.h.fistHeld || (if (pose == "two") r.h.crossHeld else r.h.twoHeld)); r.h.twoTaken(); r.h.crossTaken()
            r.pose(pose, 60); assertFalse("once", held(r)); r.pose("fist", 60); assertFalse("a fist right after it doesn't count", r.h.fistHeld)
            r.pose("point", 20); r.pose(pose, looks + 4); assertTrue("again", held(r)); assertTrue(r.events.isEmpty())
        }
        for (other in listOf("point", "fist", "open", "back", "pinch", "together", "point sideways", "open sideways", "fist sideways")) { val r = Run(); r.pose("point", 25); r.pose(other, 60); assertFalse(other, r.h.twoHeld || r.h.crossHeld) }
        run { val r = Run(); r.pose("point", 25); r.pose("two sideways", 60); assertFalse("a V from the side closes nothing", r.h.crossHeld) }
        val r = Run(); r.pose("point", 25); for (i in 1..40) r.pose("two", 1, x = i * 0.02); assertFalse("on its way", r.h.twoHeld)
    }

    @Test fun crossedFingersSeenOnlyNowAndThen() {
        // (sideways the model often takes the bent fingers for straight ones: like a flat hand from its edge)
        fun run(share: Int, other: String, of: Int = 10): Boolean { val r = Run(); r.pose("point", 25); for (i in 0 until 60) r.pose(if (i * 7 % of < share) "crossed sideways" else other, 1); return r.h.crossHeld }
        assertTrue("half of them", run(5, "flat sideways")); assertFalse("one in five", run(2, "flat sideways")); assertFalse("a flat hand", run(0, "flat sideways")); assertFalse("others speak against it", run(5, "point sideways"))
    }

    /** The user's window fell though the fingers stayed together: one look said 59 mm, the next 21 (30 December 2026, in the box). */
    @Test fun oneWrongLookDropsNothing() {
        // tips so far apart (m), and in the picture so far against the palm
        fun run(looks: List<Pair<Double, Double>>): Int? {
            val g = PinchGate(); for (i in 0..5) Fake.shape("point").let { w -> g.step(DoubleArray(42).also { p -> p[19] = 1.0; p[16] = .7 }, w, i * 33L) }
            for ((i, l) in looks.withIndex()) {
                val w = Fake.shape("pinch"); val p = DoubleArray(42); p[19] = 1.0; p[16] = l.second
                w[24] = w[12] + l.first; w[25] = w[13]; w[26] = w[14]
                val e = g.step(p, w, 200 + i * 33L); if (e == PinchGate.Turn.DOWN) g.carrying = true; if (e == PinchGate.Turn.UP) return i
            }
            return null
        }
        val held = List(6) { .018 to .15 }
        assertEquals(null, run(held + (.059 to .24) + (.039 to .20) + (.021 to .15) + held))
        assertEquals("opened as usual: at once", 6, run(held + (.062 to .7) + (.07 to .8)))
        assertTrue("opened, but it hardly shows", run(held + List(5) { .062 to .25 })!! <= 8)
    }

    @Test fun theUpperEdgeCanBeHeldToo() {
        val w = WebWindow(0.8, 2.0); assertEquals(WebWindow.Part.BAR, w.part(300.0, -40.0)); assertEquals(WebWindow.Part.PAGE, w.part(300.0, 2.0)); assertEquals(WebWindow.Part.NONE, w.part(300.0, -120.0))
    }
    @Test fun threeFingers() {
        for (pose in listOf("point", "pinch", "two", "horns", "crossed", "flat", "together", "fist", "open", "back")) assertFalse(pose, Hand.three(Fake.shape(pose)))
        val l = Fake.look(0, "three"); assertTrue(Hand.three(l.shape!!)); assertFalse(Hand.two(l.shape)); assertFalse(Hand.horns(l.shape)); assertFalse(Hand.palm(l.points!!, l.shape, false, DoubleArray(4)))
        val r = Run(); r.pose("point", 25); r.pose("three", 20); assertTrue(r.h.threeHeld); assertFalse(r.h.twoHeld || r.h.hornsHeld || r.h.palmHeld); r.h.threeTaken(); r.pose("three", 40); assertFalse("once", r.h.threeHeld)
        r.pose("fist", 25); assertFalse("closing the hand after it means nothing", r.h.fistHeld)
    }
}
