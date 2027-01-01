package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** One look of the hand model at one picture. */
class HandLook(
    /** When the picture was taken (elapsedRealtimeNanos). */
    val taken: Long,
    /** 21 points as tangents, x to the right and y down, with the screen's picture upright. Null: no hand. */
    val points: DoubleArray?,
    /** The hand's shape in metres, 21 times x (right), y (down), z (away). */
    val shape: DoubleArray?,
    /** How the screen's picture was turned in the phone then: 0, 90, 180, 270. */
    val rotation: Int,
    /** A fingertip that pinches is at the edge of the picture. */
    val cut: Boolean = false,
    /** The hand's height, as part of the picture's. */
    val tall: Double = 0.0,
    /** Another hand in the same picture. */
    val second: HandLook? = null,
    /** A left hand. */
    val left: Boolean = false,
)

object Hand {
    val BONES = intArrayOf(0, 1, 1, 2, 2, 3, 3, 4, 0, 5, 5, 6, 6, 7, 7, 8, 5, 9, 9, 10, 10, 11, 11, 12, 9, 13, 13, 14, 14, 15, 15, 16, 13, 17, 17, 18, 18, 19, 19, 20, 0, 17)

    /** Where the hand is, in metres from the camera (x right, y down, z away): the place from which its shape gives just these
     *  points. Each point says  shape + place  lies on its line of sight; that's 42 equations for 3 numbers (least squares).
     *  False: it can't be told. */
    fun place(p: DoubleArray, w: DoubleArray, out: DoubleArray): Boolean {
        // x - u z = u wz - wx,  y - v z = v wz - wy
        var su = 0.0; var sv = 0.0; var s2 = 0.0; var bx = 0.0; var by = 0.0; var bz = 0.0
        for (i in 0..20) {
            val u = p[i * 2]; val v = p[i * 2 + 1]
            val a = u * w[i * 3 + 2] - w[i * 3]; val b = v * w[i * 3 + 2] - w[i * 3 + 1]
            su += u; sv += v; s2 += u * u + v * v; bx += a; by += b; bz -= u * a + v * b
        }
        val d = s2 - (su * su + sv * sv) / 21
        if (d < 1e-6) return false
        val z = (bz + (su * bx + sv * by) / 21) / d
        if (!z.isFinite() || z < 0.02 || z > 3) return false
        out[0] = (bx + su * z) / 21; out[1] = (by + sv * z) / 21; out[2] = z
        return true
    }

    /** Bones as long as a hand's? */
    fun believable(p: DoubleArray, w: DoubleArray): Boolean {
        for (v in p) if (!v.isFinite()) return false
        for (v in w) if (!v.isFinite()) return false
        val palm = PinchGate.gap(w, 0, 9); val finger = PinchGate.gap(w, 5, 8)
        return palm in 0.045..0.14 && finger in 0.015..0.12
    }

    /** How much this is an open hand with its palm to you. out: facing (1: the palm, -1: the back), how broad it's seen, how
     *  stretched the least stretched finger is (a bent one: under 1), and from thumb to index (m).
     *  Pointing with a loose hand looks much like it. Recorded: palms meant so faced 0.93 and more with the thumb 7 to 12 cm
     *  away; pointing 0.7 to 0.82 with 3 to 5 cm. */
    fun palm(p: DoubleArray, w: DoubleArray, left: Boolean, out: DoubleArray): Boolean {
        val ux = p[18] - p[0]; val uy = p[19] - p[1]; val sx = p[34] - p[10]; val sy = p[35] - p[11]
        val side = (ux * sy - uy * sx) / (hypot(ux, uy) * hypot(sx, sy)).coerceAtLeast(1e-9)
        out[0] = if (left) side else -side; out[1] = hypot(sx, sy) / hypot(ux, uy).coerceAtLeast(1e-9); out[3] = PinchGate.gap(w, 4, 8)
        out[2] = 9.0; for (i in 8..20 step 4) out[2] = minOf(out[2], PinchGate.gap(w, i, 0) / PinchGate.gap(w, i - 2, 0).coerceAtLeast(1e-6))
        return out[0] > 0.87 && out[1] > 0.45 && out[2] > 1.08 && out[3] > 0.065
    }

    /** How stretched a finger is (its tip's number): a straight one over 1.1, a bent one under 1. */
    private fun stretch(w: DoubleArray, tip: Int) = PinchGate.gap(w, tip, 0) / PinchGate.gap(w, tip - 2, 0).coerceAtLeast(1e-6)

