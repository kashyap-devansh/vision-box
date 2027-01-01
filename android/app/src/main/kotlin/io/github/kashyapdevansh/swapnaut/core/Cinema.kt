package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.exp
import kotlin.math.pow

/* The cinema (chosen by the user, 30 December 2026: the black hall first): a hall around you, and the window you use as its
   screen. Your window goes out like an old television; then each hall has its own opening, chosen by the user from three.
   The black hall, "the wave": blades of light race past you to the screen, faster each time; a moment of nothing; then the film
   bursts open and its light rolls back over you. The red hall, "the line of light": its lamps go out in six falls, each with its
   tone, from behind you to the front; in the dark a thin warm line appears, grows as wide as the screen, and opens into the film.
   The giant hall, "the rise": all goes dark at one stroke; lines of light climb its walls, from behind you to the front, each with a
   note of one chord; they sink, and the film rises from the floor. The biggest hall, "the gathering" (user:
   as alive as the first hall's, but nothing like it; "he should feel like he is part of it"; strips of film, a whale, a planet were refused): a spark runs
   round you, ever faster, and stops; lights fall into it from everywhere; silence; they burst out, a galaxy with you in it, its heart a little before you; as panes
   of glass they close into a ball round you with the film on its inside; it breaks open, and they fly past you to the front and build the screen.
   Times in ms; the sounds are cut to them (docs: cinema/wave4.sh, line3.py, big.py). */
class Cinema {
    /** The window that's the screen. Null: no cinema. */
    var film: WebWindow? = null; private set
    val on get() = film != null
    /** On the way out. */
    var leaving = false; private set
    private var began = 0L; private var time = 0L; private var quick = false; private var left = 0L; private var from = 0.0
    private val t get() = time - began
    /** Where you sit. While you change: it gets dark, the view from there comes (arrive asks for it, ready says it's there), and it gets light again. */
    var seat = Seat.USUAL; private set
    var hall = Hall.BLACK; private set
    var arrive: (Int) -> Unit = {}
    /** In another hall now, and its opening begins. */
    var entered: () -> Unit = {}
    /** Every time with the opening. */
    var greets = true
    /** The view never came: back where you were, which is still drawn. */
    var lost: () -> Unit = {}
    private var wasSeat = Seat.USUAL; private var wasHall = Hall.BLACK
    private var nextHall = Hall.BLACK; private var fresh = false
    private val line get() = hall === Hall.RED; private val rise get() = hall === Hall.GIANT; private val grow get() = hall === Hall.BIGGEST; private val wave get() = hall === Hall.BLACK
    private var next = -1; private var asked = false; private var movedAt = 0L; private var hereAt = Long.MIN_VALUE / 2
    val moving get() = next >= 0
    fun move(n: Int, h: Hall = if (next >= 0) nextHall else hall) {
        if (n == seat && h === hall && next < 0 || n !in h.seats.indices) return; if (!on || film?.seated != true) { seat = n; hall = h; return }
        if (next < 0) { movedAt = time; asked = false } else if (asked) return; next = n; nextHall = h
    }
    fun ready() {
        if (!asked) return; asked = false; next = -1; hereAt = time
        if (fresh) { fresh = false; if (greets) { began = time - SEAT; quick = false; entered() } }
    }
    /** What was asked for can't be shown. */
    fun failed() {
        val w = film; if (!asked || w == null) return; val was = aim; asked = false; next = -1; fresh = false; quick = true; seat = wasSeat; hall = wasHall; hereAt = time
        w.sit(hall.far, hall.wide, w.yaw - was + aim, w.pitch, place.shift); lost()
    }
    /** 1: all dark, between two seats. */
    val veil get() = if (next >= 0) soft(movedAt, movedAt + AWAY, time) else 1 - soft(hereAt, hereAt + 600, time)
    private val place get() = hall.seats[seat]; val aim get() = place.aim
    /** The hall's lamps beside a film, and how much of the film's light lies on the walls (1: as usual). */
    var glow = GLOW; var spill = 1.0
    /** The opening once more. */
    fun again() { if (on && !leaving && film?.seated == true) { began = time - SEAT; quick = false } }
    /** It's all there: nothing plays any more. */
    val calm get() = on && !leaving && film?.seated == true && !moving && (quick && t > SEAT + 500 || t > if (wave) BURST + 1100 else whole + 500)
    /** By then the film is all there. */
    private val whole get() = if (line) HIT else if (rise) RISEN else GROWN

