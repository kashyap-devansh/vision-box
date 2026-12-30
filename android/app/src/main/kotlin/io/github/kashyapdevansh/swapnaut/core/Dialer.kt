package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.round

/* Calling somebody from the box (the user's choice from drawings, 30 December 2026: list and person): at the left the last calls,
   the contacts or a number pad; at the right who is chosen, or the number typed, and the green button. Only what's written there
   is ever called: people who fit a typed number stand below it, to be picked. Sizes in a window's pixels, from the middle, y down. */
class Dialer(halfW: Double) {
    enum class Tab { RECENT, CONTACTS, NUMBER }
    enum class Kind { TAB, ROW, HIT, KEY, DELETE, CALL, SEARCH, CLEAR }
    data class Card(val kind: Kind, val n: Int, val x: Double, val y: Double, val halfW: Double, val halfH: Double) {
        fun away(px: Double, py: Double) = max(abs(px - x) - halfW, abs(py - y) - halfH)
    }
    data class Row(val person: Person, val recent: Recent?)

    val sheet = WebWindow(halfW, 2.0, 0).apply { shown.set(0.0); shown.to = 0.0 }
    val open get() = sheet.shown.to == 1.0
    val phone = Phone()
    var tab = Tab.RECENT; private set
    var rows = emptyList<Row>(); private set
    /** Who fits what's typed: the first two. */
    var hits = emptyList<Person>(); private set
    /** The lists are here; refused: the phone doesn't let us see them. */
    var loaded = false; private set
    var refused = false; private set
    /** Goes up with everything that looks different. */
    var changes = 0; private set
    /** So far the list is pulled up (pixels). */
    val scroll = Spring(0.0, 0.18)
    private val most get() = max(0.0, (rows.size - ROWS) * STEP)
    var hot: Card? = null
    /** What's being pressed, of those that act at once or can be pulled. */
    var held: Card? = null; private set

    fun show() { calling = false; message = 0; phone.clear(); hits = emptyList(); turn(Tab.RECENT); sheet.shown.to = 1.0 }
    /** What's looked for among the contacts. */
    var query = ""; private set
    fun search(q: String) { query = q; if (tab != Tab.CONTACTS) { phone.unpick(); tab = Tab.CONTACTS }; scroll.set(0.0); message = 0; list() }
    /** The phone's SIMs, if it has two and none of them is set for calls: then each has a button of its own. */
    var sims = emptyList<String>(); private set
    /** It was told to call, and hasn't begun yet; and why it didn't (a text's number, 0: nothing to say). */
    var calling = false; private set
    var message = 0; private set
    fun begin() { calling = true; message = 0; changes++ }
    fun fail(why: Int) { calling = false; message = why; changes++ }
    fun hide() { calling = false; sheet.shown.to = 0.0; hot = null; held = null }
    fun fill(people: List<Person>, recents: List<Recent>, refused: Boolean, sims: List<String> = emptyList()) { this.sims = sims; phone.people = people; phone.recents = recents; this.refused = refused; loaded = true; list(); match() }
    fun turn(t: Tab) { query = ""; message = 0; if (t != tab) phone.unpick(); tab = t; hot = null; scroll.set(0.0); list() }
    private fun list() {
        rows = when (tab) {
            Tab.RECENT -> phone.recents.map { r -> val p = phone.find(r.number); Row(Person(p?.name ?: r.name ?: "", r.number, p?.star == true, p?.photo), r) }
            Tab.CONTACTS -> phone.search(query).map { Row(it, null) }
            Tab.NUMBER -> emptyList()
        }
        scroll.to = scroll.to.coerceIn(0.0, most); changes++
    }
    private fun match() { hits = if (phone.typed.length < 2) emptyList() else phone.hits.take(HITS); changes++ }

    /** What the green button calls: just what's written above it. */
    val number: String? get() = if (tab == Tab.NUMBER) phone.number else phone.picked?.number
    val name: String? get() = (phone.picked?.name ?: number?.let { phone.find(it)?.name })?.takeIf { it.isNotBlank() }

