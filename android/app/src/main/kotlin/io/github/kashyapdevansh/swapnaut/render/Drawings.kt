package io.github.kashyapdevansh.swapnaut.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.Menu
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
        val y = WebWindow.BAR_H / 2f; val mid = WebWindow.BAR_W / 2f + 48; val room = 460f
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        var x = WebWindow.BAR_W / 2f + WebWindow.BACK_X
        path.rewind(); path.moveTo(x + 7, y - 15); path.lineTo(x - 8, y); path.lineTo(x + 7, y + 15); canvas.drawPath(path, line)
        x += WebWindow.BUTTON
        canvas.drawArc(x - 15, y - 15, x + 15, y + 15, 0f, 336f, false, line)
        path.rewind(); path.moveTo(x + 15, y - 19); path.lineTo(x + 15, y - 6); path.lineTo(x + 2, y - 6); canvas.drawPath(path, line)
        x = WebWindow.BAR_W / 2f + 366; canvas.drawLine(x - 12, y - 12, x + 12, y + 12, line); canvas.drawLine(x + 12, y - 12, x - 12, y + 12, line)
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

/** What's written on the menu's cards and on the small bar below you. */
class MenuDrawing(private val context: Context) {
    private val menu = Bitmap.createBitmap((2 * (Menu.LEFT + 20)).toInt(), (Menu.LOW - Menu.HIGH).toInt(), Bitmap.Config.ARGB_8888)
    private val dock = Bitmap.createBitmap((2 * Menu.DOCK_W).toInt(), (2 * Menu.DOCK_H).toInt(), Bitmap.Config.ARGB_8888)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; color = Color.WHITE; setShadowLayer(6f, 0f, 2f, Color.argb(150, 0, 0, 0)) }
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val icons = HashMap<Int, Bitmap>(); private val round = Path()
    private fun icon(c: Canvas, id: Int, x: Float, y: Float, half: Float) {
        val b = icons.getOrPut(id) { BitmapFactory.decodeResource(context.resources, id) }
        // (some websites' signs are squares: with round corners they fit the rest)
        val r = RectF(x - half, y - half, x + half, y + half); val square = id in SQUARE
        if (square) { c.save(); round.rewind(); round.addRoundRect(r, half * .48f, half * .48f, Path.Direction.CW); c.clipPath(round) }
        c.drawBitmap(b, Rect(0, 0, b.width, b.height), r, smooth)
        if (square) c.restore()
    }
    private fun write(c: Canvas, s: String, x: Float, y: Float, size: Float, room: Float, align: Paint.Align = Paint.Align.LEFT, alpha: Int = 255) {
        text.textSize = size; text.textAlign = align; text.alpha = alpha
        c.drawText(TextUtils.ellipsize(s, text, room, TextUtils.TruncateAt.END).toString(), x, y, text)
    }

    /** titles: of the open windows, by number; last: the video you saw last, if there is one. */
    fun menu(m: Menu, titles: (Int) -> String, last: String?, time: String, battery: String): Bitmap {
        menu.eraseColor(Color.TRANSPARENT)
        val c = Canvas(menu); c.translate((Menu.LEFT + 20).toFloat(), -Menu.HIGH.toFloat())
        m.apps.forEachIndexed { i, a ->
            val app = a.app ?: return@forEachIndexed; val x = (a.x - a.halfW).toFloat(); val y = a.y.toFloat(); val id = ICONS[app.id] ?: return@forEachIndexed
            if (i == 0) {
                val low = (a.y + a.halfH).toFloat(); icon(c, id, x + 90, low - 78, 48f)
                write(c, app.name, x + 164, low - (if (last != null) 88 else 62), 48f, 540f)
                if (last != null) write(c, context.getString(R.string.go_on, last), x + 164, low - 44, 29f, 570f, alpha = 205)
            } else { icon(c, id, x + 78, y, 40f); write(c, app.name, x + 142, y + 14, 38f, 222f) }
        }
        for (w in m.windows) w.window?.let { write(c, titles(it.id), w.x.toFloat(), (w.y + w.halfH).toFloat() + 42, 29f, (2 * w.halfW).toFloat(), Paint.Align.CENTER) }
        status(c, 0f, Menu.PILL_Y.toFloat(), time, battery)
        return menu
    }
    private fun status(c: Canvas, x: Float, y: Float, time: String, battery: String) {
        icon(c, R.drawable.icon_clock, x - 172, y, 17f); write(c, time, x - 144, y + 11, 31f, 150f)
        icon(c, R.drawable.icon_battery, x + 52, y, 20f); write(c, battery, x + 84, y + 11, 31f, 120f)
    }
    fun dock(time: String, battery: String): Bitmap {
        dock.eraseColor(Color.TRANSPARENT)
        val c = Canvas(dock); c.translate(Menu.DOCK_W.toFloat(), Menu.DOCK_H.toFloat())
        icon(c, R.drawable.icon_layout_grid, -270f, 0f, 24f); write(c, context.getString(R.string.apps), -232f, 13f, 37f, 140f)
        status(c, 126f, 0f, time, battery)
        return dock
    }

    private companion object {
        val SQUARE = setOf(R.drawable.icon_cricinfo, R.drawable.icon_amazon, R.drawable.icon_flipkart, R.drawable.icon_ndtv, R.drawable.icon_desmos)
        val ICONS = mapOf("youtube" to R.drawable.icon_youtube, "browser" to R.drawable.icon_globe, "spotify" to R.drawable.icon_spotify, "cricinfo" to R.drawable.icon_cricinfo, "wikipedia" to R.drawable.icon_wikipedia,
            "maps" to R.drawable.icon_openstreetmap, "imdb" to R.drawable.icon_imdb, "amazon" to R.drawable.icon_amazon, "flipkart" to R.drawable.icon_flipkart, "ndtv" to R.drawable.icon_ndtv, "desmos" to R.drawable.icon_desmos,
            "excalidraw" to R.drawable.icon_excalidraw, "movies" to R.drawable.icon_internetarchive)
    }
}
