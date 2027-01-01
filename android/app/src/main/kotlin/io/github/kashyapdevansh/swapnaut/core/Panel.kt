package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.max

/** Something to choose: how many there are, and which one it is at the start. Those that can be switched off have that as 0. */
enum class Choice(val count: Int, val usual: Int, val off: Boolean = false) {
    NIGHT(4, 0, true), REST(5, 2, true),
    STYLE(2, 0), COLOUR(6, 0), GLASS(3, 0), GLOW(3, 1, true), DIM(2, 1, true), SHARP(3, 0), ZOOM(6, 4),
    STAY(2, 1, true), SIZE(4, 1), FAR(3, 1), SCROLL(3, 1), KEEP(2, 1, true), FOLLOW(2, 0, true), OPENING(2, 1, true),
    HAND(3, 1, true), HAND_COLOUR(6, 0), CURSOR(3, 1), PINCH(3, 1),
    PALM(2, 1, true), FIST(2, 1, true), TWO(2, 1, true), CROSS(2, 1, true), WALK(2, 1, true),
    SOUNDS(2, 1, true), BUZZ(4, 2, true), CALLS(2, 1, true), HUSH(2, 1, true), RING(3, 1), TALK(3, 0)
}

/** What the user has chosen. light: how bright the room is (1: as it is); picks: only what's different from the start. */
data class Settings(val light: Double = 1.0, val picks: Map<Choice, Int> = emptyMap(),
    /** In the cinema: its lamps, the film's light on the walls (1: as usual), the seat, the hall. */
    val lamps: Double = Cinema.GLOW, val spill: Double = 1.0, val seat: Int = Seat.USUAL, val hall: Int = 0) {
    operator fun get(c: Choice) = picks[c] ?: c.usual
    fun on(c: Choice) = get(c) > 0
    /** The second style: only the page, and everything else in thin clear glass (the user's wish of 31 December 2026: as their terminal). */
    val thin get() = on(Choice.STYLE)
    /** How much of what's behind shows through its glass, blurred (0: the usual style, pages are solid). */
    val see get() = if (thin) SEES[get(Choice.GLASS)] else 0.0
    fun with(c: Choice, n: Int) = copy(picks = if (n == c.usual) picks - c else picks + (c to n.coerceIn(0, c.count - 1)))
    val rest get() = MINUTES[get(Choice.REST)]
    val size get() = SIZES[get(Choice.SIZE)]
    val far get() = FARS[get(Choice.FAR)]
    val scroll get() = SCROLLS[get(Choice.SCROLL)]
    /** So near must the fingers come (metres). */
    val pinch get() = PINCHES[get(Choice.PINCH)]
    private companion object {
        val SEES = doubleArrayOf(0.42, 0.60, 0.26); val MINUTES = intArrayOf(0, 15, 30, 45, 60); val SIZES = doubleArrayOf(0.75, 1.0, 1.25, 1.5); val FARS = doubleArrayOf(1.4, 2.0, 2.8)
        val SCROLLS = doubleArrayOf(0.9, PageTouch.GAIN, 2.1); val PINCHES = doubleArrayOf(0.034, PinchGate.ON, 0.022)
    }
}

/* The settings (chosen by the user, 29 December 2026: drawing 1, "like the app menu is", and "give the user more freedom"): flat
   cards as wide as the menu's and where it stands; a card that's on is filled with its colour. Some open a page of cards of
   their own. A pinch on a card takes the next of its choices. Sizes in a window's pixels, from the middle, y down. */
class Panel(halfW: Double) {
    enum class Page { MAIN, LOOK, WINDOWS, HANDS, SIGNS, FEEL, CALLS, PRIVACY,
        /** Not from the first page: about a window's website; and a question. */
        SITE, ASK }
    enum class Item { LIGHT, VOLUME, FIT, WELCOME, UNDO, RESET, TEXT, BACK, CLEAR, KEEP, DESKTOP, HOME, YES, NO }
    /** The website in a window. kept: it's in the menu; full: no more fit there. */
    data class Site(val id: Int, val name: String, val kept: Boolean, val full: Boolean, val desktop: Boolean)
    /** One of the three: a choice, a page to open, or something else. */
    class Card(val choice: Choice?, val page: Page?, val item: Item?, val x: Double, val y: Double, val halfW: Double, val halfH: Double) {
        val hot = Spring(0.0, 0.18); val lit = Spring(0.0, 0.3)
        fun away(px: Double, py: Double) = max(abs(px - x) - halfW, abs(py - y) - halfH)
    }

