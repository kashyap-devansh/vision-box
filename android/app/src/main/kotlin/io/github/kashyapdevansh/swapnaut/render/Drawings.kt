package io.github.kashyapdevansh.swapnaut.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.WebWindow

/** What's written on the glass under a window: back, reload, the page's name and its real address. The glass is WindowLook's. */
class BarDrawing(private val context: Context) {
    private val bitmap = Bitmap.createBitmap((WebWindow.BAR_W * SHARP).toInt(), (WebWindow.BAR_H * SHARP).toInt(), Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap).apply { scale(SHARP, SHARP) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Color.WHITE }
    private val name = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 29f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER }
    private val address = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); letterSpacing = 0.02f; textAlign = Paint.Align.CENTER; color = Color.argb(180, 255, 255, 255) }
    private val path = Path()

    fun draw(title: String, site: String, note: String?): Bitmap {
        val y = WebWindow.BAR_H / 2f; val mid = WebWindow.BAR_W / 2f + 96; val room = 460f
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        var x = WebWindow.BAR_W / 2f + WebWindow.BACK_X
        path.rewind(); path.moveTo(x + 7, y - 15); path.lineTo(x - 8, y); path.lineTo(x + 7, y + 15); canvas.drawPath(path, line)
        x += WebWindow.BUTTON
        canvas.drawArc(x - 15, y - 15, x + 15, y + 15, 0f, 336f, false, line)
        path.rewind(); path.moveTo(x + 15, y - 19); path.lineTo(x + 15, y - 6); path.lineTo(x + 2, y - 6); canvas.drawPath(path, line)
        name.color = if (note != null) context.getColor(R.color.warning) else Color.WHITE
        fun short(s: String, p: TextPaint) = TextUtils.ellipsize(s, p, room, TextUtils.TruncateAt.END).toString()
        if (note != null) {
            // Never cut: that's what has to be read
            val wide = name.measureText(note); if (wide > room) name.textSize = 29f * room / wide
            canvas.drawText(note, mid, y + name.textSize / 3, name); name.textSize = 29f
        } else if (title.isEmpty() || title == site) canvas.drawText(short(site, name), mid, y + 10, name)
        else { canvas.drawText(short(title, name), mid, y - 1, name); canvas.drawText(short(site, address), mid, y + 25, address) }
        return bitmap
    }

    private companion object { const val SHARP = 1.5f }
}
