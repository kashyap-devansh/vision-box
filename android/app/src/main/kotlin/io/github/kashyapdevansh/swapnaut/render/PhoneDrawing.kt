package io.github.kashyapdevansh.swapnaut.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.telephony.PhoneNumberUtils
import android.text.format.DateFormat
import android.text.format.DateUtils
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.Dialer
import io.github.kashyapdevansh.swapnaut.core.Person
import io.github.kashyapdevansh.swapnaut.core.Recent
import java.util.Date
import java.util.Locale

/** Whom to call: the list or the number pad, and beside it who is chosen. As plain as the calls themselves. */
class PhoneDrawing(private val context: Context, private val pen: CallDrawing) {
    private val bitmap by lazy { Bitmap.createBitmap((2 * Dialer.HALF_W).toInt(), (2 * Dialer.HALF_H).toInt(), Bitmap.Config.ARGB_8888) }
    private val full = Paint(Paint.ANTI_ALIAS_FLAG); private val round = Path()
    // (thin: see-through, on the renderer's glass)
    private val key get() = if (pen.thin) Color.argb(30, 255, 255, 255) else KEY; private val lit get() = if (pen.thin) Color.argb(66, 255, 255, 255) else LIT; private val warm get() = if (pen.thin) Color.argb(98, 255, 255, 255) else pen.lighter(LIT, false)
    private fun box(c: Canvas, k: Dialer.Card, color: Int, corner: Float) { full.color = color; c.drawRoundRect(at(k), corner, corner, full) }
    private fun at(k: Dialer.Card) = RectF((k.x - k.halfW).toFloat(), (k.y - k.halfH).toFloat(), (k.x + k.halfW).toFloat(), (k.y + k.halfH).toFloat())
    private fun said(id: Int) = context.getString(id)
    private fun number(s: String) = PhoneNumberUtils.formatNumber(s, Locale.getDefault().country) ?: s

