package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/* The cinema's controls (chosen by the user from drawings, 30 December 2026): three fingers up, and before you floats a window
   into a small hall, the same as the one you sit in. What you do there happens to the real one: choose a seat, pull its lamps up,
   let its sound roll further, open its doors. One look for every hall. No size for the screen: a bigger one is a bigger hall.
   A second window with the rest stands to the right: turn your head a little.
   Places: on the sheets in its pixels from the middle, y down; in the small hall in its own measure (docs: cinema/little.cpp),
   x to the right, y up, z away from you, the window at z = 0. */
class Booth {
    enum class Tab { SEAT, LIGHTS, SOUND, WAY, HALLS, FILM, OPENING }
    enum class Kind { TAB, SEAT, PULL, HALL, PLAY, SWITCH, DOORS, STAY }
    /** Something to pinch. n: which one of its kind. */
    class Spot(val kind: Kind, val n: Int, val tab: Tab)
    /** One of the two windows, with its row of names below. */
    class Stand(val tabs: List<Tab>) {
        val sheet = WebWindow(W * PIXEL / 2 * 1920 / W, FAR * METRE, 0, bend = FLAT).apply { shown.set(0.0); shown.to = 0.0 }
        var tab = tabs[0]
        /** Where the light in the row is; how much you look at this window. */
        val pill = Spring(0.0, 0.32, 0.86); val near = Spring(1.0, 0.35)
        private val names = tabs.map { Spot(Kind.TAB, 0, it) }
        val half = tabs.size * TAB_W / 2 + 12
        fun x(t: Tab) = (tabs.indexOf(t) - (tabs.size - 1) / 2.0) * TAB_W
        fun name(px: Double, py: Double) = if (abs(py - ROW_Y) > ROW_H + 26) null else names.firstOrNull { abs(px - x(it.tab)) <= TAB_W / 2 }
        init { pill.set(x(tab)) }
    }

    val main = Stand(listOf(Tab.SEAT, Tab.LIGHTS, Tab.SOUND, Tab.HALLS, Tab.WAY)); val side = Stand(listOf(Tab.FILM, Tab.OPENING)); val stands = listOf(main, side)
    val open get() = main.sheet.shown.to == 1.0 || asking
    /** The one you sit in. */
    var hall = Hall.BLACK
    /** The way out (user's wish): the whole front becomes its doors, as large as life, and your ticket asks once more: tear off its end and they open. This sheet is what you point at there. */
    val gate = WebWindow(GATE_PIXEL * 960, GATE_FAR, 0, bend = FLAT).apply { shown.set(0.0); shown.to = 0.0 }
    val asking get() = gate.shown.to == 1.0
    /** How far its end is pulled off (pixels). And how long ago it came off (ms; below 0: it hasn't). */
    val tear = Spring(0.0, 0.14, 0.8); val since get() = if (going) time - leftAt else -1L
    /** The hand pulls at it. True: off it comes. */
    fun tug(px: Double): Boolean { if (going || !asking) return false; tear.to = px.coerceIn(0.0, TEAR) * 0.55; if (px < TEAR) return false; leave(); return true }
    /** Let go: a short pinch, or pulled far enough, tears it too; else it springs back. most: the furthest it was pulled. */
    fun letGo(px: Double, most: Double): Boolean { if (going || !asking) return false; if (px > TEAR / 2 || most < 16) { leave(); return true }; tear.to = 0.0; return false }
    /** How far you've walked, in the small hall's measure; and the light outside, which takes you to your room: 1 is all there is. */
    var walked = 0.0; private set
    var light = 0.0; private set
    private var outAt = Long.MIN_VALUE / 2
    /** Up or on its way: nothing else is to be used. */
    val going get() = leftAt != 0L
    fun ask(yaw: Double) { for (s in stands) s.sheet.shown.to = 0.0; gate.put(yaw, 0.0); gate.shown.to = 1.0; hot = null; doors.set(0.0); tear.set(0.0); walked = 0.0 }
    /** Not yet: back to where you were. */
    fun stay() { if (going) return; gate.shown.to = 0.0; for (s in stands) s.sheet.shown.to = 1.0; hot = null }
    fun findGate(x: Double, y: Double): Spot? = when {
        going -> null
        abs(x) < TICKET_W / 2 + 24 && abs(y - TICKET_Y) < TICKET_H / 2 + 24 -> if (x < TEAR_X) stay else way
        else -> null
    }
    /** The window you look at. */
    var at = main; private set
    var hot: Spot? = null
    /** For the eye: the lamps, the sound and the film's light glide to what's chosen; the doors; and the seat pointed at. */
    val lamps = Spring(0.0, 0.18); val sound = Spring(0.0, 0.18); val spill = Spring(0.0, 0.18); val doors = Spring(0.0, 0.7); val finds = Spring(0.0, 0.16)
    /** The seat its light is on: it stays there while it goes out. */
    var lit = 0; private set
    /** How long the opening has been playing in the small hall (ms). */
    var clock = 0L; private set
    private var leftAt = 0L; private var time = 0L