    val sheet = WebWindow(halfW, 2.0, 0).apply { shown.set(0.0); shown.to = 0.0 }
    val open get() = sheet.shown.to == 1.0
    var page = Page.MAIN; private set
    private val back = Card(null, null, Item.BACK, 0.0, 284.0, Menu.W / 2, 57.0)
    private fun four(a: Choice, b: Choice, c: Choice, d: Choice) = listOf(card(a, 0, UPPER, 2), card(b, 2, UPPER, 2), card(c, 0, UPPER + STEP, 2), card(d, 2, UPPER + STEP, 2), back)
    private fun five(a: Choice, b: Choice, c: Choice, d: Choice, e: Choice) = listOf(card(a, 0, ROW, 2), card(b, 2, ROW, 2), card(c, 0, ROW + STEP, 2), card(d, 2, ROW + STEP, 2),
        card(e, 0, ROW + 2 * STEP, 4), Card(null, null, Item.BACK, 0.0, ROW + 3 * STEP - 40, Menu.W / 2, 57.0))
    private fun wide(first: Choice, vararg six: Choice) = listOf(card(first, 0, ROW, 4)) + six.mapIndexed { i, c -> card(c, i % 2 * 2, ROW + (1 + i / 2) * STEP, 2) } + Card(null, null, Item.BACK, 0.0, ROW + 4 * STEP - 48, Menu.W / 2, 57.0)
    private val pages = mapOf(
        Page.MAIN to listOf(card(Item.LIGHT, 0, ROW, 2), card(Item.VOLUME, 2, ROW, 2),
            card(Choice.NIGHT, 0, ROW + STEP), card(Choice.REST, 1, ROW + STEP), card(Page.LOOK, 2, ROW + STEP), card(Page.WINDOWS, 3, ROW + STEP),
            card(Page.HANDS, 0, ROW + 2 * STEP), card(Page.SIGNS, 1, ROW + 2 * STEP), card(Page.FEEL, 2, ROW + 2 * STEP), card(Page.PRIVACY, 3, ROW + 2 * STEP),
            card(Page.CALLS, 0, ROW + 3 * STEP, 2), card(Item.FIT, 2, ROW + 3 * STEP), card(Item.WELCOME, 3, ROW + 3 * STEP),
            card(Item.UNDO, 0, ROW + 4 * STEP - 48, 2, 57.0), card(Item.RESET, 2, ROW + 4 * STEP - 48, 2, 57.0)),
        Page.LOOK to wide(Choice.STYLE, Choice.COLOUR, Choice.GLASS, Choice.GLOW, Choice.DIM, Choice.SHARP, Choice.ZOOM),
        Page.WINDOWS to wide(Choice.STAY, Choice.SIZE, Choice.FAR, Choice.SCROLL, Choice.KEEP, Choice.FOLLOW, Choice.OPENING),
        Page.HANDS to four(Choice.HAND, Choice.HAND_COLOUR, Choice.CURSOR, Choice.PINCH),
        Page.SIGNS to five(Choice.PALM, Choice.FIST, Choice.TWO, Choice.CROSS, Choice.WALK),
        Page.FEEL to listOf(card(Choice.SOUNDS, 0, UPPER, 4), card(Choice.BUZZ, 0, UPPER + STEP, 4), back),
        // (the two looks are high cards: each shows a picture of what's chosen)
        Page.CALLS to listOf(card(Choice.RING, 0, ROW + STEP / 2, 2, (HIGH + STEP) / 2), card(Choice.TALK, 2, ROW + STEP / 2, 2, (HIGH + STEP) / 2), card(Choice.CALLS, 0, ROW + 2 * STEP, 2), card(Choice.HUSH, 2, ROW + 2 * STEP, 2),
            Card(null, null, Item.BACK, 0.0, ROW + 3 * STEP - 40, Menu.W / 2, 57.0)),
        Page.PRIVACY to listOf(Card(null, null, Item.TEXT, 0.0, -70.0, Menu.LEFT, 271.0), back, Card(null, null, Item.CLEAR, Menu.LEFT - 260.0, 284.0, 260.0, 57.0)),
        Page.SITE to listOf(card(Item.KEEP, 0, UPPER, 2), card(Item.DESKTOP, 2, UPPER, 2), card(Item.HOME, 0, UPPER + STEP, 4), back),
        Page.ASK to listOf(Card(null, null, Item.TEXT, 0.0, -90.0, Menu.LEFT, 190.0), card(Item.YES, 0, 232.0, 2, 57.0), card(Item.NO, 2, 232.0, 2, 57.0)))
    val cards get() = pages.getValue(page)
    var hot: Card? = null