    /** Index and middle finger up and apart, the other two bent. */
    fun two(w: DoubleArray) = stretch(w, 8) > 1.12 && stretch(w, 12) > 1.12 && stretch(w, 16) < 1.03 && stretch(w, 20) < 1.03 &&
        side(w) > 0.032 && PinchGate.gap(w, 4, 8) > 0.05

    /** Index, middle and ring finger up, the little one bent, wherever the thumb is: the cinema's controls. */
    fun three(w: DoubleArray) = stretch(w, 8) > 1.10 && stretch(w, 12) > 1.10 && stretch(w, 16) > 1.09 && stretch(w, 20) < 1.04

    /** Index and little finger up, the two between them bent, wherever the thumb is: your room as it is, for walking.
     *  The user's in the box (1 January 2027): 1.27 0.64 0.59 1.29. What counts is how far the two stand out above the others: no finger bends all the way beside a stretched one */
    fun horns(w: DoubleArray): Boolean {
        val up = minOf(stretch(w, 8), stretch(w, 20)); val bent = maxOf(stretch(w, 12), stretch(w, 16))
        return up > 1.06 && bent < 1.08 && up - bent > 0.12 && PinchGate.gap(w, 8, 20) > 0.04
    }

    /** How far the middle finger's tip is on its own side of the index's (m): about 0.02 side by side, 0.05 apart, under 0 crossed. */
    fun side(w: DoubleArray): Double {
        var d = 0.0; var l = 0.0; for (k in 0..2) { val a = w[27 + k] - w[15 + k]; d += (w[36 + k] - w[24 + k]) * a; l += a * a }
        return d / sqrt(l).coerceAtLeast(1e-6)
    }
    /** Middle and index finger up and crossed, the other two bent (Gojo's Domain Expansion): 3 clearly, 2 yes, 1 it could be, 0 no.
     *  Recorded from the flat side: side() -0.013 to 0.004. With the hand turned sideways one finger hides the other, so it's
     *  enough that they're close; and the bent ones are hidden too: there the model guesses, and says "yes" only now and then. */
    fun crossed(p: DoubleArray, w: DoubleArray): Int {
        if (stretch(w, 8) < 1.08 || stretch(w, 12) < 1.08 || PinchGate.gap(w, 8, 12) > 0.035) return 0
        val flat = broad(p) > 0.5; val least = maxOf(stretch(w, 16), stretch(w, 20)); val bent = least < 1.05
        // (in the box the user's took two seconds: crossed, but measured 1.05 to 1.10, or a few mm to the wrong side)
        if (flat && least < 1.10 && side(w) < 0.012 && !(bent && side(w) < 0.006)) return 2
        return if (bent && side(w) < if (flat) 0.006 else 0.028) (if (flat) 3 else 2) else if (flat) 0 else 1
    }
    /** How broad the palm is seen, against its length: under 0.4 from its edge. */
    fun broad(p: DoubleArray) = hypot(p[34] - p[10], p[35] - p[11]) / hypot(p[18] - p[0], p[19] - p[1]).coerceAtLeast(1e-9)
    /** One look for the numbers, in hundredths: ring and little finger, the less stretched of the other two, how broad; and mm between the tips. */
    fun raw(p: DoubleArray, w: DoubleArray) = " %.0f/%.0f/%.0f/%.0f/%.0f".format(java.util.Locale.ROOT, stretch(w, 16) * 100, stretch(w, 20) * 100, minOf(stretch(w, 8), stretch(w, 12)) * 100, broad(p) * 100, PinchGate.gap(w, 8, 12) * 1000)

    /** For the numbers: how stretched the four fingers are, and side(). */
    fun fingers(w: DoubleArray) = " fingers %.2f %.2f %.2f %.2f side %.3f tips %.3f".format(java.util.Locale.ROOT, stretch(w, 8), stretch(w, 12), stretch(w, 16), stretch(w, 20), side(w), PinchGate.gap(w, 8, 12))

    fun far(a: DoubleArray, b: DoubleArray) = sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]))
}

/* A sign made with the hand: it counts once, when it was held long enough and still (a hand on its way somewhere doesn't mean
   it); then not again until it was gone. */