    private val seats = List(Seat.COUNT) { Spot(Kind.SEAT, it, Tab.SEAT) }; private val pulls = listOf(Tab.LIGHTS, Tab.SOUND, Tab.FILM).associateWith { Spot(Kind.PULL, 0, it) }
    private val halls = Hall.ALL.map { Spot(Kind.HALL, it.number, Tab.HALLS) }; private val play = Spot(Kind.PLAY, 0, Tab.OPENING); private val switch = Spot(Kind.SWITCH, 0, Tab.OPENING); private val way = Spot(Kind.DOORS, 0, Tab.WAY); private val stay = Spot(Kind.STAY, 0, Tab.WAY)

    fun show(yaw: Double, pitch: Double) {
        main.sheet.put(yaw, pitch - LOW); side.sheet.put(yaw - ASIDE, pitch - LOW); turn(main, Tab.SEAT); turn(side, Tab.FILM); for (s in stands) { s.pill.set(s.pill.to); s.sheet.shown.to = 1.0 }
        doors.set(0.0); leftAt = 0; hot = null; at = main
    }
    fun hide() { if (going) return; for (s in stands) s.sheet.shown.to = 0.0; gate.shown.to = 0.0; hot = null }
    fun turn(s: Stand, t: Tab) { if (s.tab != t) { clock = 0; doors.set(0.0) }; s.tab = t; s.pill.to = s.x(t) }
    fun of(w: WebWindow) = if (w === main.sheet) main else if (w === side.sheet) side else null

    fun find(s: Stand, x: Double, y: Double): Spot? {
        s.name(x, y)?.let { return it }
        if (!inside(x, y)) return null
        return when (s.tab) {
            Tab.SEAT -> seats.minByOrNull { val p = hall.seats[it.n].pixel; hypot(p[0] - x, p[1] - y) }?.takeIf { val p = hall.seats[it.n].pixel; hypot(p[0] - x, p[1] - y) < 260 }
            Tab.WAY -> null
            Tab.HALLS -> halls[(if (y < WINDOW_Y) 0 else 2) + (if (x < 0) 0 else 1)]
            Tab.OPENING -> if (y > STRIP && x > 420) switch else play
            else -> pulls[s.tab]
        }
    }
    fun inside(x: Double, y: Double) = abs(x) < W / 2 && abs(y - WINDOW_Y) < H / 2
    /** In the gap to the other window (user: they stood too close): a pinch there means neither, and closes nothing. */
    fun between(x: Double, y: Double) = (if (at === main) x else -x) in W / 2..GAP && y > WINDOW_Y - H / 2 - 70 && y < ROW_Y + ROW_H + 70
    /** Far enough beside it all to mean "away with it". */
    fun outside(x: Double, y: Double) = abs(x) > W / 2 + 70 || y < WINDOW_Y - H / 2 - 70 || y > ROW_Y + ROW_H + 70

    /** The doors open; frame() says when you're through. */
    fun leave() { if (asking && leftAt == 0L) { leftAt = time; hot = null } }

    /** Every frame. yaw: where you look. True: out of the cinema now. */
    fun frame(now: Long, dt: Long, yaw: Double, s: Settings, loud: Double): Boolean {
        time = now
        gate.step(dt)
        if (open && !asking) at = stands.minByOrNull { abs(Leash.turn(it.sheet.yaw - yaw)) } ?: main
        for (x in stands) { x.near.to = if (x === at) 1.0 else 0.0; x.near.step(dt); x.pill.step(dt); x.sheet.step(dt) }
        lamps.to = level(s.lamps); spill.to = s.spill / MOST_SPILL; sound.to = loud; lamps.step(dt); spill.step(dt); sound.step(dt)
        val h = hot; if (h?.kind == Kind.SEAT) { if (lit != h.n) { lit = h.n; finds.set(0.0) }; finds.to = 1.0 } else finds.to = 0.0
        finds.step(dt); doors.to = if (leftAt != 0L && now - leftAt > 300) 1.0 else 0.0; tear.step(dt); doors.step(dt)
        if (side.tab == Tab.OPENING && open) clock = (clock + dt) % LOOP
        if (leftAt == 0L) { light = if (now - outAt < HOLD) 1.0 else 1 - soft((now - outAt - HOLD) / FADE); return false }
        val t = (now - leftAt).toDouble(); walked = WALK * soft((t - 650) / 1500); light = soft((t - 1150) / 800)
        if (t < THROUGH) return false
        leftAt = 0; outAt = now; light = 1.0; gate.shown.set(0.0); hide(); return true
    }

