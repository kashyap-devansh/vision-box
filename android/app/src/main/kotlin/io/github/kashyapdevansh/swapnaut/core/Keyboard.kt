package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.max

/** What's in the text box you type into. before, after: the text round the caret; secret: a password, of which only the length is
 *  known; go: what the big key does. */
data class Field(val before: String, val after: String = "", val secret: Boolean = false, val go: Go = Go.GO) { enum class Go { GO, SEARCH, SEND, NEXT, DONE, ENTER } }

/* The keyboard below the window you type into (chosen by the user from drawings, 29 December 2026: drawing 2, bend A): one
   board, bent towards you and tilted like one on a desk. The letter you point at grows. Sizes from its middle, y down. */
class Keyboard(halfW: Double, size: Double = 1.0) {
    enum class Kind { LETTER, SHIFT, DELETE, SIGNS, TONGUE, SPACE, GO, VOICE, CLOSE, WORD }
    enum class Page { LATIN, HINDI, SIGNS }
    enum class Shift { OFF, ONCE, LOCK }
    /** text: what it types; upper: with shift. small: a number above the letters. */
    class Key(val kind: Kind, val text: String, val upper: String, val x: Double, val y: Double, val halfW: Double, val halfH: Double, val small: Boolean = false) {
        fun away(px: Double, py: Double) = max(abs(px - x) - halfW, abs(py - y) - halfH)
    }

    val sheet = WebWindow(size * halfW * WIDE / HALF_W * (WebWindow.W / 2), FAR, bend = size * halfW * BEND, tilt = TILT).apply { shown.set(0.0); shown.to = 0.0 }
    val open get() = sheet.shown.to == 1.0
    /** Where the user put it: how far to the left of its window's middle and below it (radians), and how far away. Null: it
     *  finds its own place under the window. */
    class Place(val aside: Double, val low: Double, val far: Double)
    var place: Place? = null
    /** The window it types into. */
    var id = 0; private set
    var page = Page.LATIN; private set
    /** The letters to come back to from the signs. */
    var hindi = false; private set
    var shift = Shift.OFF; private set
    var field = Field(""); private set
    /** Up to three words the one begun could become. */
    var words = emptyList<String>(); private set
    var listening = false
    /** The key pointed at; `lit` stays with it while its light goes out. */
    var hot: Key? = null; var lit: Key? = null; private set
    val hotness = Spring(0.0, 0.14)
    /** Goes up with every change of what is to be drawn: the keys; the text and the words above them. */
    var keysState = 1; private set
    var topState = 1; private set
    /** The lists; they come a little later than the app. */
    var latin = Words.NONE; var devanagari = Words.NONE

    /** Counts what was sent to the page: an answer that's older than the last key says nothing new. */
    var sent = 0; private set
    private var likely = emptyMap<Char, Double>()

    private val chips = listOf(-430.0, 0.0, 430.0).map { Key(Kind.WORD, "", "", it, CHIP_Y, 205.0, 43.0) }
    private val round = listOf(Key(Kind.VOICE, "", "", -ROUND_X, TEXT_Y, 59.0, 59.0), Key(Kind.CLOSE, "", "", ROUND_X, TEXT_Y, 59.0, 59.0))
    private val layouts = mapOf(
        Page.LATIN to layout("qwertyuiop", "asdfghjkl", "zxcvbnm", "QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"),
        // The order Indian keyboards have (InScript)
        Page.HINDI to layout("ौैाीूबहगदजड", "ोे्िुपरकतचट", "ृंमनवलसशय", "औऐआईऊभङघधझढ", "ओएअइउफःखथछठ", "ऋँण़ॉळषऑञ"),
        Page.SIGNS to layout("@#₹_&-+()/", "*\"':;!?,.", "=%~|<>\\", "€$£^{}[]°•", "«»“”‘’¿¡…", "≈‰¬¦≤≥÷"))
    /** All that can be pressed now, words last. */
    val keys get() = layouts.getValue(page)
    fun chip(i: Int) = chips[i]
    val rounds get() = round

    fun textOf(k: Key) = if (k.kind == Kind.LETTER && shift != Shift.OFF) k.upper else k.text

