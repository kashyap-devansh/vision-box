package io.github.kashyapdevansh.swapnaut.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Typeface
import io.github.kashyapdevansh.swapnaut.R

/** The first window: only text, to see that things stay in their place. Real windows come in step 3. */
class Panel(private val context: Context) {
    private val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.argb(150, 255, 255, 255) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    fun draw(vr: Boolean, note: String?, numbers: String): Bitmap {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        fill.color = Color.argb(215, 14, 17, 26)
        canvas.drawRoundRect(8f, 8f, W - 8f, H - 8f, 48f, 48f, fill); canvas.drawRoundRect(8f, 8f, W - 8f, H - 8f, 48f, 48f, line)
        write(context.getString(R.string.app_name), 130f, 84f, context.getColor(R.color.text), true)
        write(context.getString(R.string.stays), 220f, 44f, context.getColor(R.color.text), false)
        write(context.getString(if (vr) R.string.front_vr else R.string.front_hand), 290f, 36f, context.getColor(R.color.text_soft), false)
        write(note ?: numbers, 400f, 34f, context.getColor(if (note != null) R.color.warning else R.color.accent), false)
        return bitmap
    }

    private fun write(s: String, y: Float, size: Float, color: Int, bold: Boolean) {
        text.textSize = size; text.color = color; text.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val w = text.measureText(s); if (w > W - 80) text.textSize = size * (W - 80) / w
        canvas.drawText(s, W / 2f, y, text)
    }

    companion object { const val W = 1024; const val H = 480 }
}

/** A soft ring, for the marks all around. */
fun ring(): Bitmap {
    val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    Canvas(b).drawCircle(32f, 32f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 7f; color = Color.argb(230, 95, 168, 255) })
    return b
}