    /** The wave of the opening in the small hall: how far from its screen it is, and how strong. */
    val front get() = 0.05 + 0.62 * ((clock - 500).coerceAtLeast(0) % 1100) / 1000.0
    val strength get() = if (clock < 500 || clock > 3700) 0.0 else 0.6 + 0.25 * ((clock - 500) / 1100)
    /** Then the film is there. */
    val burst get() = if (clock < 4000) 0.0 else 1 + 1.6 * exp(-(clock - 4000) / 400.0)

    /** The other halls' openings, shorter. Red: its lamps fall, then the film comes up. Giant: its lines climb, and sink. Biggest: dark, then the film gathers. */
    val lampsLeft get() = if (hall === Hall.GIANT) soft((clock - 500) / 1900.0) * (1 - soft((clock - 2800) / 700.0)) else if (hall === Hall.BIGGEST) 1 - soft((clock - 300) / 1500.0) else 1 - (0..3).sumOf { 0.25 * soft((clock - 500 - 600.0 * it) / 260) }
    val comes get() = if (hall === Hall.GIANT) soft((clock - 3700) / 1300.0) else if (hall === Hall.BIGGEST) soft((clock - 2600) / 2400.0).let { it * it } else soft((clock - 3300) / 1500.0)

    companion object {
        /** So far from you is the window, in the small hall's measure; metres to one of it, and to a pixel. */
        const val FAR = 1.03; const val METRE = 1.1; const val PIXEL = METRE / 2000; private const val FLAT = 60.0
        /** The window, in pixels; its middle, a little below the sheet's: you look down into the hall. */
        const val W = 1840.0; const val H = 1080.0; const val WINDOW_Y = 120.0; const val DEEP = WINDOW_Y / 2000
        /** Below this is the dark strip with the words. And the row of names. */
        const val STRIP = 515.0; const val ROW_Y = 754.0; const val ROW_H = 48.0; const val TAB_W = 292.0
        private const val LOW = 0.10; const val ASIDE = 0.98; private const val GAP = 1300.0
        /** The doors: metres to one of the hall's measure, how far before them you stand in it, how high your eyes are; the sheet over them. */
        const val LIFE = 6.5; const val STAND = 0.17; const val EYES = 0.045; private const val WALK = 0.44; private const val GATE_FAR = 2.2; private const val GATE_PIXEL = 0.00125
        const val TICKET_W = 1000.0; const val TICKET_H = 390.0; const val TICKET_Y = 30.0; const val TEAR_X = 204.0; private const val TEAR = 170.0
        private fun soft(x: Double): Double { val k = x.coerceIn(0.0, 1.0); return k * k * (3 - 2 * k) }
        // (the cinema goes away behind the light)
        private const val THROUGH = 2000L; private const val HOLD = 420L; private const val FADE = 750.0; private const val LOOP = 6500L
        /** Pulled so far (pixels) it goes from nothing to all. */
        /** Where a control stands after a slide: from where it stood, so far along the window, and the hand so many times as far away as before.
         *  (The first bit of the distance doesn't count: a camera only guesses it.) */
        fun slid(from: Double, along: Double, away: Double): Double { val z = ln(away); return (from + along / PULL + (if (z > STILL) z - STILL else if (z < -STILL) z + STILL else 0.0) / REACH).coerceIn(0.0, 1.0) }
        private const val STILL = 0.05; private const val REACH = 0.30
        const val PULL = 620.0
        const val MOST_SPILL = 1.8
        /** What the hand pulls and how bright the lamps are: evenly for the eye. */
        fun level(lamps: Double) = kotlin.math.sqrt(lamps.coerceIn(0.0, 1.0)); fun lamps(level: Double) = level.coerceIn(0.0, 1.0).let { it * it }
        /** The hall's floor leans up away from you, so all its seats are seen. */
        const val LEAN = 0.42
        /** From a place over the leaning floor (y above it, z along it) to one in the small hall. */
        fun lean(x: Double, y: Double, z: Double, out: DoubleArray) { val c = cos(LEAN); val s = sin(LEAN); out[0] = x; out[1] = c * y + s * z - 0.250; out[2] = c * z - s * y + 0.012 }
        /** Where that's seen on the sheet. */
        fun pixel(p: DoubleArray): DoubleArray { val k = FAR / (FAR + p[2]); return doubleArrayOf(p[0] * k * 2000, -(p[1] - DEEP) * k * 2000) }
    }
}