    var now = Settings(); private set
    /** How it was when the settings were opened. */
    private var before = now
    val changed get() = now != before
    /** sliding: 1 while you're at the slider. All of them glide: no sudden change of light. */
    val sliding = Spring(0.0, 0.4)
    val night = Spring(0.0, 0.8); val light = Spring(1.0, 0.25)

    /** From the cinema's controls. */
    fun tune(s: Settings) { now = s }
    /** As it was kept from the last time. */
    fun set(s: Settings) { now = s; before = s; aim(); night.set(night.to); light.set(light.to) }
    private fun aim() { night.to = now[Choice.NIGHT] / 2.0; light.to = now.light }
    fun show() { before = now; page = Page.MAIN; sheet.shown.to = 1.0 }
    fun hide() { sheet.shown.to = 0.0; hot = null }
    var site: Site? = null; private set
    /** The question: what it's about, and what is asked. */
    var question = "" to ""; private set
    fun about(s: Site) { site = s; if (page != Page.SITE) turn(Page.SITE) }
    fun ask(title: String, text: String) { question = title to text; turn(Page.ASK) }
    /** Clearing is for good: it takes a second pinch, within a few seconds. cleared: it's done. */
    var asking = 0L; private set
    var cleared = false; private set
    fun sure(): Boolean { if (cleared) return false; if (asking > 0) { asking = 0; cleared = true; return true }; asking = 5000; return false }

    /** What has no say now: the thin style has no light round its windows; what stays in the room doesn't follow. */
    private fun idle(c: Choice?) = c == Choice.GLOW && now.thin || c == Choice.FOLLOW && roams && now.on(Choice.STAY)
    /** It's known where you are in the room. */
    var roams = false
    /** Can it be pressed now? */
    fun ready(c: Card) = when (c.item) { Item.TEXT -> false; Item.UNDO -> changed; Item.CLEAR -> !cleared; Item.KEEP -> site?.run { kept || !full } == true; Item.RESET -> now != Settings(); else -> !idle(c.choice) }      // (the thin style has no light round its windows)
    /** True: something is different now. */
    fun press(c: Card): Boolean {
        val was = now
        if (c.choice != null) now = now.with(c.choice, (now[c.choice] + 1) % c.choice.count)
        else if (c.page != null) turn(c.page)
        else when (c.item) { Item.UNDO -> now = before; Item.RESET -> now = Settings(); Item.BACK -> turn(Page.MAIN); else -> Unit }
        aim(); return now != was
    }
    fun go(p: Page) = turn(p)
    private fun turn(p: Page) { page = p; asking = 0; cleared = false; hot = null; for (c in cards) { c.hot.set(0.0); c.lit.set(if (on(c)) 1.0 else 0.0) } }
    /** A slider, pulled to x. */
    fun slide(i: Item, x: Double) {
        pulled = i; val part = ((x - (if (i == Item.LIGHT) LIGHT_X else VOLUME_X) + BAR_HALF) / (2 * BAR_HALF)).coerceIn(0.0, 1.0)
        if (i == Item.LIGHT) { now = now.copy(light = DARKEST + (1 - DARKEST) * part); aim() } else volume.to = part
    }
    fun slid() { pulled = null }
    private var pulled: Item? = null
    /** How loud the phone is, 0 to 1: the phone's own, so it's none of what's kept or undone here. */
    val volume = Spring(0.5, 0.15)
    /** As the phone says (not while you're pulling at it). */
    fun heard(v: Double) { if (pulled != Item.VOLUME) volume.to = v }
    /** How full the slider is. */
    val full get() = ((light.x - DARKEST) / (1 - DARKEST)).coerceIn(0.0, 1.0)