class Sign(private val hold: Long, private val still: Double = 0.08) {
    private var since = 0L; private var seen = 0L; private var done = false; private val from = DoubleArray(3)
    /** Seen just now, or a moment ago. */
    fun on(now: Long) = since != 0L && now - seen <= GONE
    /** True once. at: where the hand is. */
    fun step(shown: Boolean, at: DoubleArray, now: Long): Boolean {
        if (!shown) { if (now - seen > GONE) lost(); return false }
        seen = now
        if (since == 0L || !done && hypot(at[0] - from[0], at[1] - from[1]) > still) { since = now; at.copyInto(from) }
        if (done || now - since < hold) return false
        done = true; return true
    }
    fun lost() { since = 0; done = false }
    private companion object { const val GONE = 250L }
}

/* A sign the model only sees now and then: counts when, over the whole time, hardly a look spoke against it and enough of them
   were sure; or sooner, when every look is clear. Once, until it was gone. */
class Votes(private val clear: Long, private val hold: Long) {
    private val times = LongArray(MANY); private val what = IntArray(MANY); private var n = 0; private var done = false; private var goneAt = 0L; private val from = DoubleArray(3)
    private var clearSince = 0L
    fun on(now: Long) = done && now - goneAt < 1000
    /** look: 3 clearly, 2 yes, 1 it could be, 0 no. at: where the hand is. */
    fun step(look: Int, at: DoubleArray, now: Long): Boolean {
        if (look > 0) goneAt = now else if (now - goneAt > 250) { lost(); return false }
        if (n == 0 || !done && hypot(at[0] - from[0], at[1] - from[1]) > 0.08) { n = 0; clearSince = 0; at.copyInto(from) }
        if (look < 3) clearSince = 0 else if (clearSince == 0L) clearSince = now
        if (!done && look == 3 && now - clearSince >= clear) { done = true; return true }
        if (n == MANY) { for (i in 1 until n) { times[i - 1] = times[i]; what[i - 1] = what[i] }; n-- }
        times[n] = now; what[n++] = look
        if (done || now - times[0] < hold) return false
        var all = 0; var yes = 0; var no = 0
        for (i in 0 until n) if (now - times[i] <= hold) { all++; if (what[i] >= 2) yes++ else if (what[i] == 0) no++ }
        if (all < 8 || no > all * 0.2 || yes < all * SURE) return false
        done = true; return true
    }
    fun lost() { n = 0; clearSince = 0; done = false }
    private companion object { const val MANY = 60; const val SURE = 0.4 }
}

/* From what the model sees to a cursor and pinches you can rely on. The cursor sits on the index fingertip, in the room: where
   the finger was when the picture was taken, not where you look since. Places in points: POINTS to the radian, x to the
   right, y down, from straight ahead of the world. */
class HandPointer {
    enum class Event { DOWN, UP, CANCEL }

    private val gate = PinchGate()
    var reach: Double get() = gate.reach; set(v) { gate.reach = v; otherGate.reach = v }
    val pointer = Input.Pointer()
    /** There is a hand, and it's trusted. */
    var visible = false; private set
    val pinching get() = gate.on
    /** Between thumb and index tip, in metres, as last seen. */
    val gap get() = gate.gap
    val flat get() = gate.flat
    var carrying by gate::carrying
    var sliding by gate::sliding
    /** On their way apart. Not when they stay like that: then it's only a looser grip. */
    var opening = false; private set
    /** How far the palm went since the fingers closed, in points. Closing and opening them moves the tips, not the palm: this
     *  tells a tap from a scroll. */
    var moved = 0.0; private set
    val moving get() = moved > MEANT
    /** Metres from you, calmed down. */
    var depth = 0.45; private set
    private val palm = DoubleArray(3); private val palm0 = DoubleArray(3); private var step = 0.0
    /** Held long enough to mean "everything back in front of me"; true once. */
    var fistHeld = false; private set
    /** An open palm held up long enough to mean "the apps, please"; true once. */
    var palmHeld = false; private set
    fun palmTaken() { palmHeld = false }
    /** Two fingers up: the windows away, or back. Crossed fingers: close them all. True once. */
    var twoHeld = false; private set
    var crossHeld = false; private set
    /** Index and little finger up: the room as large as for walking, or back. True once. */
    var hornsHeld = false; private set
    /** Three fingers up: the cinema's controls. True once. */
    var threeHeld = false; private set
    fun threeTaken() { threeHeld = false }
    fun hornsTaken() { hornsHeld = false }
    fun twoTaken() { twoHeld = false }
    fun crossTaken() { crossHeld = false }
    private val palmSign = Sign(PALM_HELD); private val twoSign = Sign(TWO_HELD); private val hornsSign = Sign(HORNS_HELD, 0.25); private val threeSign = Sign(TWO_HELD); private val crossSign = Votes(CROSS_CLEAR, CROSS_HELD)
    /** Too near the camera to tell a pinch. */
    var tooClose = false; private set
    /** Until when the cursor is held still after a pinch (ms). */
    var lockedUntil = 0L; private set
    /** Directions of the hand's points in the room, for drawing: 21 times x, y, z. */
    val room = DoubleArray(63)