    /** down: what's pointed at is being pinched. photo: the picture of that address, once it's there. */
    fun draw(m: Dialer, down: Boolean, photo: (String) -> Bitmap?): Bitmap {
        bitmap.eraseColor(Color.TRANSPARENT); val c = Canvas(bitmap); c.translate(Dialer.HALF_W.toFloat(), Dialer.HALF_H.toFloat())
        val w = Dialer.HALF_W.toFloat(); val h = Dialer.HALF_H.toFloat()
        c.save(); round.rewind(); round.addRoundRect(RectF(-w, -h, w, h), 58f, 58f, Path.Direction.CW); c.clipPath(round); if (!pen.thin) c.drawColor(CallDrawing.DARK); full.color = if (pen.thin) Color.argb(18, 255, 255, 255) else SIDE; c.drawRect(0f, -h, w, h, full); c.restore()
        if (m.tab != Dialer.Tab.NUMBER) list(c, m, photo)
        for (k in m.cards) { val hot = k == m.hot || k == m.held; val x = k.x.toFloat(); val y = k.y.toFloat(); val pushed = k == m.held || hot && down
            c.save(); if (pushed) c.scale(0.96f, 0.96f, x, y)
            when (k.kind) {
                Dialer.Kind.TAB -> { val on = k.n == m.tab.ordinal; if (on || hot) box(c, k, if (on) lit else key, 48f); pen.write(c, said(TABS[k.n]), x, y + 12, 34f, 200f, pen.medium, Paint.Align.CENTER, if (on) Color.WHITE else pen.soft) }
                Dialer.Kind.KEY -> { box(c, k, if (!hot) key else if (pen.thin) warm else pen.lighter(KEY, false), 34f); val s = LETTERS[k.n]; pen.write(c, Dialer.KEYS[k.n].toString(), x, y + (if (s.isEmpty()) 20 else 8), 58f, 150f, pen.plain, Paint.Align.CENTER); if (s.isNotEmpty()) pen.write(c, s, x, y + 48, 24f, 180f, pen.plain, Paint.Align.CENTER, pen.soft) }
                Dialer.Kind.HIT -> m.hits.getOrNull(k.n)?.let { box(c, k, if (hot) warm else lit, 34f); person(c, x - k.halfW.toFloat() + 14, y, 84f, it, number(it.number), pen.soft, 2 * k.halfW.toFloat() - 150, photo) }
                Dialer.Kind.DELETE -> { box(c, k, if (hot) warm else lit, 50f); pen.write(c, said(R.string.dial_delete), x, y + 12, 34f, 200f, pen.medium, Paint.Align.CENTER) }
                Dialer.Kind.CALL -> { box(c, k, if (hot) pen.lighter(CallDrawing.GREEN, false) else CallDrawing.GREEN, 62f); if (m.sims.size > 1) { pen.sign(c, R.drawable.call_full, x - 112, y, 24f, Color.WHITE); pen.write(c, m.sims[k.n], x - 74, y + 12, 34f, 210f, pen.medium) } else { pen.sign(c, R.drawable.call_full, x - 62, y, 27f, Color.WHITE); pen.write(c, said(R.string.dial_call), x - 14, y + 15, 42f, 240f, pen.medium) } }
                Dialer.Kind.SEARCH -> { box(c, k, if (hot) lit else key, 52f); val l = x - k.halfW.toFloat(); pen.sign(c, R.drawable.key_find, l + 52, y, 22f, pen.soft); pen.write(c, m.query.ifEmpty { said(R.string.dial_search) }, l + 92, y + 12, 34f, 2 * k.halfW.toFloat() - 124, pen.plain, color = if (m.query.isEmpty()) pen.soft else Color.WHITE) }
                Dialer.Kind.CLEAR -> { box(c, k, if (hot) lit else key, 48f); full.color = pen.soft; full.strokeWidth = 5f; full.strokeCap = Paint.Cap.ROUND; c.drawLine(x - 13, y - 13, x + 13, y + 13, full); c.drawLine(x - 13, y + 13, x + 13, y - 13, full) }
                Dialer.Kind.ROW -> Unit
            }
            c.restore()
        }
        who(c, m, photo); return bitmap
    }
    private fun list(c: Canvas, m: Dialer, photo: (String) -> Bitmap?) {
        val l = Dialer.LEFT.toFloat(); val top = Dialer.LIST.toFloat(); val step = Dialer.STEP.toFloat(); val high = step * Dialer.ROWS
        if (m.rows.isEmpty()) { if (m.loaded) lines(c, said(if (m.refused) R.string.dial_refused else if (m.query.isNotEmpty()) R.string.dial_nobody else R.string.dial_none), l, 100f, 36f, 600f); return }
        c.save(); c.clipRect(-Dialer.HALF_W.toFloat(), top, 0f, top + high); val first = (m.scroll.x / step).toInt().coerceAtLeast(0)
        for (i in first..minOf(first + Dialer.ROWS, m.rows.size - 1)) {
            val r = m.rows[i]; val y = top + (i + 0.5f) * step - m.scroll.x.toFloat(); val picked = m.phone.picked == r.person; val hot = m.held?.n == i && !m.rolling || m.held == null && m.hot?.kind == Dialer.Kind.ROW && m.hot?.n == i
            if (picked || hot) { full.color = if (picked) lit else key; c.drawRoundRect(RectF(l - 350, y - step / 2 + 4, l + 350, y + step / 2 - 4), 34f, 34f, full) }
            val t = r.recent
            person(c, l - 324, y, 84f, r.person, if (t == null) number(r.person.number) else said(when (t.kind) { Recent.Kind.IN -> R.string.dial_in; Recent.Kind.OUT -> R.string.dial_out; Recent.Kind.MISSED -> R.string.dial_missed }) + ", " + time(t.at), if (t?.kind == Recent.Kind.MISSED) MISSED else pen.soft, 520f, photo)
        }
        c.restore()
        // How far down the list you are
        if (m.rows.size > Dialer.ROWS) { val part = high * Dialer.ROWS / m.rows.size; val long = maxOf(part, 50f); val y = top + (high - long) * (m.scroll.x / ((m.rows.size - Dialer.ROWS) * step)).toFloat().coerceIn(0f, 1f); full.color = lit; c.drawRoundRect(RectF(-24f, y, -16f, y + long), 4f, 4f, full) }
    }
    private fun time(t: Long) = if (DateUtils.isToday(t)) DateFormat.getTimeFormat(context).format(Date(t)) else DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString()
    private fun person(c: Canvas, x: Float, y: Float, size: Float, p: Person, below: String, color: Int, room: Float, photo: (String) -> Bitmap?) {
        pen.picture(c, RectF(x, y - size / 2, x + size, y + size / 2), size / 2, p.photo?.let(photo), p.name)
        pen.write(c, p.name.ifBlank { number(p.number) }, x + size + 26, y - 4, 39f, room, pen.medium); pen.write(c, below, x + size + 26, y + 36, 29f, room, pen.plain, color = color)
    }
    /** The right half: who is chosen; or what's typed; or what to do. */
    private fun who(c: Canvas, m: Dialer, photo: (String) -> Bitmap?) {
        val low = Dialer.CALL_Y.toFloat(); if (m.calling) { full.color = lit; val r = Dialer.RIGHT.toFloat(); c.drawRoundRect(RectF(r - 324, low - 62, r + 324, low + 62), 62f, 62f, full); pen.write(c, said(R.string.dial_calling), r, low + 14, 40f, 600f, pen.medium, Paint.Align.CENTER) }
        val note = if (m.message != 0) said(m.message) else if (m.sims.size > 1 && m.number != null && !m.calling) said(R.string.dial_which) else ""; if (note.isNotEmpty()) pen.write(c, note, Dialer.RIGHT.toFloat(), low - 80, 31f, 700f, pen.plain, Paint.Align.CENTER, if (m.message != 0) MISSED else pen.soft)
        val x = Dialer.RIGHT.toFloat(); val p = m.phone.picked; val typed = m.phone.typed
        if (p != null) {
            pen.picture(c, RectF(x - 145, -410f, x + 145, -50f), 58f, p.photo?.let(photo), p.name)
            val named = p.name.isNotBlank(); pen.write(c, p.name.ifBlank { number(p.number) }, x, 48f, 66f, 640f, pen.medium, Paint.Align.CENTER); pen.write(c, if (named) number(p.number) else said(R.string.dial_unknown), x, 108f, 36f, 640f, pen.plain, Paint.Align.CENTER, pen.soft)
        } else if (m.tab != Dialer.Tab.NUMBER) { if (m.rows.isNotEmpty()) lines(c, said(R.string.dial_pick), x, -10f, 38f, 560f) }
        else if (typed.isEmpty()) lines(c, said(R.string.dial_type), x, -10f, 38f, 560f)
        else {
            pen.write(c, number(typed), x, -290f, 78f, 640f, pen.plain, Paint.Align.CENTER); val known = m.name
            pen.write(c, known ?: if (m.hits.isEmpty()) said(R.string.dial_unknown) else "", x, -224f, 36f, 640f, pen.plain, Paint.Align.CENTER, pen.soft)
        }
    }
    /** Over as many lines as it needs. */
    private fun lines(c: Canvas, s: String, x: Float, y: Float, size: Float, room: Float) {
        full.textSize = size; full.typeface = pen.plain; val all = ArrayList<String>(); var line = ""
        for (word in s.split(' ')) { val longer = if (line.isEmpty()) word else "$line $word"; if (full.measureText(longer) > room && line.isNotEmpty()) { all.add(line); line = word } else line = longer }
        all.add(line); all.forEachIndexed { i, t -> pen.write(c, t, x, y + (i - (all.size - 1) / 2f) * size * 1.35f, size, room, pen.plain, Paint.Align.CENTER, pen.soft) }
    }
    private companion object {
        val SIDE = Color.rgb(38, 41, 50); val KEY = Color.rgb(45, 48, 56); val LIT = Color.rgb(56, 60, 72); val MISSED = Color.rgb(255, 138, 134)
        val TABS = intArrayOf(R.string.dial_recent, R.string.dial_contacts, R.string.dial_number)
        val LETTERS = arrayOf("", "ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ", "", "+", "")
    }
}