    /** The buttons that are there now; the list's rows not among them. */
    val cards: List<Card> get() = buildList {
        addAll(TABS)
        if (tab == Tab.NUMBER) { addAll(PAD); if (phone.picked == null) { for (i in hits.indices) add(Card(Kind.HIT, i, RIGHT, HIT_Y + i * HIT_STEP, INNER, HIT_H)); if (phone.typed.isNotEmpty()) add(DELETE) } }
        else { val some = query.isNotEmpty(); add(Card(Kind.SEARCH, 0, if (some) LEFT - 50 else LEFT, SEARCH_Y, if (some) LEFT_W - 50 else LEFT_W, 52.0)); if (some) add(Card(Kind.CLEAR, 0, LEFT + 302, SEARCH_Y, 48.0, 48.0)) }
        if (number != null && !calling) { if (sims.size > 1) for (i in 0..1) add(Card(Kind.CALL, i, RIGHT + (2 * i - 1) * 166.0, CALL_Y, 158.0, 62.0)) else add(CALL) }
    }
    fun find(x: Double, y: Double): Card? {
        if (!open) return null
        if (tab != Tab.NUMBER && abs(x - LEFT) < LEFT_W && y > LIST && y < LIST + ROWS * STEP) { val i = floor((y - LIST + scroll.x) / STEP).toInt(); return if (i in rows.indices) Card(Kind.ROW, i, LEFT, LIST + (i + 0.5) * STEP - scroll.x, LEFT_W, STEP / 2) else null }
        return cards.map { it to it.away(x, y) }.filter { it.second < 12 }.minByOrNull { it.second }?.first
    }
    fun outside(x: Double, y: Double) = abs(x) > HALF_W + 60 || abs(y) > HALF_H + 60

    /** A tab, or somebody who fits. */
    fun press(c: Card) { when (c.kind) { Kind.TAB -> turn(Tab.entries[c.n]); Kind.HIT -> hits.getOrNull(c.n)?.let(phone::pick); Kind.CLEAR -> search(""); else -> Unit }; message = 0; changes++ }

    // The pad types as the fingers meet, as the keyboard does. A row can be pulled: then the list moves, and nobody is picked
    private var row: Row? = null; private var startV = 0.0; private var from = 0.0; private var lastV = 0.0; private var lastT = 0L; private var speed = 0.0; private var again = 0L; private var plus = false
    var rolling = false; private set
    fun grab(c: Card, v: Double, t: Long) {
        message = 0; held = c; startV = v; lastV = v; lastT = t; from = scroll.to; speed = 0.0; rolling = false; row = if (c.kind == Kind.ROW) rows.getOrNull(c.n) else null; again = t + LONG; plus = false
        if (c.kind == Kind.KEY) { val k = KEYS[c.n]; plus = k == '0' && phone.typed.isEmpty(); phone.type(k); match() } else if (c.kind == Kind.DELETE) { phone.delete(); match() }
        changes++
    }
    fun pull(v: Double, t: Long) {
        val c = held ?: return
        when (c.kind) {
            Kind.KEY -> if (plus && t >= again) { plus = false; phone.delete(); phone.type('+'); match() }
            Kind.DELETE -> if (t >= again && phone.typed.isNotEmpty()) { again = t + 90; phone.delete(); match() }
            Kind.ROW -> {
                if (t > lastT) { speed = 0.7 * speed + 0.3 * (lastV - v) / (t - lastT); lastV = v; lastT = t }
                val d = startV - v; if (!rolling && abs(d) > SLIP) { rolling = true; startV = v }
                if (rolling) scroll.to = (from + (startV - v) * GAIN).coerceIn(0.0, most)
            }
            else -> Unit
        }
    }
    fun let(cancelled: Boolean) {
        // (it glides on a little, and stops with whole rows)
        if (rolling) scroll.to = (round((scroll.to + speed * GLIDE) / STEP) * STEP).coerceIn(0.0, most) else if (!cancelled) row?.let { phone.pick(it.person) }
        held = null; row = null; rolling = false; changes++
    }
    fun step(dt: Long) { scroll.step(dt); sheet.step(dt) }

    companion object {
        const val HALF_W = 780.0; const val HALF_H = 470.0
        /** The middles of the two halves; how wide what's in them may be (half). */
        const val LEFT = -390.0; const val LEFT_W = 350.0; const val RIGHT = 390.0; const val INNER = 324.0
        const val SEARCH_Y = -262.0; const val LIST = -188.0; const val STEP = 122.0; const val ROWS = 5; const val CALL_Y = 360.0
        const val HIT_Y = -120.0; const val HIT_STEP = 122.0; const val HIT_H = 56.0; const val HITS = 2
        const val KEYS = "123456789*0#"
        private const val SLIP = 34.0; private const val GAIN = 1.5; private const val GLIDE = 420.0; private const val LONG = 550L
        private val TABS = Tab.entries.map { Card(Kind.TAB, it.ordinal, LEFT + (it.ordinal - 1) * 237.0, -384.0, 113.0, 48.0) }
        private val PAD = KEYS.indices.map { Card(Kind.KEY, it, LEFT + (it % 3 - 1) * 225.0, -224.5 + it / 3 * 187.0, 104.5, 85.5) }
        private val DELETE = Card(Kind.DELETE, 0, RIGHT, 196.0, 120.0, 50.0)
        private val CALL = Card(Kind.CALL, 0, RIGHT, CALL_Y, INNER, 62.0)
    }
}