    fun start(w: WebWindow, now: Long, opening: Boolean) { film = w; next = -1; asked = false; fresh = false; hereAt = Long.MIN_VALUE / 2; leaving = false; began = now; time = now; quick = !opening }
    fun leave() { if (on && !leaving) { from = dark; leaving = true; left = time } }

    /** Every frame. yaw: where you look. True: over now, the window goes back to its place. */
    fun frame(now: Long, yaw: Double): Boolean {
        val w = film ?: return false; time = now
        if (leaving && now - left >= OUT) { w.stand(); film = null; leaving = false; return true }
        if (!leaving && !w.seated && t >= SEAT) w.sit(hall.far, hall.wide, yaw + aim, 0.0, place.shift)
        if (next >= 0 && !leaving) {
            if (!asked && now - movedAt >= AWAY) { val was = aim; wasSeat = seat; wasHall = hall; seat = next; if (hall !== nextHall) { hall = nextHall; fresh = true; quick = true }; asked = true; movedAt = now - AWAY; w.sit(hall.far, hall.wide, w.yaw - was + aim, w.pitch, place.shift); arrive(seat) }
            else if (asked && now - movedAt > AWAY + LATE) failed()
        }
        return false
    }

    /** How much of the room has gone: 1: only the hall is there. */
    val dark get() = if (!on) 0.0 else if (leaving) from * (1 - soft(0, OUT, time - left)) else soft(0, SEAT, t)
    /** The film may begin: the hall is there and its opening has come to the picture. */
    val begins get() = on && !leaving && t >= SEAT && (quick || t >= (if (wave) BURST else whole))
    /** The hall's own lamps: hardly any beside a film. */
    val lamps get() = (1 - veil) * (if (quick) glow else if (!wave) FULL * level + glow * soft(whole - 100, whole + 2000, t) else glow * soft(BURST + 600, BURST + 2600, t))
    /** The red hall's lamps as its opening begins: 1 all of them, less with each fall. And so far (metres ahead of the usual seat) they're out by then. */
    val level: Double get() {
        if (quick || wave) return 1.0; val comes = soft(SEAT, SEAT + 1000, t); if (grow) return comes * (1 - soft(FADES, FADED, t)).pow(1.6)
        if (rise) return if (t < STROKE + 260) comes * (1 - soft(STROKE, STROKE + 240, t)) else if (t < SINKS + 1300) 1.0 else 0.0
        var l = 1.0
        for (i in FALLS.indices) if (t > FALLS[i]) l -= (LEFT[i] - LEFT[i + 1]) * (1 - exp(-(t - FALLS[i]) / (if (i == FALLS.size - 1) 340.0 else 170.0)))
        return l.coerceAtLeast(0.0) * soft(SEAT, SEAT + 1000, t)
    }
    val edge: Double get() { if (quick || !line || t > HIT - 200) return -99.0; var e = EDGES[0]; for (i in FALLS.indices) e += (EDGES[i + 1] - EDGES[i]) * soft(FALLS[i], FALLS[i] + 380, t); return e }
    /** How far up (0 to 1, more: the lamps above too) each pair of the giant hall's lines of light is lit; the first is behind you. */
    val climbing get() = rise && !quick && t < RISEN - 200
    fun top(i: Int) = if (!climbing || t < STROKE + 260) 2.0 else (1.02 * out(UPS[i], 760, t) + 0.6 * soft(ABOVE, ABOVE + 260, t)) * (1 - soft(SINKS, SINKS + 1250, t))
    /** The gathering: ms since its spark sets out (below 0: nothing of it is there); how much of its light the film throws already; how bright all the lights are together. */
    val gathering get() = if (!on || quick || !grow || t > GROWN + EMBERS) -1 else t - SPARK
    val built get() = ((t - LANDS).toDouble() / (GROWN - LANDS)).coerceIn(0.0, 1.0).pow(1.7)
    val swarm get() = if (gathering < 0 || t > GROWN || t < BURSTS) 0.0 else (0.24 + 0.40 * exp(-(t - BURSTS) / 700.0)) * soft(BURSTS, BURSTS + 120, t) * (1 - built)
    /** Where its spark is (metres from your eyes: right, up, behind) and how bright. It runs round you, five times past your face, each round three quarters as long (sound: big.py), ends in the middle of it all, a little before you. */
    fun spark(out: DoubleArray): Double {
        if (gathering < 0 || t > BURSTS + 900) return 0.0
        val s = (t - SPARK) / 1000.0; val n = if (s < LAST) kotlin.math.ln(1 - 0.26 * (s - 0.5)) / kotlin.math.ln(0.74) else 5.0; val a = 2 * Math.PI * n; val r = 2.8 * (1 - soft(HOLDS - 900, HOLDS, t))
        out[0] = r * kotlin.math.sin(a); out[1] = 0.1 + r * 0.3 * kotlin.math.sin(a + 0.9); out[2] = -2.3 - r * kotlin.math.cos(a)
        return if (t < BURSTS) soft(SPARK, SPARK + 300, t) * (1 - 0.55 * soft(HOLDS, BURSTS, t)) else 2.2 * exp(-(t - BURSTS) / 260.0)
    }
    /** The light the screen throws: from its pieces, before it's whole. */
    val shines get() = if (gathering >= 0) dark * (1 - veil) else shown
    /** Behind the film no hall is drawn (its screen is dark until then); dust: none in the projector's beam meanwhile. Both leave the graphics chip time for the panes. */
    val solid get() = 9.0
    val dust get() = if (gathering < 0) 1.0 else soft(GROWN + 300, GROWN + 1500, t)
    /** Its pieces are still landing: only what's there of the film may be drawn. */
    val piecing get() = grow && !quick && t < GROWN + 1500
    /** The screen is a warm line, not yet the film: 1. */
    val warmth get() = if (quick || !line) 0.0 else 1 - soft(OPENS + 100, OPENS + 1800, t)
    /** One of the waves: how far ahead of you it is (metres), and how strong; 0: it isn't there. */
    fun front(i: Int) = -6 + 24 * ((t - STARTS[i]).toDouble() / LONG[i])
    fun strength(i: Int): Double {
        if (quick || leaving || !wave || t >= CUT) return 0.0
        val x = (t - STARTS[i]).toDouble() / LONG[i]; return if (x < 0 || x > 1.3) 0.0 else (0.8 + 0.2 * i) * (1 - soft(1000, 1300, (x * 1000).toLong()))
    }
    /** How much of the film is open, across and in height. */
    val wide get() = if (quick || rise || grow) 1.0 else if (line) 0.004 + 0.996 * soft(LINE + 100, OPENS + 100, t).pow(1.5) else if (t < BURST) 0.0 else 0.02 + 0.98 * out(BURST, 520, t)
    val open: Double get() = if (quick || grow) 1.0 else if (rise) { val x = ((t - RISES).toDouble() / (RISEN - RISES)).coerceIn(0.0, 1.0); 0.004 + 0.996 * (0.22 * x + 0.78 * x.pow(2.6)) } else if (line) { val x = ((t - OPENS).toDouble() / (HIT - OPENS)).coerceIn(0.0, 1.0); 0.006 + 0.994 * (0.35 * x * x + 0.65 * x.pow(3.2)) } else if (t < BURST) 0.0 else 0.012 + 0.988 * out(BURST + 60, 900, t)
    /** So far below its middle is the middle of what's open (1: half its height): the giant hall's film rises from the floor. */
    val low get() = if (rise && !quick) 1 - open else 0.0
    /** The burst: so many times brighter the film shines on the hall. */
    val flash get() = if (quick || !wave || t < BURST) 1.0 else 1 + 2.0 * exp(-(t - BURST) / 620.0)
    /** How much of its light the screen gives. (a line glows more than its size) */
    val cast get() = if (grow && !quick) built * (1 + 0.7 * soft(GROWN - 110, GROWN + 90, t) * exp(-(t - GROWN).coerceAtLeast(0) / 800.0)) else wide * flash * (if (line) open + 0.05 * (1 - open) else open)
    /** So far from the screen its light has come (metres). */
    val reach get() = if (quick || !wave) 99.0 else if (t < BURST) 0.0 else (t - BURST) / 1000.0 * 26
    /** The window as it goes out: its height and width. */
    val high get() = if (!on || quick || leaving || film?.seated == true) 1.0 else 1 - 0.988 * soft(0, 420, t)
    val broad get() = if (!on || quick || leaving || film?.seated == true) 1.0 else 1 - soft(380, 680, t)
    /** Before it's the screen it goes, as the room. */
    val shown get() = when { !on -> 1.0; film?.seated != true -> if (quick) 1 - dark else if (t < SEAT - 40) 1.0 else 0.0; quick -> dark * soft(SEAT, SEAT + 500, t); line -> dark * (1 - veil) * soft(LINE, LINE + 400, t); rise -> dark * (1 - veil) * soft(RISES, RISES + 300, t); grow -> if (t < LANDS) 0.0 else dark * (1 - veil); t < BURST -> 0.0; else -> dark * (1 - veil) }