    fun show(window: Int, f: Field) { val again = open && id == window; id = window; if (!again) { listening = false; sent = 0; hot = null; lit = null; hotness.set(0.0); shift = Shift.OFF; page = if (hindi) Page.HINDI else Page.LATIN; keysState++ }; put(f); sheet.shown.to = 1.0 }
    fun hide() { sheet.shown.to = 0.0; hot = null; listening = false }
    /** What the page says is in the box, after so many keys. */
    fun take(f: Field, after: Int) { if (after == sent && f != field) put(f) }
    private fun put(given: Field) {
        // (a password is only ever counted here, whatever the page says)
        val f = if (given.secret) given.copy(before = dots(given.before.length), after = dots(given.after.length)) else given
        if (f.go != field.go || f.secret != field.secret) keysState++; field = f; think() }
    /** The word begun, if it's one. */
    private val begun get() = if (field.secret) "" else field.before.takeLastWhile { it.isLetter() || it in '\u0900'..'\u0963' }
    private fun think() {
        val list = if (page == Page.HINDI || begun.any { it >= '\u0900' }) devanagari else latin; val b = begun; val low = b.lowercase()
        words = if (id == NAMES || field.secret || field.after.firstOrNull()?.isLetter() == true) emptyList() else list.begin(low).map { w -> if (b.length > 1 && b == b.uppercase() && b != low) w.uppercase() else b + w.drop(b.length) }
        likely = if (id == NAMES || field.secret || page == Page.SIGNS) emptyMap() else list.next(low)
        topState++
    }
    /** What the first word would add, in grey behind your text. */
    val rest get() = if (begun.length < 2 || field.after.isNotEmpty()) "" else words.firstOrNull()?.drop(begun.length) ?: ""

    /** What a key does to the text: so many letters away, then these. Null: nothing. */
    class Edit(val away: Int, val text: String)
    fun press(k: Key): Edit? {
        return when (k.kind) {
            Kind.LETTER -> { val t = textOf(k); if (shift == Shift.ONCE) { shift = Shift.OFF; keysState++ }; edit(0, t) }
            Kind.SPACE -> edit(0, " ")
            Kind.DELETE -> if (field.before.isEmpty()) Edit(1, "").also { sent++ } else edit(1, "")
            Kind.WORD -> { val w = words.getOrNull(chips.indexOf(k)) ?: return null; edit(begun.length, "$w ") }
            Kind.SHIFT -> { shift = Shift.entries[(shift.ordinal + 1) % 3]; keysState++; null }
            Kind.SIGNS -> { turn(if (page != Page.SIGNS) Page.SIGNS else if (hindi) Page.HINDI else Page.LATIN); null }
            Kind.TONGUE -> { hindi = page != Page.HINDI; turn(if (hindi) Page.HINDI else Page.LATIN); null }
            Kind.GO, Kind.VOICE, Kind.CLOSE -> null
        }
    }
    /** Spoken, or from elsewhere. */
    fun say(text: String): Edit { val b = field.before; return edit(0, (if (field.secret || b.isEmpty() || b.last().isWhitespace()) "" else " ") + text) }
    /** Shown at once; the page's answer comes later. */
    private fun edit(away: Int, text: String): Edit { sent++; field = field.copy(before = field.before.dropLast(away) + if (field.secret) dots(text.length) else text); think(); return Edit(away, text) }
    private fun dots(n: Int) = "\u2022".repeat(n)
    private fun turn(p: Page) { page = p; shift = Shift.OFF; hot = null; lit = null; keysState++; think() }

    /** What a point is on. The letter likely to come next is a little easier to hit, and so is the one you're on: neither can
     *  be seen. */
    fun find(x: Double, y: Double): Key? {
        var best: Key? = null; var far = REACH
        fun look(k: Key) { var d = k.away(x, y); if (d >= REACH) return; if (d < 0) d = max(d, -PULL - STAY); if (k.kind == Kind.LETTER && !k.small) d -= PULL * (likely[k.text[0]] ?: 0.0); if (k === lit && hot != null) d -= STAY; if (d < far) { far = d; best = k } }
        for (k in keys) look(k); for (k in round) look(k)
        for (i in words.indices) look(chips[i])
        return best
    }
    fun covers(x: Double, y: Double) = abs(x) < HALF_W && abs(y) < HALF_H || abs(x) < HALF_W && y > 0 && y < GRAB_Y + 110
    /** Where it can be taken hold of: its lower edge, the whole width though the bar is short, and your text. */
    fun grabs(x: Double, y: Double) = y > HALF_H - 12 || abs(x) < TEXT_W && abs(y - TEXT_Y) < 59
    fun point(k: Key?) { if (k != null && k !== lit) { hotness.set(0.0); lit = k }; hot = k }
    fun step(dt: Long) { hotness.to = if (hot != null) 1.0 else 0.0; hotness.step(dt); sheet.step(dt) }