    /** The other hand, while there are two: is it seen, and its points in the room as in `room`. */
    var other = false; private set
    val otherRoom = DoubleArray(63)
    /** Metres between two hands that both pinch; null: they don't. */
    val apart: Double? get() = if (gate.on && other && otherGate.on) Hand.far(at, otherAt).coerceAtLeast(0.04) else null
    private val otherGate = PinchGate(fists = false); private val otherAt = DoubleArray(3); private var otherSeen = 0L
    private val place1 = DoubleArray(3); private val place2 = DoubleArray(3)

    /** Which of the hands in a look is the one that points? The one nearest to where it was. Null: only the other one is there. */
    private fun mine(l: HandLook): HandLook? {
        val b = l.second; val pa = l.points; val sa = l.shape
        if (!placed || pa == null || sa == null || !Hand.place(pa, sa, place1)) return l
        if (b == null) return if (other && Hand.far(place1, otherAt) < Hand.far(place1, before)) null else l
        val pb = b.points; val sb = b.shape
        return if (pb != null && sb != null && Hand.place(pb, sb, place2) && Hand.far(place2, before) < Hand.far(place1, before)) b else l
    }
    private fun lookOther(l: HandLook?, q: DoubleArray, now: Long) {
        val pts = l?.points; val w = l?.shape
        if (l == null || pts == null || w == null || !Hand.believable(pts, w) || !Hand.place(pts, w, place1)) return
        val t = l.taken / 1_000_000
        if (other && Hand.far(place1, otherAt) > JUMP) { otherGate.lost(t); other = false }
        for (k in 0..2) otherAt[k] = if (other) otherAt[k] + (place1[k] - otherAt[k]) * 0.5 else place1[k]
        other = true; otherSeen = now
        for (i in 0..20) { Quat.rotate(q, pts[i * 2], -pts[i * 2 + 1], -1.0, v); for (k in 0..2) otherRoom[i * 3 + k] = v[k]; p[i * 2] = pts[i * 2] * POINTS; p[i * 2 + 1] = pts[i * 2 + 1] * POINTS }
        otherGate.step(p, w, t, allowed = !l.cut)
        otherGate.carrying = otherGate.on
    }

    /** When the picture was taken in which the last pinch, or its end, was seen (ms). */
    var turnedAt = 0L; private set
    /** Where the fingertip itself is: while the fingers close the pointer waits where you pointed before. */
    var tipX = 0.0; private set
    var tipY = 0.0; private set
    /** 0: fingers apart, 1: together. */
    val near get() = if (!visible) 0.0 else ((0.075 - gate.gap) / 0.05).coerceIn(0.0, 1.0)
    private val tip = TipFilter(1.2, 0.05, lead = 50.0)     // quicker than the website's: results come later here than the picture
    private val pose = Quat.identity(); private val v = DoubleArray(3); private val p = DoubleArray(42)
    private val at = DoubleArray(3); private val before = DoubleArray(3); private var placed = false
    private var good = 0; private var seenAt = 0L; private var takenAt = 0L
    private var upAt = 0L
    private var openSince = 0L; private var fistSince = 0L; private var fistDone = false
    private var down = false; private var lockX = 0.0; private var lockY = 0.0; private var refX = 0.0; private var refY = 0.0; private var haveRef = false
    private var offX = 0.0; private var offY = 0.0
    private var heldX = 0.0; private var heldY = 0.0   // the last place with the fingers closed
    private var last = 0L
    private val trailX = DoubleArray(TRAIL); private val trailY = DoubleArray(TRAIL); private val trailT = LongArray(TRAIL); private var trails = 0