    /** Filled with its colour: what can be off, and isn't; and the two colours, to show them. */
    fun on(c: Card) = c.item == Item.CLEAR && asking > 0 || c.item == Item.KEEP && site?.kept == true || c.item == Item.DESKTOP && site?.desktop == true || c.choice != null && (if (idle(c.choice)) false else if (c.choice.off) now.on(c.choice) else c.choice == Choice.COLOUR || c.choice == Choice.HAND_COLOUR)

    fun find(x: Double, y: Double): Card? {
        var best: Card? = null; var far = 14.0
        for (c in cards) if (ready(c)) { val d = c.away(x, y); if (d < far) { far = d; best = c } }
        return best
    }
    fun outside(x: Double, y: Double) = abs(x) > HALF_W + 60 || abs(y) > HALF_H + 60

    fun step(dt: Long) {
        if (asking > 0) asking = maxOf(asking - dt, 0L)
        for (c in cards) { c.hot.to = if (c === hot) 1.0 else 0.0; c.hot.step(dt); c.lit.to = if (on(c)) 1.0 else 0.0; c.lit.step(dt) }
        sliding.to = if ((pulled ?: hot?.item) == Item.LIGHT) 1.0 else 0.0; sliding.step(dt); volume.step(dt); sheet.step(dt); night.step(dt); light.step(dt)
    }

    companion object {
        const val HALF_W = Menu.LEFT + 20; const val HALF_H = 620.0
        private const val HIGH = 210.0; private const val STEP = HIGH + Menu.GAP
        /** The middle of the first row: of four, and on the pages. */
        private const val ROW = -1.5 * STEP; private const val UPPER = -190.0
        const val LIGHT_X = -(Menu.W + Menu.GAP); const val VOLUME_X = Menu.W + Menu.GAP; const val BAR_HALF = 343.0; const val BAR_Y = ROW + 55; const val BAR_H = 23.0
        const val DARKEST = 0.15
        /** In the menu's four columns; wide: over so many of them. */
        private fun card(what: Any, column: Int, y: Double, wide: Int = 1, halfH: Double = HIGH / 2): Card {
            val w = wide * Menu.W + (wide - 1) * Menu.GAP
            return Card(what as? Choice, what as? Page, what as? Item, -Menu.LEFT + column * (Menu.W + Menu.GAP) + w / 2, y, w / 2, halfH)
        }
    }
}

/** Tells you to rest your eyes after a while. Being away for some minutes counts as a break. */
class Rest(halfW: Double) {
    val sheet = WebWindow(halfW, 2.0, 0).apply { shown.set(0.0); shown.to = 0.0 }
    private var used = 0L; private var last = 0L; private var until = 0L
    /** For tests: as if it were nearly time. */
    fun soon(minutes: Int) { used = minutes * 60_000L - 6000 }

    /** Every frame. True: it's time, just now. */
    fun frame(now: Long, minutes: Int, head: DoubleArray): Boolean {
        val dt = if (last == 0L) 0 else now - last; last = now
        if (dt > AWAY) used = 0 else used += dt
        val yaw = Quat.yaw(head); val pitch = Quat.pitch(head); var told = false
        if (minutes == 0) { used = 0; sheet.shown.to = 0.0 }
        else if (used >= minutes * 60_000L) { used = 0; until = now + STAYS; sheet.put(yaw, pitch); sheet.shown.to = 1.0; told = true }
        if (now > until) sheet.shown.to = 0.0
        if (sheet.shown.x > 0.01 && (abs(HandPointer.around((yaw - sheet.goalYaw) * HandPointer.POINTS, 0.0)) > 0.35 * HandPointer.POINTS || abs(pitch - sheet.goalPitch) > 0.3)) sheet.glide(yaw, pitch)
        sheet.step(dt.coerceAtMost(100)); return told
    }
    companion object { const val AWAY = 300_000L; const val STAYS = 12_000L
        /** The note on its sheet, a little below where you look: half its size. */
        const val Y = 330.0; const val W = 560.0; const val H = 92.0 }
}