    companion object {
        private const val AWAY = 320L; private const val LATE = 4000L
        const val SEAT = 720L; const val OUT = 600L; const val GLOW = 0.12
        /** The waves: when each begins, how long it takes; then nothing; then the film. (The sound is cut to these.) */
        val STARTS = longArrayOf(800, 1750, 2450, 2950, 3300); val LONG = longArrayOf(1250, 950, 700, 500, 360); const val CUT = 3720L; const val BURST = 4050L
        /** The line of light: when each of the lamps' falls begins, how much light is left after it, how far they're out; the line; it opens; it's open (the orchestra's last chord). */
        private const val LEAD = 600L; val FALLS = longArrayOf(2000 + LEAD, 2850 + LEAD, 3650 + LEAD, 4400 + LEAD, 5100 + LEAD, 5750 + LEAD); private val LEFT = doubleArrayOf(1.0, .72, .49, .32, .19, .095, .0)
        private val EDGES = doubleArrayOf(-12.0, -3.0, 0.5, 4.0, 7.0, 9.5, 11.0); const val LINE = 7500 + LEAD; const val OPENS = 9400 + LEAD; const val HIT = 13_500 + LEAD; private const val FULL = 1.2
        /** The rise: all dark; each pair of lines begins to climb; the lamps above; all sink; the film rises; it's all there. */
        const val STROKE = 2300 + LEAD; val UPS = longArrayOf(3300 + LEAD, 3300 + LEAD, 3900 + LEAD, 4450 + LEAD, 4950 + LEAD, 5400 + LEAD, 5800 + LEAD, 6150 + LEAD); private const val ABOVE = 6800 + LEAD; const val SINKS = 7700 + LEAD; const val RISES = 9300 + LEAD; const val RISEN = 12_900 + LEAD
        /** The gathering: its lamps fade; a spark sets out; it stops; it bursts; the ball is closed (the strings turn); the first piece lands; the film is whole. */
        private const val FADES = 200 + LEAD; private const val FADED = 1300 + LEAD; const val SPARK = 1000 + LEAD; const val HOLDS = 4700 + LEAD; private const val LAST = 3.493; const val BURSTS = 5500 + LEAD; const val RUSH = 9624 + LEAD; const val LANDS = 11_400 + LEAD; const val GROWN = 13_748 + LEAD; private const val EMBERS = 3200L
        /** Fast at first, then ever slower. */
        fun out(a: Long, long: Long, t: Long): Double { val x = 1 - ((t - a).toDouble() / long).coerceIn(0.0, 1.0); return 1 - x * x * x * x }
        /** 0 before a, 1 after b, softly between. */
        fun soft(a: Long, b: Long, t: Long): Double { val x = ((t - a).toDouble() / (b - a)).coerceIn(0.0, 1.0); return x * x * (3 - 2 * x) }
    }
}