    /** A new look. q: how the screen was turned in the room when the picture was taken; now: ms. Null: nothing changed. */
    fun look(both: HandLook, q: DoubleArray, now: Long): Event? {
        val l = mine(both)
        if (l == null) { lookOther(both, q, now); return null }
        lookOther(if (l === both) both.second else both, q, now)
        val pts = l.points; val w = l.shape; val t = l.taken / 1_000_000
        looks++; if (pts != null) found++; if (pts != null && w != null && !Hand.believable(pts, w)) odd++
        if (pts == null || w == null || !Hand.believable(pts, w)) { good = if (visible) good else 0; return null }   // (frame() lets go in time)
        if (Hand.place(pts, w, at)) {
            // Too far for one movement: it's another hand, or a mistake. Starts from nothing.
            if (placed && t - takenAt < 200 && Hand.far(at, before) > JUMP) { val e = forget(t); at.copyInto(before); takenAt = t; good = 1; return e }
            depth = if (placed) depth + (at[2] - depth) * 0.25 else at[2]
            at.copyInto(before); placed = true
        }
        takenAt = t; seenAt = now
        tooClose = l.tall > CLOSE; if (tooClose) nears++; if (l.cut) cuts++
        if (!visible) { if (++good < SURE) return null; visible = true; tip.reset(); trails = 0; offX = 0.0; offY = 0.0 }
        q.copyInto(pose)
        for (i in 0..20) {
            Quat.rotate(q, pts[i * 2], -pts[i * 2 + 1], -1.0, v)
            for (k in 0..2) room[i * 3 + k] = v[k]
            p[i * 2] = pts[i * 2] * POINTS; p[i * 2 + 1] = pts[i * 2 + 1] * POINTS
        }
        val turn = gate.step(p, w, t, allowed = !l.cut && !tooClose)
        if (turn != null) turnedAt = t
        for (k in 0..2) palm[k] = PALM.sumOf { room[it * 3 + k] }
        closing(t, turn, now)
        if (turn == PinchGate.Turn.DOWN) { palm.copyInto(palm0); moved = 0.0; step = 0.0 }
        else if (gate.on || turn != null) {
            val d = around(atan2(palm[0], -palm[2]) * POINTS, atan2(palm0[0], -palm0[2]) * POINTS) - atan2(palm0[0], -palm0[2]) * POINTS
            val e = (atan2(palm[1], hypot(palm[0], palm[2])) - atan2(palm0[1], hypot(palm0[0], palm0[2]))) * POINTS
            val far = hypot(d, e); moved = maxOf(moved, minOf(far, step)); step = far      // (two looks have to agree)
        }
        if (turn != null) tip.reset()       // the cursor changes from the index to the thumb, or back: no smearing in between
        val n = if (gate.on) 4 else 8       // while pinching the thumb, where the fingers meet, is steadier
        // Opening the fingers takes the thumb with it before the pinch is over: the cursor waits, so a tap stays a tap. Not for
        // long, or a loosely held pinch could move nothing
        if (!gate.opening) openSince = 0 else if (openSince == 0L) openSince = t
        opening = gate.opening && t - openSince <= OPENING
        if (!opening) tip.push(p[n * 2], p[n * 2 + 1], t.toDouble(), now.toDouble())
        val calm = !gate.on && turn == null && now - upAt > 600
        val cross = Hand.crossed(pts, w); if (cross >= 2) crosses++; w.copyInto(shape); if (cross > 0 || Hand.broad(pts) < 0.5) raws.append(Hand.raw(pts, w))
        if (crossSign.step(if (calm) cross else 0, at, now)) crossHeld = true
        if (twoSign.step(calm && Hand.two(w), at, now)) twoHeld = true
        if (hornsSign.step(calm && Hand.horns(w), at, now)) hornsHeld = true
        if (threeSign.step(calm && Hand.three(w), at, now)) threeHeld = true
        // (a fist often comes right after a sign: the hand has to open first)
        if (threeSign.on(now) || crossSign.on(now) || twoSign.on(now) || hornsSign.on(now)) { fistDone = true; fistSince = now }
        if (gate.fist) { if (fistSince == 0L) fistSince = now; if (!fistDone && now - fistSince >= FIST) { fistDone = true; fistHeld = true } } else { fistSince = 0; fistDone = false }
        if (gate.on || turn != null) upAt = now
        val isPalm = Hand.palm(pts, w, l.left, facts); tallest = l.tall; leftHand = l.left; if (isPalm) palms++
        if (palmSign.step(calm && isPalm, at, now)) palmHeld = true
        return when (turn) { PinchGate.Turn.DOWN -> Event.DOWN; PinchGate.Turn.UP -> Event.UP; null -> null }
    }

