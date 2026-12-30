package io.github.kashyapdevansh.swapnaut.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.Booth
import io.github.kashyapdevansh.swapnaut.core.Hall
import kotlin.math.roundToInt

/** What's written on the cinema's controls. Few words, and only small pictures: they change while you pull. */
class BoothDrawing(private val context: Context) {
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL); private val plain = Typeface.create("sans-serif", Typeface.NORMAL)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val names = HashMap<Booth.Stand, Bitmap>(); private val lines = HashMap<Booth.Stand, Bitmap>()
    private val shape = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun word(id: Int) = context.getString(id)
    private fun write(c: Canvas, s: String, x: Double, size: Float, room: Double, align: Paint.Align, color: Int = Color.WHITE, soft: Boolean = false) {
        text.typeface = if (soft) plain else medium; text.textAlign = align; text.textSize = size; text.color = color; text.alpha = if (soft) 205 else 255
        val w = text.measureText(s); if (w > room) text.textSize = size * (room / w).toFloat()
        c.drawText(s, x.toFloat(), text.textSize * 0.35f, text)
    }
    private fun blank(b: Bitmap): Canvas { b.eraseColor(Color.TRANSPARENT); return Canvas(b).apply { translate(b.width / 2f, b.height / 2f) } }

    /** The row to choose from: dark letters on the light one. */
    fun names(s: Booth.Stand): Bitmap {
        val b = names.getOrPut(s) { Bitmap.createBitmap((2 * s.half).toInt(), (2 * Booth.ROW_H).toInt(), Bitmap.Config.ARGB_8888) }; val c = blank(b)
        for (t in s.tabs) write(c, word(NAMES.getValue(t)), s.x(t), 42f, Booth.TAB_W - 50, Paint.Align.CENTER, if (t == s.tab) INK else Color.WHITE)
        return b
    }

    /** Under the window: what it is, and how much. */
    fun line(s: Booth.Stand, seat: Int, opening: Boolean, at: Hall): Bitmap {
        val b = lines.getOrPut(s) { wide() }; val c = blank(b); val w = s.tab
        when (w) {
            Booth.Tab.SEAT -> {
                val to = if (s.sheet.shown.to == 1.0) pointed else -1; val there = to >= 0 && to != seat; val p = at.seats[if (there) to else seat]
                left(c, context.getString(R.string.booth_place, p.ticket, p.number)); right(c, word(if (there) R.string.booth_go else R.string.booth_here), !there)
            }
            Booth.Tab.WAY -> Unit
            Booth.Tab.HALLS -> for (h in Hall.ALL) if (h.number >= 2) hall(c, h, at)
            Booth.Tab.OPENING -> {
                left(c, word(R.string.booth_play)); text.typeface = plain; text.textSize = 34f; val x = 800f; shape.color = if (opening) WARM else Color.argb(90, 255, 255, 255)
                c.drawRoundRect(RectF(x - 96, -26f, x, 26f), 26f, 26f, shape); shape.color = Color.WHITE; c.drawCircle(if (opening) x - 26 else x - 70, 0f, 20f, shape)
                write(c, word(R.string.booth_always), x - 124.0, 43f, 420.0, Paint.Align.RIGHT, soft = true)
            }
            else -> { left(c, "$percent"); right(c, word(R.string.booth_pull)) }
        }
        return b
    }
    /** What the window shows now, for line(). */
    var pointed = -1; var percent = 0
    fun percent(x: Double) = (x.coerceIn(0.0, 1.0) * 100).roundToInt()
    fun upper(at: Hall): Bitmap { val b = uppers ?: wide().also { uppers = it }; val c = blank(b); for (h in Hall.ALL) if (h.number < 2) hall(c, h, at); return b }
    private var uppers: Bitmap? = null

    /** The ticket that asks whether you want to go (the user's choice, number 3 of the drawings). The end to tear off is a picture of its own. */
    fun ticket(at: Hall, seat: Int, stay: Boolean): Bitmap {
        val w = (Booth.TICKET_W / 2 + Booth.TEAR_X).toFloat(); val h = Booth.TICKET_H.toFloat(); val c = sheet(0, w, h); val s = at.seats[seat]
        paper.color = Color.WHITE; paper.shader = LinearGradient(0f, 0f, w, h, intArrayOf(Color.rgb(226, 212, 184), Color.rgb(214, 196, 162), Color.rgb(198, 178, 142)), null, Shader.TileMode.CLAMP); c.drawPath(piece(w, h, false), paper); paper.shader = null
        line(Color.argb(140, 120, 38, 24), 2.5f); c.drawRoundRect(RectF(22f, 22f, w - 44, h - 22), 12f, 12f, paper); paper.style = Paint.Style.FILL
        text.letterSpacing = 0.18f; at(c, word(NAME[at.number]).uppercase(), 58f, 70f, 29f, 560.0, RED); text.letterSpacing = 0f; at(c, word(R.string.booth_way), 56f, 146f, 74f, w - 120.0, INK)
        for ((k, p) in listOf(word(R.string.booth_row) to s.ticket, word(R.string.booth_seat) to s.number).withIndex()) { at(c, p.first, 58f + 128 * k, 244f, 29f, 116.0, FAINT); at(c, "${p.second}", 58f + 128 * k, 300f, 60f, 116.0, INK) }
        val r = RectF(w - 334, 246f, w - 70, 334f); if (stay) { paper.color = RED; c.drawRoundRect(r, 44f, 44f, paper) } else { line(RED, 3.5f); c.drawRoundRect(r, 44f, 44f, paper); paper.style = Paint.Style.FILL }
        c.save(); c.translate(r.centerX(), r.centerY()); write(c, word(R.string.booth_stay), 0.0, 42f, 230.0, Paint.Align.CENTER, if (stay) CREAM else RED); c.restore(); return sheets[0]!!
    }
    fun end(hot: Boolean): Bitmap {
        val w = (Booth.TICKET_W / 2 - Booth.TEAR_X).toFloat(); val h = Booth.TICKET_H.toFloat(); val c = sheet(1, w, h)
        paper.color = Color.WHITE; paper.shader = LinearGradient(0f, 0f, w, h, if (hot) Color.rgb(186, 66, 44) else Color.rgb(150, 50, 34), if (hot) Color.rgb(146, 44, 28) else Color.rgb(112, 32, 21), Shader.TileMode.CLAMP); c.drawPath(piece(w, h, true), paper); paper.shader = null
        c.translate(w / 2 + 6, h / 2 - 26); write(c, word(R.string.cinema_out), 0.0, 62f, w - 50.0, Paint.Align.CENTER, CREAM); c.translate(0f, 66f); write(c, word(R.string.booth_tear), 0.0, 31f, w - 44.0, Paint.Align.CENTER, CREAM, true); return sheets[1]!!
    }
    fun shade(): Bitmap { val w = Booth.TICKET_W.toFloat(); val h = Booth.TICKET_H.toFloat(); val b = Bitmap.createBitmap(((w + 180) / 4).toInt(), ((h + 180) / 4).toInt(), Bitmap.Config.ARGB_8888); val c = Canvas(b); c.scale(0.25f, 0.25f); paper.color = Color.argb(190, 0, 0, 0); paper.maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL); c.drawRoundRect(RectF(90f, 90f, w + 90, h + 90), 30f, 30f, paper); paper.maskFilter = null; return b }
    private val sheets = arrayOfNulls<Bitmap>(2); private val paper = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun line(color: Int, wide: Float) { paper.style = Paint.Style.STROKE; paper.strokeWidth = wide; paper.color = color }
    private fun at(c: Canvas, s: String, x: Float, y: Float, size: Float, room: Double, color: Int) { c.save(); c.translate(x, y); write(c, s, 0.0, size, room, Paint.Align.LEFT, color); c.restore() }
    /** Sharp also from close by; PAD of nothing all round, for clean edges. */
    private fun sheet(n: Int, w: Float, h: Float): Canvas { val b = sheets[n] ?: Bitmap.createBitmap(((w + 2 * PAD) * FINE).toInt(), ((h + 2 * PAD) * FINE).toInt(), Bitmap.Config.ARGB_8888).also { sheets[n] = it }; b.eraseColor(Color.TRANSPARENT); return Canvas(b).apply { scale(FINE, FINE); translate(PAD.toFloat(), PAD.toFloat()) } }
    /** Its shape: round corners, and small half holes where it tears, a large one at each end of them. */
    private fun piece(w: Float, h: Float, end: Boolean): Path {
        val p = Path().apply { addRoundRect(RectF(0f, 0f, w, h), if (end) floatArrayOf(0f, 0f, 22f, 22f, 22f, 22f, 0f, 0f) else floatArrayOf(22f, 22f, 0f, 0f, 0f, 0f, 22f, 22f), Path.Direction.CW) }
        val holes = Path(); val x = if (end) 0f else w; holes.addCircle(x, 0f, 26f, Path.Direction.CW); holes.addCircle(x, h, 26f, Path.Direction.CW); var y = 44f; while (y < h - 38) { holes.addCircle(x, y, 5f, Path.Direction.CW); y += 19f }
        p.op(holes, Path.Op.DIFFERENCE); return p
    }
    private fun wide() = Bitmap.createBitmap(Booth.W.toInt(), (2 * RoomRenderer.LINE_H).toInt(), Bitmap.Config.ARGB_8888)
    private fun left(c: Canvas, s: String) = write(c, s, -LEFT, 54f, 900.0, Paint.Align.LEFT)
    private fun right(c: Canvas, s: String, warm: Boolean = false) = write(c, s, LEFT, 43f, 800.0, Paint.Align.RIGHT, if (warm) WARM else Color.WHITE, !warm)
    /** A hall to choose: its name, below it how large it is (user's wish), and beside them what a pinch does. */
    private fun hall(c: Canvas, h: Hall, at: Hall) {
        val here = h === at; val x = if (h.number % 2 == 0) -444.0 else 444.0
        c.save(); c.translate(0f, -30f); write(c, word(NAME[h.number]), x - 370, 44f, 400.0, Paint.Align.LEFT); c.translate(0f, 48f)
        write(c, context.getString(R.string.booth_size, word(SIZE[h.number]), java.text.DecimalFormat("0.#").format(h.wide)), x - 370, 34f, 430.0, Paint.Align.LEFT, soft = true)
        write(c, word(if (here) R.string.booth_now else R.string.booth_enter), x + 370, 34f, 290.0, Paint.Align.RIGHT, if (here) WARM else Color.WHITE, !here); c.restore()
    }

    companion object {
        const val PAD = 4.0; private const val FINE = 1.3f; private val RED = Color.rgb(122, 42, 28); private val CREAM = Color.rgb(246, 226, 194); private val FAINT = Color.rgb(116, 86, 60)
        private const val LEFT = 820.0; private val INK = Color.rgb(28, 24, 22); private val WARM = Color.rgb(255, 205, 150)
        private val NAME = intArrayOf(R.string.booth_black, R.string.booth_red, R.string.booth_giant, R.string.booth_biggest)
        private val SIZE = intArrayOf(R.string.booth_medium, R.string.booth_small, R.string.booth_big, R.string.booth_huge)
        private val NAMES = mapOf(Booth.Tab.SEAT to R.string.booth_seat, Booth.Tab.LIGHTS to R.string.booth_lights, Booth.Tab.SOUND to R.string.booth_sound, Booth.Tab.WAY to R.string.cinema_out, Booth.Tab.HALLS to R.string.booth_halls, Booth.Tab.FILM to R.string.booth_film, Booth.Tab.OPENING to R.string.booth_opening)
    }
}
