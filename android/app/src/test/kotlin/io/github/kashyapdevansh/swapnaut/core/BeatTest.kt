package io.github.kashyapdevansh.swapnaut.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When to draw, and how evenly the pictures came. */
class BeatTest {
    /** So many pictures a second with a screen of hz, after it has settled; shake: calls come a little early or late. */
    private fun drawn(hz: Int, shake: Long = 0): Pair<Int, Int> {
        val b = Beat(); val p = 1e9 / hz; var n = 0; var missed = 0
        for (i in 1..3 * hz) { val t = 1_000_000_000L + (i * p).toLong() + (if (i % 2 == 0) shake else -shake); val d = b.call(t); if (i > 2 * hz && d) { n++; missed += b.missed } }
        return n to missed
    }

    @Test fun everyScreenGetsAtLeastSixty() {
        for ((hz, want) in listOf(60 to 60, 72 to 72, 90 to 90, 120 to 60, 144 to 72)) for (shake in listOf(0L, 400_000L)) {
            val (n, missed) = drawn(hz, shake); assertEquals("$hz", want.toDouble(), n.toDouble(), 1.0); assertEquals("$hz missed", 0, missed)
        }
    }
    @Test fun whatIsLeftOutOnPurposeIsNotMissed() {
        val b = Beat(); var t = 1_000_000_000L; for (i in 1..40) { t += 8_333_333; b.call(t) }
        assertEquals(2, b.each); assertEquals(0, b.missed)
    }
    @Test fun missedPicturesAreCounted() {
        val b = Beat(); val p = Beat.USUAL; var t = 1_000_000_000L; for (i in 1..20) { t += p; assertTrue(b.call(t)) }
        t += 2 * p; b.call(t); assertEquals(1, b.missed); t += 3 * p; b.call(t); assertEquals(2, b.missed); t += p; b.call(t); assertEquals(0, b.missed)
        // (away for a while: nobody was drawing)
        t += 5_000_000_000L; b.call(t); assertEquals(0, b.missed); b.anew(); t += 3 * p; b.call(t); assertEquals(0, b.missed)
    }
    @Test fun aScreenThatChangesIsFollowed() {
        val b = Beat(); var t = 1_000_000_000L; for (i in 1..30) { t += Beat.USUAL; b.call(t) }
        for (i in 1..30) { t += 11_111_111; b.call(t) }; assertEquals(11_111_111L, b.step)
        for (i in 1..30) { t += Beat.USUAL; b.call(t) }; assertEquals(Beat.USUAL, b.step); t += Beat.USUAL; assertTrue(b.call(t))
    }
    @Test fun theOneThatWasLateIsSeen() {
        val p = Pace(); repeat(99) { p.add(16) }; p.add(50, 2)
        assertEquals(16L, p.at(.5)); assertEquals(16L, p.at(.99)); assertEquals(50L, p.at(1.0)); assertEquals(2, p.missed); p.clear(); assertEquals(0L, p.at(.5))
        val few = Pace(4); repeat(9) { few.add(1) }; assertEquals(4, few.n); assertFalse(few.at(1.0) != 1L)
    }
    /** The moment a picture is seen doesn't move with what's done before it's drawn. */
    @Test fun workBeforeDrawingMovesNothing() {
        val sleep = 7_000_000_000_000L; val seen = 500_000_000L
        for (work in listOf(0L, 3_000_000L, 6_000_000L, 12_000_000L)) { val t0 = 480_000_000L; val ahead = Clock.ahead(t0, t0 + 300 + sleep, t0 + 600); assertEquals("$work", seen + sleep, seen + ahead) }
    }
}