    /* Closing the fingers takes the fingertip with it, 3 or 4 cm: more than a key is wide. So from when they begin to close the
       cursor stays where it was, and goes only with the palm. */
    private val gaps = DoubleArray(LOOKS); private val when_ = LongArray(LOOKS); private val palmX = DoubleArray(LOOKS); private val palmY = DoubleArray(LOOKS); private var seen = 0
    private var shuts = false; private var shut = 0; private var fromX = 0.0; private var fromY = 0.0; private var fromPalmX = 0.0; private var fromPalmY = 0.0; private var lag = 100L
    private var aimX = 0.0; private var aimY = 0.0
    private fun closing(t: Long, turn: PinchGate.Turn?, now: Long) {
        if (seen == LOOKS) { for (a in listOf(gaps, palmX, palmY)) System.arraycopy(a, 1, a, 0, LOOKS - 1); System.arraycopy(when_, 1, when_, 0, LOOKS - 1); seen-- }
        val i = seen++; gaps[i] = gate.gap; when_[i] = t; palmX[i] = atan2(palm[0], -palm[2]) * POINTS; palmY[i] = -atan2(palm[1], hypot(palm[0], palm[2])) * POINTS
        if (i > 0) palmX[i] = around(palmX[i], palmX[i - 1])
        if (gate.on && turn == null || turn == PinchGate.Turn.UP) { shuts = false; if (turn != null) seen = 0; return }
        var wide = 0.0; for (k in 0 until seen) wide = maxOf(wide, gaps[k])
        if (wide < 0.045 || gate.gap > wide * 0.75) { shuts = false; shut = 0; return }
        // (fingers that only rest nearer than before aren't closing: then you're pointing again)
        if (++shut > 9) { shuts = false; return }
        if (!shuts) {
            var k = seen - 1; while (k > 0 && gaps[k] < wide * 0.88) k--
            shuts = true; before(minOf(when_[k] + lag, now - BACK)); fromX = lockX; fromY = lockY; fromPalmX = palmX[k]; fromPalmY = palmY[k]
        }
        // (a tap shakes the palm a little too)
        val dx = palmX[i] - fromPalmX; val dy = palmY[i] - fromPalmY; val far = hypot(dx, dy); val part = if (far > SHAKE) (far - SHAKE) / far else 0.0
        aimX = fromX + dx * part; aimY = fromY + dy * part
    }

    // For the numbers: since the last report, how many looks, with a hand, with one that can't be, and with a palm; and the last hand's facts
    private var looks = 0; private var found = 0; private var odd = 0; private var palms = 0; private var crosses = 0; private var nears = 0; private var cuts = 0; private val raws = StringBuilder(); private var tallest = 0.0; private var leftHand = false; private val facts = DoubleArray(4); private val shape = DoubleArray(63)
    fun report(): String {
        val s = "hand $found/$looks odd $odd near $nears cut $cuts palm $palms cross $crosses".let { if (found == odd) it else it + " (%s faces %.2f broad %.2f stretched %.2f thumb %.3f tall %.2f)".format(java.util.Locale.ROOT, if (leftHand) "left" else "right", facts[0], facts[1], facts[2], facts[3], tallest) + Hand.fingers(shape) + " raw$raws" }
        looks = 0; found = 0; odd = 0; palms = 0; crosses = 0; nears = 0; cuts = 0; raws.setLength(0); return s
    }

    fun fistTaken() { fistHeld = false }