    companion object {
        /** In place of a window's number: it types a person's name, and the words of the language are no help. */
        const val NAMES = Int.MIN_VALUE
        const val HALF_W = 1612.0; const val HALF_H = 530.0
        /** Metres from you; half its width, and how round it's bent, for a window of half a metre's half width 1. */
        const val FAR = 1.32; private const val WIDE = 0.845; private const val BEND = 0.95; private const val TILT = 0.15
        const val GRAB_Y = HALF_H + 40
        /** The round keys beside your text, and half the text's width. */
        const val ROUND_X = HALF_W - 209; const val TEXT_W = HALF_W - 300
        const val TEXT_Y = -434.0; const val CHIP_Y = -310.0
        private const val LEFT = -1502.0; private const val W = 208.0; private const val GAP = 20.0; private const val U = W + GAP; private const val H = 138.0; private const val TOP = -91.0
        /** So far beside a key it still counts; how much a likely letter pulls; how much the one you're on. */
        private const val REACH = 30.0; private const val PULL = 24.0; private const val STAY = 12.0

        /** Rows of letters over the whole width, whatever their number; shift and delete beside the last one. */
        private fun layout(a: String, b: String, c: String, a2: String, b2: String, c2: String): List<Key> {
            val all = ArrayList<Key>(); fun key(k: Kind, t: String, t2: String, left: Double, width: Double, y: Double) = all.add(Key(k, t, t2, left + width / 2, y, width / 2, H / 2))
            for (i in 0..9) { val t = ((i + 1) % 10).toString(); all.add(Key(Kind.LETTER, t, t, LEFT + i * U + W / 2, TOP - 120, W / 2, 35.0, true)) }
            fun row(s: String, s2: String, from: Double, to: Double, y: Double) { val u = (to - from + GAP) / s.length; for (i in s.indices) key(Kind.LETTER, s[i].toString(), s2[i].toString(), from + i * u, u - GAP, y) }
            val right = LEFT + 10 * U - GAP; val side = if (c.length > 7) 0.25 * U else 0.0; val y3 = TOP + 2 * (H + GAP); val y4 = TOP + 3 * (H + GAP)
            row(a, a2, LEFT, right, TOP); if (b.length < 10) row(b, b2, LEFT + U / 2, right - U / 2, TOP + H + GAP) else row(b, b2, LEFT, right, TOP + H + GAP)
            key(Kind.SHIFT, "", "", LEFT, 1.5 * U - GAP - side, y3); row(c, c2, LEFT + 1.5 * U - side, right - 1.5 * U + side, y3); key(Kind.DELETE, "", "", right - 1.5 * U + GAP + side, 1.5 * U - GAP - side, y3)
            key(Kind.SIGNS, "", "", LEFT, 1.5 * U - GAP, y4); key(Kind.TONGUE, "", "", LEFT + 1.5 * U, 1.5 * U - GAP, y4); key(Kind.SPACE, "", "", LEFT + 3 * U, 3 * U - GAP, y4)
            key(Kind.LETTER, ".", ".", LEFT + 6 * U, 0.9 * U - GAP, y4); key(Kind.LETTER, ".com", ".com", LEFT + 6.9 * U, 1.2 * U - GAP, y4); key(Kind.GO, "", "", LEFT + 8.1 * U, 1.9 * U - GAP, y4)
            // The numbers once more, large, as on a calculator
            for ((r, s) in listOf("789", "456", "123", "+0-").withIndex()) for (i in 0..2) key(Kind.LETTER, s[i].toString(), s[i].toString(), right + 80 + i * U, W, TOP + r * (H + GAP))
            return all
        }
    }
}
