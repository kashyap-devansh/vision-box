package io.github.kashyapdevansh.swapnaut.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTest {
    private fun running(every: Long = 33): Pair<Watch, Long> { val w = Watch(); w.anew(1000); var t = 1500L; repeat(200) { w.came(t); assertFalse(w.frame(t + 16)); t += every }; return w to t - every }

    /** As it was (audit X02): one picture once, and the room counted as live for ever. */
    @Test fun aFrozenRoomIsNoticed() { val (w, t) = running(); assertFalse(w.frame(t + 240)); assertTrue(w.frame(t + 267)); assertTrue(w.frame(t + 60_000)) }
    @Test fun severalPicturesMakeItGoodAgain() {
        val (w, t) = running(); var now = t + 400; w.frame(now); w.came(now); assertTrue("one isn't enough", w.frame(now)); now += 3000; w.came(now); assertTrue("nor another much later", w.frame(now))
        repeat(4) { now += 33; w.came(now) }; assertFalse(w.frame(now))
    }
    @Test fun aSlowCameraInTheDarkIsNoFault() { val (w, t) = running(100); assertFalse(w.frame(t + 400)); assertTrue(w.frame(t + 600)) }
    @Test fun theFirstPictureMayTakeAWhile() { val w = Watch(); assertFalse("not begun", w.frame(99_999)); w.anew(1000); assertFalse(w.frame(5900)); assertTrue(w.frame(6100)); w.anew(7000); assertFalse(w.frame(7100)) }

    @Test fun aHundredShortPressesNeverLeave() { val h = Hold(); var t = 0L; repeat(100) { assertTrue(h.down(24, t)); assertNull(h.far(t + 300)); t += 100L + it * 3; assertEquals(24, h.up(24, t)); assertNull(h.far(t + 5000)); t += 50 } }
    @Test fun heldLongEnoughItLeaves() {
        val h = Hold(); h.down(25, 0); assertFalse("the other key meanwhile", h.down(24, 100)); assertNull(h.up(24, 200)); assertEquals(0.5, h.far((Hold.SHORT + Hold.LONG) / 2)!!, 0.01); assertEquals(1.0, h.far(Hold.LONG)!!, 0.0); assertTrue("within two seconds", Hold.LONG < 2000)
        assertNull("let go half way: nothing at all", h.up(25, 1000)); assertNull(h.far(2000))
    }
}