    /** Every frame, before the event from look() is acted on. picture: when the camera picture on the screen was taken (ms).
     *  holding: something is being held, so a lost hand gets more patience. */
    fun frame(now: Long, picture: Long, holding: Boolean, event: Event?): Event? {
        if (other && now - otherSeen > OTHER) { other = false; otherGate.lost(now) }
        if (visible && now - seenAt > (if (holding && carrying) CARRY else if (holding) HOLD else KEEP)) {
            val opened = opening      // the hand went out of sight letting go: that's an end, not a mistake
            return if (forget(now) == null && !holding) null else if (opened) Event.UP else Event.CANCEL
        }
        if (!visible || !tip.on) return event
        tip.at(now.toDouble(), (picture - tip.t))
        Quat.rotate(pose, tip.outX / POINTS, -tip.outY / POINTS, -1.0, v)
        val x = around(atan2(v[0], -v[2]) * POINTS, pointer.x); val y = -atan2(v[1], hypot(v[0], v[2])) * POINTS
        val dt = (now - last).coerceIn(0, 100); last = now; if (!gate.on || event == Event.DOWN) { tipX = x; tipY = y }
        lag = (now - picture).coerceIn(0, 250)
        if (event == Event.DOWN) {
            // Closing the fingers moves the tip: what counts is where you pointed just before
            down = true; if (shuts) { lockX = around(aimX, pointer.x); lockY = aimY } else before(now - BACK); shuts = false; shut = 0; lockedUntil = now + LOCK; haveRef = false
        }
        if (down) {
            if (!haveRef) { refX = x; refY = y; haveRef = true }
            if (now < lockedUntil && !moving && step < SHAKE + 2) { offX = lockX - x; offY = lockY - y; pointer.x = lockX; pointer.y = lockY }
            else { if (lockedUntil > now) { offX = lockX - refX; offY = lockY - refY; lockedUntil = now }; pointer.x = x + offX; pointer.y = y + offY }
        } else {
            if (shuts) { val k = 1 - exp(-dt / 25.0); offX += (around(aimX, x) - x - offX) * k; offY += (aimY - y - offY) * k }
            else { val k = exp(-dt / 60.0); offX *= k; offY *= k }      // back onto the fingertip, gliding
            pointer.x = x + offX; pointer.y = y + offY
        }
        if (event == Event.UP) { offX = heldX - x; offY = heldY - y; pointer.x = heldX; pointer.y = heldY; down = false }
        if (down) { heldX = pointer.x; heldY = pointer.y }
        if (trails == TRAIL) { System.arraycopy(trailX, 1, trailX, 0, TRAIL - 1); System.arraycopy(trailY, 1, trailY, 0, TRAIL - 1); System.arraycopy(trailT, 1, trailT, 0, TRAIL - 1); trails-- }
        trailX[trails] = pointer.x; trailY[trails] = pointer.y; trailT[trails] = now; trails++
        return event
    }

    private fun before(t: Long) {
        if (trails == 0) { lockX = pointer.x; lockY = pointer.y; return }
        var i = trails - 1
        while (i > 0 && trailT[i] > t) i--
        lockX = trailX[i]; lockY = trailY[i]
    }

    private fun forget(t: Long): Event? {
        val held = gate.on
        gate.lost(t); visible = false; good = 0; placed = false; down = false; opening = false; tip.reset(); fistSince = 0; fistDone = false; palmSign.lost(); twoSign.lost(); hornsSign.lost(); threeSign.lost(); crossSign.lost(); tooClose = false; trails = 0; shuts = false; seen = 0
        return if (held) Event.CANCEL else null
    }

    companion object {
        const val POINTS = 400.0
        /** 2 degrees: 16 mm for a hand 45 cm away. In 18 pinches of a real hand taps went up to 11, scrolls 22 to 121. */
        const val MEANT = 14.0
        private val PALM = intArrayOf(0, 5, 9, 13, 17)
        const val SURE = 3; const val JUMP = 0.25; const val CLOSE = 0.6
        const val KEEP = 150L; const val OTHER = 350L; const val HOLD = 700L; const val CARRY = 1400L; const val FIST = 1000L; const val PALM_HELD = 500L; const val TWO_HELD = 500L; const val HORNS_HELD = 280L;      // (made while walking too, and the user's was seen for a third of a second)
         const val CROSS_CLEAR = 230L; const val CROSS_HELD = 450L; const val OPENING = 200L
        const val BACK = 120L; const val LOCK = 120L;
        private const val TRAIL = 40; private const val LOOKS = 16; private const val SHAKE = 8.0
        private const val ROUND = 2 * PI * POINTS

        /** The same direction, counted on from where it was: turning past straight behind must not jump. */
        fun around(x: Double, near: Double): Double { var r = x; while (r - near > ROUND / 2) r -= ROUND; while (near - r > ROUND / 2) r += ROUND; return r }

        /** The direction of a place in points. */
        fun direction(x: Double, y: Double, out: DoubleArray) {
            val a = x / POINTS; val b = -y / POINTS; val c = cos(b)
            out[0] = sin(a) * c; out[1] = sin(b); out[2] = -cos(a) * c
        }
    }
}
