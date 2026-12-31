package io.github.kashyapdevansh.swapnaut.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateUtils
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.Call
import io.github.kashyapdevansh.swapnaut.core.Settings

/** Who calls, and what to do about it: plain colours, a large name, the caller's own picture. No glow and no glass (the user's wish). */
class CallDrawing(private val context: Context) {
    private var bitmap: Bitmap? = null
    private val full = Paint(Paint.ANTI_ALIAS_FLAG); private val photo = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); val plain: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    /** The thin style: all stands on glass (drawn by the renderer, see plate), and is see-through where it isn't green or red. */
    var thin = false
    val soft get() = if (thin) Color.rgb(226, 225, 224) else SOFT

    /** face: the picture from the contacts, if there is one. down: the button pointed at is being pinched. */
    fun draw(m: Call, face: Bitmap?, down: Boolean, boards: Boolean = !thin): Bitmap {
        val w = (2 * m.inkW).toInt(); val h = (2 * m.inkH).toInt()
        val b = bitmap?.takeIf { it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap = it }
        b.eraseColor(Color.TRANSPARENT); val c = Canvas(b); c.translate(m.inkW.toFloat(), m.inkH.toFloat())
        val name = m.name ?: m.number ?: context.getString(R.string.call_unknown); val more = if (m.name != null && m.number != null) m.number!! else context.getString(R.string.call_comes)
        val time = if (m.made) context.getString(R.string.call_made) else DateUtils.formatElapsedTime(m.seconds.toLong())
        fun face(l: Float, t: Float, r: Float, bottom: Float, corner: Float) = picture(c, RectF(l, t, r, bottom), corner, face, m.name)
        if (m.shape == Call.State.RINGING) when (m.look) {
            0 -> { face(-172f, -500f, 172f, -156f, 172f); write(c, name, 0f, 12f, 132f, 1380f, plain, Paint.Align.CENTER); write(c, more, 0f, 108f, 45f, 1300f, plain, Paint.Align.CENTER, soft) }
            1 -> { face(-300f, -560f, 300f, 280f, 66f); write(c, name, 0f, 408f, 96f, 1380f, medium, Paint.Align.CENTER); write(c, more, 0f, 484f, 42f, 1300f, plain, Paint.Align.CENTER, soft) }
            else -> {
                full.color = if (boards) DARK else Color.TRANSPARENT; c.drawRoundRect(RectF(-660f, -315f, 660f, 315f), 66f, 66f, full)
                c.save(); c.clipRect(-660f, -315f, -135f, 315f); face(-660f, -315f, 0f, 315f, 66f, m, face, c); c.restore()
                write(c, more, -66f, -205f, 38f, 660f, plain, Paint.Align.LEFT, soft)
                // Over two lines if it has two words: larger that way
                val cut = if (m.name == null) -1 else name.indexOf(' ', maxOf(0, name.length / 2 - 4)).let { if (it < 0) name.lastIndexOf(' ') else it }
                if (cut > 0) { write(c, name.take(cut), -66f, -92f, 92f, 660f, medium); write(c, name.drop(cut + 1), -66f, 12f, 92f, 660f, medium) } else write(c, name, -66f, -60f, 92f, 660f, medium)
            }
        } else when (m.look) {
            0 -> { text.setShadowLayer(12f, 0f, 2f, SHADE); write(c, name, -900f, -18f, 64f, 1120f, medium); write(c, time, -900f, 36f, 44f, 600f, plain); text.clearShadowLayer() }
            1 -> { face(-157f, -375f, 157f, 25f, 42f); text.setShadowLayer(12f, 0f, 2f, SHADE); write(c, time, 157f, 84f, 42f, 150f, plain, Paint.Align.RIGHT); val room = 314f - text.measureText(time) - 20; write(c, name.substringBefore(' '), -157f, 84f, 44f, room, medium); text.clearShadowLayer() }
            else -> {
                full.color = if (boards) DARK else Color.TRANSPARENT; c.drawRoundRect(RectF(-528f, -67f, 528f, 67f), 67f, 67f, full); face(-512f, -51f, -410f, 51f, 51f)
                text.typeface = plain; text.textSize = 42f; val wide = text.measureText(time)
                val end = write(c, name, -386f, 16f, 46f, 540f - wide, medium); write(c, time, end + 26, 16f, 42f, 200f, plain, color = soft)
            }
        }
        for (k in m.cards) button(c, m, k, k === m.hot, k === m.hot && down)
        return b
    }
    /** For the settings: how the chosen look will be, small, with a made-up caller; while you talk with the window it stands at. */
    fun sample(c: Canvas, at: RectF, chosen: Settings, rings: Boolean) {
        val m = Call(1.0) { chosen }; m.frame(1, 0, 0.0, 0.0, null); m.set(if (rings) Call.State.RINGING else Call.State.TALKING, context.getString(R.string.call_sample), "+91 98765 43210"); m.frame(134_001, 0, 0.0, 0.0, null)
        val b = draw(m, null, false, true); photo.shader = null; full.color = GROUND
        c.save(); round.reset(); round.addRoundRect(at, 26f, 26f, Path.Direction.CW); c.clipPath(round); c.drawRect(at, full)
        val k: Float; val x: Float; val y: Float
        if (rings) { k = (at.height() - 20) / (2 * m.inkH.toFloat()).coerceAtLeast(900f); x = at.centerX(); y = at.centerY() }
        else {
            // The window it stands at, as much of it as fits
            val side = m.look == 1; k = if (side) (at.height() - 16) / (2 * m.inkH.toFloat()) else at.width() * 0.94f / 1940; val half = 960 * k
            x = if (side) at.left + 24 + m.inkW.toFloat() * k else at.centerX(); y = if (side) at.centerY() else at.top + 16 + m.inkH.toFloat() * k
            val left = if (side) x + (m.inkW.toFloat() + 40) * k else x - half; val top = if (side) at.centerY() - 540 * k else y + (m.inkH.toFloat() + 14) * k
            val w = RectF(left, maxOf(top, at.top + 14), left + 2 * half, top + 1080 * k); full.color = PAPER; c.drawRoundRect(w, 14f, 14f, full)
            full.color = LINE; for (i in 0..5) c.drawRoundRect(RectF(w.left + 26, w.top + 24 + i * 27, w.left + 26 + (w.width() - 52) * LONG[i], w.top + 35 + i * 27), 5f, 5f, full)
        }
        c.drawBitmap(b, null, RectF(x - m.inkW.toFloat() * k, y - m.inkH.toFloat() * k, x + m.inkW.toFloat() * k, y + m.inkH.toFloat() * k), photo); c.restore()
    }
    private val round = Path()

    // (the card's picture is as high as the card, and only its left corners are round)
    private fun face(l: Float, t: Float, r: Float, b: Float, corner: Float, m: Call, face: Bitmap?, c: Canvas) = picture(c, RectF(l, t, r, b), corner, face, m.name, RectF(-660f, t, -135f, b))

    fun picture(c: Canvas, at: RectF, corner: Float, face: Bitmap?, name: String?, middle: RectF = at) {
        if (face != null) {
            val k = maxOf(middle.width() / face.width, middle.height() / face.height); val move = Matrix().apply { setScale(k, k); postTranslate(middle.centerX() - face.width * k / 2, middle.centerY() - face.height * k / 2) }
            photo.shader = BitmapShader(face, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(move) }; c.drawRoundRect(at, corner, corner, photo); photo.shader = null; return
        }
        // Nobody's picture: a letter on a colour that's always the same for that name
        full.color = GROUNDS[Math.floorMod(name?.hashCode() ?: 0, GROUNDS.size)]; c.drawRoundRect(at, corner, corner, full); val size = minOf(middle.width(), middle.height()) * 0.56f
        val letter = name?.trim()?.takeIf { it.isNotEmpty() && Character.isLetter(it.codePointAt(0)) }?.let { String(Character.toChars(it.codePointAt(0))).uppercase() }
        if (letter == null) return sign(c, R.drawable.call_who, middle.centerX(), middle.centerY(), size * 0.62f, INK)
        text.typeface = plain; text.textSize = size; text.textAlign = Paint.Align.CENTER; text.color = INK; c.drawText(letter, middle.centerX(), middle.centerY() - (text.ascent() + text.descent()) / 2, text)
    }

    private fun button(c: Canvas, m: Call, k: Call.Card, hot: Boolean, down: Boolean) {
        val x = k.x.toFloat(); val y = k.y.toFloat(); val on = k.button == Call.Button.MUTE && m.muted
        val color = when (k.button) { Call.Button.ANSWER -> GREEN; Call.Button.DECLINE, Call.Button.END -> RED; else -> if (on) Color.WHITE else if (thin) Color.argb(if (hot) 92 else 48, 255, 255, 255) else GREY }
        c.save(); if (down) c.scale(0.95f, 0.95f, x, y)
        full.color = if (hot && Color.alpha(color) == 255) lighter(color, on) else color; c.drawRoundRect(RectF(x - k.halfW.toFloat(), y - k.halfH.toFloat(), x + k.halfW.toFloat(), y + k.halfH.toFloat()), k.halfH.toFloat(), k.halfH.toFloat(), full)
        val said = when (k.button) { Call.Button.ANSWER -> R.string.call_answer; Call.Button.DECLINE -> R.string.call_decline; else -> 0 }
        if (said != 0 && m.look == 2) write(c, context.getString(said), x, y + 15, 42f, 2 * k.halfW.toFloat() - 40, medium, Paint.Align.CENTER)
        else {
            val id = when (k.button) { Call.Button.ANSWER -> R.drawable.call_full; Call.Button.DECLINE, Call.Button.END -> R.drawable.call_down; Call.Button.MUTE -> if (m.muted) R.drawable.call_mute else R.drawable.call_mic }
            sign(c, id, x, y, k.halfH.toFloat() * (if (said != 0) 0.46f else 0.52f), if (on) DARK else Color.WHITE)
        }
        c.restore()
        if (said != 0 && m.look != 2) write(c, context.getString(said), x, y + k.halfH.toFloat() + 48, 36f, 300f, plain, Paint.Align.CENTER)
    }
    fun lighter(c: Int, on: Boolean): Int { val k = if (on) 0.86f else 1f; val up = if (on) 0f else 34f; return Color.rgb((Color.red(c) * k + up).toInt().coerceAtMost(255), (Color.green(c) * k + up).toInt().coerceAtMost(255), (Color.blue(c) * k + up).toInt().coerceAtMost(255)) }
    fun sign(c: Canvas, id: Int, x: Float, y: Float, half: Float, color: Int) { val d = context.getDrawable(id)?.mutate() ?: return; d.setTint(color); d.setBounds((x - half).toInt(), (y - half).toInt(), (x + half).toInt(), (y + half).toInt()); d.draw(c) }

    /** Smaller if it's too long, down to 60 %; then it's cut. Says where it ends. */
    fun write(c: Canvas, s: String, x: Float, y: Float, size: Float, room: Float, face: Typeface, align: Paint.Align = Paint.Align.LEFT, color: Int = Color.WHITE): Float {
        text.typeface = face; text.textAlign = align; text.textSize = size; text.color = color; text.letterSpacing = if (size > 60) -0.02f else 0f
        val w = text.measureText(s); if (w > room) text.textSize = size * maxOf(0.6f, room / w)
        val t = TextUtils.ellipsize(s, text, room, TextUtils.TruncateAt.END).toString(); c.drawText(t, x, y, text); return (x + text.measureText(t)).also { text.letterSpacing = 0f }
    }

    /** The glass a call stands on: its middle, half its size, its corners. */
    class Plate(private val y: Double, private val w: Double, private val h: Double, private val round: Double) { operator fun component1() = y; operator fun component2() = w; operator fun component3() = h; operator fun component4() = round }

    companion object {
        fun plate(m: Call) = if (m.shape == Call.State.RINGING) when (m.look) { 0 -> Plate(2.0, 770.0, 570.0, 100.0); 1 -> Plate(-25.0, 770.0, 590.0, 100.0); else -> Plate(0.0, 660.0, 315.0, 66.0) }
            else when (m.look) { 0 -> Plate(0.0, 950.0, 86.0, 86.0); 1 -> Plate(-5.0, 192.0, 408.0, 72.0); else -> Plate(0.0, 528.0, 67.0, 67.0) }
        val GROUND = Color.rgb(44, 41, 38); val PAPER = Color.rgb(240, 240, 237); val LINE = Color.rgb(196, 197, 196); val LONG = floatArrayOf(0.3f, 0.92f, 0.96f, 0.88f, 0.94f, 0.6f)
        val DARK = Color.rgb(29, 31, 37); val GREY = Color.rgb(58, 61, 70); val GREEN = Color.rgb(47, 158, 91); val RED = Color.rgb(229, 72, 77)
        val SOFT = Color.rgb(195, 198, 206); val INK = Color.rgb(255, 236, 220); val SHADE = Color.argb(190, 0, 0, 0)
        /** Earth, moss, slate, plum, ochre, brick. */
        val GROUNDS = intArrayOf(0xff7d4a2d.toInt(), 0xff4c5f3a.toInt(), 0xff3b5568.toInt(), 0xff6a4058.toInt(), 0xff84652a.toInt(), 0xff8a3f35.toInt())
    }
}
