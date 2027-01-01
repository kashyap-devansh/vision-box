package io.github.kashyapdevansh.swapnaut.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.App
import io.github.kashyapdevansh.swapnaut.core.Choice
import io.github.kashyapdevansh.swapnaut.core.Field
import io.github.kashyapdevansh.swapnaut.core.Fit
import io.github.kashyapdevansh.swapnaut.core.Keyboard
import io.github.kashyapdevansh.swapnaut.core.Menu
import io.github.kashyapdevansh.swapnaut.core.Panel
import io.github.kashyapdevansh.swapnaut.core.Rest
import io.github.kashyapdevansh.swapnaut.core.WebWindow
import io.github.kashyapdevansh.swapnaut.core.Welcome

/** What's written on the glass under a window: back, reload, the page's name and its real address. The glass is WindowLook's. */
class BarDrawing(private val context: Context) {
    private val bitmap = Bitmap.createBitmap((WebWindow.BAR_W * SHARP).toInt(), (WebWindow.BAR_H * SHARP).toInt(), Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap).apply { scale(SHARP, SHARP) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Color.WHITE }
    private val full = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }; private val dark = Paint(line).apply { color = Color.rgb(20, 22, 30) }
    private val name = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 29f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER }
    private val address = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); letterSpacing = 0.02f; textAlign = Paint.Align.CENTER; color = Color.argb(180, 255, 255, 255) }
    private val path = Path()

    // The thin style: finer lines, each on a round button of its own, minus and plus among them
    private val strip by lazy { Bitmap.createBitmap((INK_W * SHARP).toInt(), ((2 * WebWindow.THIN_R + 4 + WebWindow.NOTE_H) * SHARP).toInt(), Bitmap.Config.ARGB_8888) }; private val on by lazy { Canvas(strip).apply { scale(SHARP, SHARP) } }

    /** Half as wide as the glass under a warning has to be, 0: none. */
    var half = 0f; private set
    fun draw(title: String, site: String, note: String?, follows: Boolean, thin: Boolean): Bitmap {
        line.strokeWidth = if (thin) 3f else 5f; dark.strokeWidth = line.strokeWidth
        val canvas = if (thin) on else canvas; val y = (if (thin) 2 * WebWindow.THIN_R + 4 else WebWindow.BAR_H) / 2f; val half = (if (thin) INK_W else WebWindow.BAR_W) / 2f; canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        fun at(p: WebWindow.Part, usual: Int) = half + if (thin) WebWindow.stripX(p) / SIGN else usual.toFloat()
        val z = if (thin) SIGN else 1f; canvas.save(); canvas.scale(z, z, half, y)
        var x = at(WebWindow.Part.BACK, WebWindow.BACK_X)
        path.rewind(); path.moveTo(x + 7, y - 15); path.lineTo(x - 8, y); path.lineTo(x + 7, y + 15); canvas.drawPath(path, line)
        x = at(WebWindow.Part.RELOAD, WebWindow.BACK_X + WebWindow.BUTTON)
        canvas.drawArc(x - 15, y - 15, x + 15, y + 15, 0f, 336f, false, line)
        path.rewind(); path.moveTo(x + 15, y - 19); path.lineTo(x + 15, y - 6); path.lineTo(x + 2, y - 6); canvas.drawPath(path, line)
        x = at(WebWindow.Part.CLOSE, 366); canvas.drawLine(x - 12, y - 12, x + 12, y + 12, line); canvas.drawLine(x + 12, y - 12, x - 12, y + 12, line)
        // The pin: filled while the window follows you. And what else there is to do
        x = at(WebWindow.Part.FOLLOW, -WebWindow.END_X); if (follows) canvas.drawCircle(x, y, if (thin) 50f / SIGN + 1 else 34f, full); val pin = if (follows) dark else line
        path.rewind(); path.moveTo(x - 9, y - 15); path.lineTo(x + 9, y - 15); path.moveTo(x - 6, y - 15); path.lineTo(x - 6, y - 4); path.lineTo(x - 12, y + 4); path.lineTo(x + 12, y + 4); path.lineTo(x + 6, y - 4); path.lineTo(x + 6, y - 15); path.moveTo(x, y + 4); path.lineTo(x, y + 16)
        canvas.drawPath(path, pin)
        x = at(WebWindow.Part.MORE, WebWindow.END_X); for (i in -1..1) canvas.drawCircle(x + i * 13, y, 3.6f, full)
        if (thin) { x = at(WebWindow.Part.SMALLER, 0); canvas.drawLine(x - 12, y, x + 12, y, line); x = at(WebWindow.Part.BIGGER, 0); canvas.drawLine(x - 12, y, x + 12, y, line); canvas.drawLine(x, y - 12, x, y + 12, line) }
        canvas.restore(); name.textSize = if (thin) 32f else 29f; val large = name.textSize
        val mid = half + if (thin) 0 else 48; val room = if (thin) 720f else 460f
        name.color = if (note != null) context.getColor(R.color.warning) else Color.WHITE
        if (thin) {
            // A warning, on its own glass above the window
            this.half = 0f; if (note != null) { name.color = context.getColor(R.color.warning); val t = short(note, name, room); this.half = name.measureText(t) / 2 + 42; canvas.drawText(t, mid, 2 * WebWindow.THIN_R + 4 + WebWindow.NOTE_H / 2f + 11, name) }
            return strip
        }
        fun short(s: String, p: TextPaint) = TextUtils.ellipsize(s, p, room, TextUtils.TruncateAt.END).toString()
        if (note != null) {
            // Never cut: that's what has to be read
            val wide = name.measureText(note); if (wide > room) name.textSize = large * room / wide
            canvas.drawText(note, mid, y + name.textSize / 3, name); name.textSize = large
        } else if (title.isEmpty() || title == site) canvas.drawText(short(site, name), mid, y + 10, name)
        else { canvas.drawText(short(title, name), mid, y - 1, name); canvas.drawText(short(site, address), mid, y + 25, address) }
        return bitmap
    }

    private fun short(s: String, p: TextPaint, room: Float) = TextUtils.ellipsize(s, p, room, TextUtils.TruncateAt.END).toString()
    private companion object { const val SHARP = 1.5f; const val INK_W = 900; const val SIGN = 1.4f }
}

/** What's written on the menu's cards and on the small bar below you. */
class MenuDrawing(private val context: Context) {
    private val menu = Bitmap.createBitmap((2 * (Menu.LEFT + 20)).toInt(), (Menu.LOW - Menu.HIGH).toInt(), Bitmap.Config.ARGB_8888)

    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; color = Color.WHITE; setShadowLayer(6f, 0f, 2f, Color.argb(150, 0, 0, 0)) }
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val icons = HashMap<Int, Bitmap>()
    private fun icon(c: Canvas, id: Int, x: Float, y: Float, half: Float) = c.drawBitmap(icons.getOrPut(id) { BitmapFactory.decodeResource(context.resources, id) }, null, RectF(x - half, y - half, x + half, y + half), smooth)
    private fun write(c: Canvas, s: String, x: Float, y: Float, size: Float, room: Float, align: Paint.Align = Paint.Align.LEFT, alpha: Int = 255) {
        text.textSize = size; text.textAlign = align; text.alpha = alpha
        // A little smaller before it's cut
        val w = text.measureText(s); if (w > room) text.textSize = size * maxOf(room / w, 0.78f)
        c.drawText(TextUtils.ellipsize(s, text, room, TextUtils.TruncateAt.END).toString(), x, y, text)
    }

    /** What stands still in the menu. titles: of the open windows, by number. */
    fun menu(m: Menu, cinema: Boolean, titles: (Int) -> String, time: String, battery: String): Bitmap {
        menu.eraseColor(Color.TRANSPARENT)
        val c = Canvas(menu); c.translate((Menu.LEFT + 20).toFloat(), -Menu.HIGH.toFloat())
        for (w in m.windows) w.window?.let { write(c, titles(it.id), w.x.toFloat(), (w.y + w.halfH).toFloat() + 42, 29f, (2 * w.halfW).toFloat(), Paint.Align.CENTER) }
        if (m.own && m.cards.isEmpty()) { write(c, context.getString(R.string.own_none), 0f, -20f, 48f, 1500f, Paint.Align.CENTER); write(c, context.getString(R.string.own_none_do), 0f, 48f, 34f, 1500f, Paint.Align.CENTER, 205) }
        context.sign(c, if (m.own) R.drawable.set_back else R.drawable.set_star, m.star.x.toFloat(), m.star.y.toFloat(), 25f)
        status(c, 0f, Menu.PILL_Y.toFloat(), time, battery); context.sign(c, R.drawable.set_gear, m.gear.x.toFloat(), m.gear.y.toFloat(), 25f)
        context.sign(c, R.drawable.call_full, m.phone.x.toFloat() - 82, m.phone.y.toFloat(), 22f); write(c, context.getString(R.string.dial), m.phone.x.toFloat() - 44, m.phone.y.toFloat() + 11, 31f, 150f)
        context.sign(c, R.drawable.set_cinema, m.film.x.toFloat() - 88, m.film.y.toFloat(), 23f); write(c, context.getString(if (cinema) R.string.cinema_out else R.string.cinema), m.film.x.toFloat() - 52, m.film.y.toFloat() + 11, 31f, 164f)
        return menu
    }
    /** What's written on an app's card: its sign, its name beside it. last: on the big one, the video you saw last, if there is one. */
    fun tile(k: Menu.Card, sign: Bitmap?, last: String?): Bitmap = Bitmap.createBitmap((2 * k.halfW).toInt(), (2 * k.halfH).toInt(), Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); val app = k.app!!; val low = b.height.toFloat(); val id = SIGNS[app.id]
        if (app.id == App.YOUTUBE) {
            icon(c, R.drawable.icon_youtube, 90f, low - 78, 48f); write(c, app.name, 164f, low - (if (last != null) 88 else 62), 48f, 540f)
            if (last != null) write(c, context.getString(R.string.go_on, last), 164f, low - 44, 29f, 570f, alpha = 205)
        } else {
            if (id != null) flat(c, id, 78f, low / 2, 40f) else icon(c, app, sign, 78f, low / 2, 38f)
            write(c, if (app.id == App.GALLERY) context.getString(R.string.gallery) else if (app.id == App.DINOSAURS) context.getString(R.string.dinosaurs) else app.name, 142f, low / 2 + 14, 38f, 222f)
        }
    }
    /** (Some websites' signs are squares: with round corners they fit the rest) */
    private fun flat(c: Canvas, id: Int, x: Float, y: Float, half: Float) {
        val square = id in SQUARE; if (square) { c.save(); c.clipPath(Path().apply { addRoundRect(RectF(x - half, y - half, x + half, y + half), half * .48f, half * .48f, Path.Direction.CW) }) }
        icon(c, id, x, y, half); if (square) c.restore()
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    /** In colour, with round corners, a soft shadow and a little light from above. */
    private fun icon(c: Canvas, app: App, sign: Bitmap?, x: Float, y: Float, half: Float) {
        val r = RectF(x - half, y - half, x + half, y + half); val round = half * .56f; val wild = app.id == App.DINOSAURS
        fun plate(p: Paint) = c.drawRoundRect(r, round, round, p)
        val from = if (wild) 0xff41573f.toInt() else if (app.id == App.GALLERY) 0xfffdfcf8.toInt() else if (sign != null) 0xffffffff.toInt() else DISCS[Math.floorMod(app.url.hashCode(), DISCS.size)]; val to = if (wild) 0xff10180f.toInt() else from
        paint.reset(); paint.isAntiAlias = true; paint.isFilterBitmap = true; paint.color = from; paint.setShadowLayer(half * .22f, 0f, half * .12f, 0x59000000); plate(paint); paint.clearShadowLayer()
        paint.shader = LinearGradient(x, r.top, x, r.bottom, from, to, Shader.TileMode.CLAMP)
        plate(paint); paint.shader = null; c.save(); val path = Path().apply { addRoundRect(r, round, round, Path.Direction.CW) }; c.clipPath(path)
        when {
            app.id == App.GALLERY -> { fun at(px: Float, py: Float) = Pair(x + (px - 50) / 50 * half * .82f, y + (py - 52) / 50 * half * .82f)
                fun hill(color: Int, vararg p: Float) { paint.color = color; c.drawPath(Path().apply { for (i in p.indices step 2) { val (a, b) = at(p[i], p[i + 1]); if (i == 0) moveTo(a, b) else lineTo(a, b) }; close() }, paint) }
                val (sx, sy) = at(70f, 28f); paint.color = 0xffffb52e.toInt(); c.drawCircle(sx, sy, half * .19f, paint); hill(0xff2f9e74.toInt(), 5f, 86f, 37f, 40f, 59f, 70f, 71f, 55f, 95f, 86f); hill(0xff46bd8c.toInt(), 5f, 86f, 37f, 40f, 69f, 86f) }
            sign != null -> { val g = half * .72f; c.drawBitmap(sign, null, RectF(x - g, y - g, x + g, y + g), paint) }
            wild -> icon(c, R.drawable.icon_dinosaur, x, y, half)
            else -> { text.clearShadowLayer(); write(c, app.name.trim().take(1).uppercase(), x, y + half * .36f, half, 2 * half, Paint.Align.CENTER); text.setShadowLayer(6f, 0f, 2f, Color.argb(150, 0, 0, 0)) }
        }
        paint.shader = LinearGradient(x, r.top, x, y, 0x3dffffff, 0x00ffffff, Shader.TileMode.CLAMP); plate(paint); paint.shader = null; c.restore()
        paint.style = Paint.Style.STROKE; paint.strokeWidth = half * .03f; paint.color = 0x4dffffff; val e = half * .015f; c.drawRoundRect(RectF(r.left + e, r.top + e, r.right - e, r.bottom - e), round, round, paint); paint.style = Paint.Style.FILL
    }
    private fun status(c: Canvas, x: Float, y: Float, time: String, battery: String) {
        icon(c, R.drawable.icon_clock, x - 172, y, 17f); write(c, time, x - 144, y + 11, 31f, 150f)
        icon(c, R.drawable.icon_battery, x + 52, y, 20f); write(c, battery, x + 84, y + 11, 31f, 120f)
    }

    private companion object {
        val DISCS = intArrayOf(0xff3f7ff0.toInt(), 0xff8559e6.toInt(), 0xffd2487f.toInt(), 0xffcf621f.toInt(), 0xff2c9160.toInt())
        val SQUARE = setOf(R.drawable.icon_cricinfo, R.drawable.icon_amazon, R.drawable.icon_flipkart, R.drawable.icon_ndtv, R.drawable.icon_desmos)
        val SIGNS = mapOf("youtube" to R.drawable.icon_youtube, "browser" to R.drawable.icon_globe, "spotify" to R.drawable.icon_spotify, "cricinfo" to R.drawable.icon_cricinfo, "wikipedia" to R.drawable.icon_wikipedia,
            "maps" to R.drawable.icon_googlemaps, "imdb" to R.drawable.icon_imdb, "amazon" to R.drawable.icon_amazon, "flipkart" to R.drawable.icon_flipkart, "ndtv" to R.drawable.icon_ndtv, "desmos" to R.drawable.icon_desmos,
            "excalidraw" to R.drawable.icon_excalidraw, "movies" to R.drawable.icon_internetarchive,
            "music" to R.drawable.icon_music, "whatsapp" to R.drawable.icon_whatsapp, "instagram" to R.drawable.icon_instagram, "photopea" to R.drawable.icon_photopea)
    }
}

/** What the lens setup says: what to look for, and what to do. */
class FitDrawing(private val context: Context) {
    private val bitmap = Bitmap.createBitmap(1240, 310, Bitmap.Config.ARGB_8888); private val c = Canvas(bitmap)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER; color = Color.WHITE }
    private fun line(id: Int, y: Float, size: Float, alpha: Int) {
        val s = context.getString(id); text.textSize = size; text.alpha = alpha
        val wide = text.measureText(s); if (wide > 1200) text.textSize = size * 1200 / wide      // (never cut)
        c.drawText(s, 620f, y, text)
    }
    fun draw(s: Fit.Step): Bitmap {
        bitmap.eraseColor(Color.TRANSPARENT)
        val (title, what) = when (s) {
            Fit.Step.SHARP -> R.string.fit_sharp to R.string.fit_sharp_do
            Fit.Step.SPACING -> R.string.fit_spacing to R.string.fit_spacing_do
            Fit.Step.HEIGHT -> R.string.fit_height to R.string.fit_height_do
            Fit.Step.STRAIGHT -> R.string.fit_straight to R.string.fit_straight_do
            Fit.Step.READY -> R.string.fit_ready to R.string.fit_ready_do
        }
        line(title, 70f, 60f, 255); line(what, 160f, 44f, 235); line(if (s == Fit.Step.READY) R.string.fit_end else R.string.fit_next, 250f, 38f, 180)
        return bitmap
    }
}

/** What must be read at once, whatever else is there: a title, lines below it, and how far something is (0 to 1). */
class NoticeDrawing(context: Context) {
    private val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); private val c = Canvas(bitmap); private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = Color.WHITE }
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL); private val plain = Typeface.create("sans-serif", Typeface.NORMAL); private val bar = context.getColor(R.color.text)
    fun draw(title: String, more: String, far: Float?): Bitmap {
        bitmap.eraseColor(Color.TRANSPARENT); fill.color = Color.argb(235, 18, 18, 22); c.drawRoundRect(0f, 0f, W.toFloat(), H.toFloat(), 64f, 64f, fill)
        fun line(s: String, y: Float, size: Float) { text.textSize = size; val w = text.measureText(s); if (w > W - 120) text.textSize = size * (W - 120) / w; c.drawText(s, W / 2f, y, text) }
        text.typeface = medium; line(title, 150f, 84f); text.typeface = plain; more.split('\n').forEachIndexed { i, s -> line(s, 250f + i * 78, 50f) }
        if (far != null) { fill.color = Color.argb(70, 255, 255, 255); c.drawRoundRect(200f, 320f, W - 200f, 344f, 12f, 12f, fill); fill.color = bar; c.drawRoundRect(200f, 320f, 200f + (W - 400f) * far.coerceAtLeast(.03f), 344f, 12f, 12f, fill) }
        return bitmap
    }
    companion object { const val W = 1200; const val H = 400 }
}

/** The few words of the first minute, large and quiet. */
class SayDrawing(private val context: Context) {
    private val bitmap = Bitmap.createBitmap(1800, 420, Bitmap.Config.ARGB_8888); private val c = Canvas(bitmap)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = Color.WHITE; setShadowLayer(22f, 0f, 3f, Color.argb(190, 0, 0, 0)) }
    private fun line(s: String, y: Float, size: Float, face: String, alpha: Int, wide: Float) {
        text.typeface = Typeface.create(face, Typeface.NORMAL); text.textSize = size; text.alpha = alpha; text.letterSpacing = wide
        val w = text.measureText(s); if (w > 1720) text.textSize = size * 1720 / w
        c.drawText(s, 900f, y, text)
    }
    fun draw(s: Welcome.Say): Bitmap {
        bitmap.eraseColor(Color.TRANSPARENT)
        fun two(title: Int, more: Int) { line(context.getString(title), 190f, 104f, "sans-serif-medium", 255, -0.01f); line(context.getString(more), 285f, 54f, "sans-serif", 215, 0.01f) }
        when (s) {
            Welcome.Say.LOGO -> line(context.getString(R.string.app_name), 270f, 230f, "sans-serif-light", 255, 0.10f)
            Welcome.Say.UP -> two(R.string.say_up, R.string.say_up_help)
            Welcome.Say.HAND -> line(context.getString(R.string.say_hand), 220f, 104f, "sans-serif-medium", 255, -0.01f)
            Welcome.Say.HAND_HELP -> two(R.string.say_hand, R.string.say_hand_help)
            Welcome.Say.GRAB -> two(R.string.say_grab, R.string.say_grab_help)
            Welcome.Say.PALM -> two(R.string.say_palm, R.string.say_palm_help)
            Welcome.Say.FIST -> two(R.string.say_fist, R.string.say_fist_help)
            Welcome.Say.TWO -> two(R.string.say_two, R.string.say_two_help)
            Welcome.Say.TWO_BACK -> two(R.string.say_two_back, R.string.say_two_back_help)
            Welcome.Say.CROSS -> two(R.string.say_cross, R.string.say_cross_help)
            Welcome.Say.NAME -> { line(context.getString(R.string.app_name), 200f, 210f, "sans-serif-medium", 255, 0.02f); line(context.getString(R.string.say_name), 320f, 64f, "sans-serif", 230, 0.03f) }
        }
        return bitmap
    }
}

/** What's written on white, in the thin style. */
private val INK = Color.rgb(36, 33, 30)
/** One of our own signs, drawn as lines. color: instead of white. */
private fun Context.sign(c: Canvas, id: Int, x: Float, y: Float, half: Float, alpha: Int = 255, color: Int = Color.WHITE) {
    var d = getDrawable(id) ?: return; if (color != Color.WHITE) { d = d.mutate(); d.setTint(color) }; d.setBounds((x - half).toInt(), (y - half).toInt(), (x + half).toInt(), (y + half).toInt()); d.alpha = alpha; d.draw(c)
}

/** What's written on the settings, and on the reminder to rest. */
class PanelDrawing(private val context: Context) {
    private val bitmap by lazy { Bitmap.createBitmap((2 * Panel.HALF_W).toInt(), (2 * Panel.HALF_H).toInt(), Bitmap.Config.ARGB_8888) }
    private val note by lazy { Bitmap.createBitmap((2 * Rest.W).toInt(), (2 * Rest.H).toInt(), Bitmap.Config.ARGB_8888) }
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL); private val plain = Typeface.create("sans-serif", Typeface.NORMAL)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; setShadowLayer(5f, 0f, 2f, Color.argb(120, 0, 0, 0)) }
    /** Smaller rather than cut. */
    private fun write(c: Canvas, s: String, x: Double, y: Double, size: Float, room: Double, soft: Boolean = false, align: Paint.Align = Paint.Align.LEFT, alpha: Int = if (soft) 200 else 255) {
        text.typeface = if (soft) plain else medium; text.textAlign = align; text.textSize = size; text.alpha = alpha
        val w = text.measureText(s); if (w > room) text.textSize = size * (room / w).toFloat()
        c.drawText(s, x.toFloat(), y.toFloat(), text)
    }
    private fun word(id: Int) = context.getString(id)

    fun draw(m: Panel): Bitmap {
        bitmap.eraseColor(Color.TRANSPARENT); val c = Canvas(bitmap); c.translate(Panel.HALF_W.toFloat(), Panel.HALF_H.toFloat())
        thin = m.now.thin; caller.thin = thin
        for (k in m.cards) {
            ink = if (thin && m.on(k) && k.choice != Choice.COLOUR && k.choice != Choice.HAND_COLOUR) INK else Color.WHITE; text.color = ink; dot.color = ink
            if (ink == INK) text.clearShadowLayer() else text.setShadowLayer(5f, 0f, 2f, Color.argb(120, 0, 0, 0)); card(c, k, m)
        }
        text.color = Color.WHITE; text.setShadowLayer(5f, 0f, 2f, Color.argb(120, 0, 0, 0))
        return bitmap
    }
    private var thin = false; private var ink = Color.WHITE
    private fun card(c: Canvas, k: Panel.Card, m: Panel) {
        if (k.item == Panel.Item.TEXT && m.page == Panel.Page.ASK) { write(c, m.question.first, 0.0, k.y - 40, 50f, 1400.0, align = Paint.Align.CENTER); return write(c, m.question.second, 0.0, k.y + 40, 36f, 1400.0, soft = true, align = Paint.Align.CENTER) }
        val short = when (k.item) { Panel.Item.YES -> R.string.set_yes; Panel.Item.NO -> R.string.set_no; Panel.Item.CLEAR -> if (m.cleared) R.string.clear_done else if (m.asking > 0) R.string.clear_sure else R.string.clear_all; else -> 0 }
        if (short != 0) return write(c, word(short), k.x, k.y + 13, 38f, 2 * k.halfW - 60, align = Paint.Align.CENTER)
        if (k.item == Panel.Item.TEXT) return lines(c, k, R.string.privacy_camera to word(R.string.privacy_camera_is), R.string.privacy_mic to word(R.string.privacy_mic_is), R.string.privacy_calls to word(R.string.privacy_calls_is), R.string.privacy_net to word(R.string.privacy_net_is), R.string.privacy_kept to word(R.string.privacy_kept_is), R.string.privacy_count to word(R.string.privacy_count_is))
        if (k.item == Panel.Item.BACK) { context.sign(c, R.drawable.set_back, (k.x - k.halfW + 62).toFloat(), k.y.toFloat(), 25f); return write(c, word(R.string.set_back), k.x + 14, k.y + 13, 38f, 230.0, align = Paint.Align.CENTER) }
        val x = k.x - k.halfW + 36; val top = k.y - k.halfH; val room = 2 * k.halfW - 66; val seen = if (m.ready(k)) 255 else 110
        val what: Any = k.choice ?: k.page ?: k.item ?: return; val (sign, name, more) = SAYS[what] ?: return; val h = k.choice
        if (k.item == Panel.Item.UNDO || k.item == Panel.Item.RESET) { context.sign(c, sign, (x + 26).toFloat(), k.y.toFloat(), 25f, seen); return write(c, word(name), k.x + 20, k.y + 13, 36f, room - 110, align = Paint.Align.CENTER, alpha = seen) }
        context.sign(c, sign, (x + 26).toFloat(), (top + 58).toFloat(), 31f, seen, ink)
        if (k.item == Panel.Item.LIGHT || k.item == Panel.Item.VOLUME) return write(c, word(name), x + 74, top + 71, 38f, room - 74)
        // Of a choice: how many there are and which one it is, as dots
        val colours = if (!thin) null else if (h == Choice.COLOUR) intArrayOf(0, 1, 2, 3, 4, 5) else if (h == Choice.HAND_COLOUR) RoomRenderer.HAND_AS else null
        if (h != null && colours != null) for (i in 0 until h.count) {
            val x0 = (k.x + k.halfW - 44 - (h.count - 1 - i) * 36).toFloat(); val on = i == m.now[h]; if (on) { dot.color = Color.WHITE; c.drawCircle(x0, (top + 58).toFloat(), 16f, dot) }
            dot.color = if (h == Choice.HAND_COLOUR && i == 0) Color.rgb(238, 240, 244) else RoomRenderer.FULL[colours[i]] or (255 shl 24); c.drawCircle(x0, (top + 58).toFloat(), if (on) 12f else 10f, dot)
        } else if (h != null) { val n = m.now[h]; for (i in 0 until h.count) { dot.alpha = if (i == n) 255 else 90; c.drawCircle((k.x + k.halfW - 40 - (h.count - 1 - i) * 24).toFloat(), (top + 58).toFloat(), if (i == n) 8f else 6f, dot) } }
        val s = m.site; val site = when (k.item) { Panel.Item.KEEP -> if (s?.kept == true) R.string.site_kept else if (s?.full == true) R.string.site_full else R.string.site_keep_do; Panel.Item.DESKTOP -> if (s?.desktop == true) R.string.site_desktop_on else R.string.site_desktop_do; else -> 0 }
        val state = when (h) { null -> if (k.item == Panel.Item.HOME) s?.name ?: "" else word(if (site != 0) site else more); Choice.REST -> if (m.now.rest == 0) word(R.string.set_off) else context.getString(R.string.set_minutes, m.now.rest)
            else -> word(OPTIONS.getValue(h)[m.now[h]]) + if (more != 0) "  ·  " + word(if (h == Choice.PALM && !m.now.on(h)) R.string.sign_palm_off else more) else "" }
        if (h == Choice.RING || h == Choice.TALK) {
            write(c, word(name), x + 74, top + 52, 38f, room - 190); write(c, word(OPTIONS.getValue(h)[m.now[h]]), x + 74, top + 96, 30f, room - 190, soft = true)
            return caller.sample(c, RectF((k.x - k.halfW + 26).toFloat(), (top + 122).toFloat(), (k.x + k.halfW - 26).toFloat(), (k.y + k.halfH - 26).toFloat()), m.now, h == Choice.RING)
        }
        write(c, word(name), x, top + 136, 38f, room, alpha = seen); write(c, state, x, top + 178, 30f, room, soft = true, alpha = seen * 225 / 255)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val caller by lazy { CallDrawing(context) }
    /** A page to read: a word, and what's to say about it. Smaller letters if it's too much. */
    private fun lines(c: Canvas, k: Panel.Card, vararg all: Pair<Int, String>) {
        var size = 33f; val room = (2 * k.halfW - 96).toInt(); var made: List<StaticLayout>
        while (true) {
            made = all.map { (_, s) -> val p = TextPaint(text).apply { typeface = plain; textSize = size; alpha = 215; textAlign = Paint.Align.LEFT }; StaticLayout.Builder.obtain(s, 0, s.length, p, room).setLineSpacing(0f, 1.08f).setAlignment(Layout.Alignment.ALIGN_NORMAL).build() }
            if (size < 22f || made.sumOf { it.height + (size * 2.2).toInt() } < 2 * k.halfH - 40) break
            size -= 1f
        }
        val x = k.x - k.halfW + 48; var y = k.y - k.halfH + 62
        for ((i, l) in made.withIndex()) {
            write(c, word(all[i].first), x, y, size * 1.12f, room.toDouble()); y += size * 0.45
            c.save(); c.translate(x.toFloat(), y.toFloat()); l.draw(c); c.restore(); y += l.height + size * 1.75
        }
    }
    fun rest(minutes: Int): Bitmap {
        note.eraseColor(Color.TRANSPARENT); val c = Canvas(note); val w = note.width / 2.0
        context.sign(c, R.drawable.set_rest, 92f, note.height / 2f, 36f); write(c, word(R.string.rest_title), w + 40, 84.0, 42f, 880.0, align = Paint.Align.CENTER)
        write(c, context.getString(R.string.rest_do, minutes), w + 40, 134.0, 29f, 880.0, soft = true, align = Paint.Align.CENTER); return note
    }

    private companion object {
        private val SWITCH = listOf(R.string.set_off, R.string.set_on); private val STRENGTH = listOf(R.string.set_off, R.string.opt_soft, R.string.opt_normal, R.string.opt_strong)
        private val COLOURS = listOf(R.string.col_blue, R.string.col_violet, R.string.col_pink, R.string.col_orange, R.string.col_green)
        val OPTIONS: Map<Choice, List<Int>> = mapOf(
            Choice.STYLE to listOf(R.string.app_name, R.string.style_thin), Choice.NIGHT to STRENGTH, Choice.COLOUR to COLOURS + R.string.col_silver, Choice.GLASS to listOf(R.string.glass_frosted, R.string.glass_clear, R.string.glass_dark), Choice.GLOW to listOf(R.string.set_off, R.string.opt_normal, R.string.opt_strong), Choice.DIM to SWITCH, Choice.SHARP to listOf(R.string.opt_normal, R.string.sharp_more, R.string.sharp_most), Choice.ZOOM to listOf(R.string.room_usual, R.string.room_desk, R.string.room_bit, R.string.room_bigger, R.string.room_much, R.string.room_full),
            Choice.STAY to SWITCH, Choice.SIZE to listOf(R.string.opt_small, R.string.opt_normal, R.string.opt_large, R.string.opt_huge), Choice.FAR to listOf(R.string.opt_near, R.string.opt_normal, R.string.opt_far), Choice.SCROLL to listOf(R.string.opt_slow, R.string.opt_normal, R.string.opt_fast), Choice.KEEP to SWITCH, Choice.FOLLOW to SWITCH, Choice.OPENING to SWITCH,
            Choice.HAND to listOf(R.string.set_off, R.string.opt_thin, R.string.opt_bold), Choice.HAND_COLOUR to listOf(R.string.col_white) + COLOURS, Choice.CURSOR to listOf(R.string.opt_small, R.string.opt_normal, R.string.opt_large), Choice.PINCH to listOf(R.string.pinch_easy, R.string.opt_normal, R.string.pinch_firm),
            Choice.PALM to SWITCH, Choice.FIST to SWITCH, Choice.TWO to SWITCH, Choice.CROSS to SWITCH, Choice.WALK to SWITCH, Choice.SOUNDS to SWITCH, Choice.BUZZ to STRENGTH, Choice.CALLS to SWITCH, Choice.HUSH to SWITCH, Choice.RING to listOf(R.string.look_name, R.string.look_portrait, R.string.look_card), Choice.TALK to listOf(R.string.talk_above, R.string.talk_side, R.string.talk_bar))
        /** Of each card: its sign, its name, and a few words more (0: none). */
        val SAYS: Map<Any, Triple<Int, Int, Int>> = mapOf(
            Choice.NIGHT to Triple(R.drawable.set_night, R.string.set_night, 0), Panel.Item.LIGHT to Triple(R.drawable.set_light, R.string.set_light, 0), Panel.Item.VOLUME to Triple(R.drawable.set_sounds, R.string.set_volume, 0), Choice.REST to Triple(R.drawable.set_rest, R.string.set_rest, 0),
            Panel.Page.LOOK to Triple(R.drawable.set_look, R.string.set_look, R.string.set_look_do), Panel.Page.WINDOWS to Triple(R.drawable.set_windows, R.string.set_windows, R.string.set_windows_do), Panel.Page.HANDS to Triple(R.drawable.set_hands, R.string.set_hands, R.string.set_hands_do),
            Panel.Page.SIGNS to Triple(R.drawable.set_signs, R.string.set_signs, R.string.set_signs_do), Panel.Page.FEEL to Triple(R.drawable.set_sounds, R.string.set_feel, R.string.set_feel_do), Panel.Page.CALLS to Triple(R.drawable.call_answer, R.string.set_calls, R.string.set_calls_look), Panel.Page.PRIVACY to Triple(R.drawable.set_lock, R.string.set_privacy, R.string.set_privacy_do),
            Panel.Item.FIT to Triple(R.drawable.set_box, R.string.fit, R.string.set_fit_do), Panel.Item.WELCOME to Triple(R.drawable.set_star, R.string.welcome, R.string.set_welcome_do), Panel.Item.UNDO to Triple(R.drawable.set_undo, R.string.set_undo, 0), Panel.Item.RESET to Triple(R.drawable.set_star, R.string.set_reset, 0),
            Choice.STYLE to Triple(R.drawable.set_star, R.string.set_style, R.string.set_style_do), Choice.COLOUR to Triple(R.drawable.set_look, R.string.set_colour, R.string.set_colour_do), Choice.GLASS to Triple(R.drawable.set_windows, R.string.set_glass, R.string.set_glass_do), Choice.GLOW to Triple(R.drawable.set_light, R.string.set_glow, R.string.set_glow_do), Choice.DIM to Triple(R.drawable.set_night, R.string.set_dim, R.string.set_dim_do), Choice.SHARP to Triple(R.drawable.set_size, R.string.set_sharp, R.string.set_sharp_do), Choice.ZOOM to Triple(R.drawable.set_box, R.string.set_room, R.string.set_room_do),
            Choice.STAY to Triple(R.drawable.set_windows, R.string.set_stay, R.string.set_stay_do), Choice.SIZE to Triple(R.drawable.set_size, R.string.set_size, R.string.set_size_do), Choice.FAR to Triple(R.drawable.set_far, R.string.set_far, R.string.set_far_do), Choice.SCROLL to Triple(R.drawable.set_scroll, R.string.set_scroll, R.string.set_scroll_do), Choice.KEEP to Triple(R.drawable.set_undo, R.string.set_keep, R.string.set_keep_do), Choice.FOLLOW to Triple(R.drawable.set_pin, R.string.set_follow, R.string.set_follow_do), Choice.OPENING to Triple(R.drawable.set_cinema, R.string.set_opening, R.string.set_opening_do),
            Panel.Item.KEEP to Triple(R.drawable.set_star, R.string.site_keep, 0), Panel.Item.DESKTOP to Triple(R.drawable.set_windows, R.string.site_desktop, 0), Panel.Item.HOME to Triple(R.drawable.set_undo, R.string.site_home, 0),
            Choice.HAND to Triple(R.drawable.set_hands, R.string.set_hand, R.string.set_hand_do), Choice.HAND_COLOUR to Triple(R.drawable.set_look, R.string.set_hand_colour, 0), Choice.CURSOR to Triple(R.drawable.set_cursor, R.string.set_cursor, R.string.set_cursor_do), Choice.PINCH to Triple(R.drawable.set_far, R.string.set_pinch, R.string.set_pinch_do),
            Choice.PALM to Triple(R.drawable.set_hands, R.string.sign_palm, R.string.sign_palm_do), Choice.FIST to Triple(R.drawable.set_hands, R.string.sign_fist, R.string.sign_fist_do), Choice.TWO to Triple(R.drawable.set_signs, R.string.sign_two, R.string.sign_two_do), Choice.CROSS to Triple(R.drawable.set_signs, R.string.sign_cross, R.string.sign_cross_do), Choice.WALK to Triple(R.drawable.set_box, R.string.sign_walk, R.string.sign_walk_do),
            Choice.SOUNDS to Triple(R.drawable.set_sounds, R.string.set_sounds, R.string.set_sounds_do), Choice.BUZZ to Triple(R.drawable.set_buzz, R.string.set_buzz, R.string.set_buzz_do),
            Choice.CALLS to Triple(R.drawable.call_answer, R.string.set_calls_in, R.string.set_calls_do), Choice.HUSH to Triple(R.drawable.set_rest, R.string.set_hush, R.string.set_hush_do),
            Choice.RING to Triple(R.drawable.set_look, R.string.set_ring, R.string.set_ring_do), Choice.TALK to Triple(R.drawable.set_windows, R.string.set_talk, R.string.set_talk_do))
    }
}

/** The keyboard: its keys and signs, the text above them, and the key pointed at. In the board's own measure, from its middle. */
class BoardDrawing(private val context: Context) {
    private val board = bitmap(Keyboard.HALF_W, Keyboard.HALF_H, SHARP); private val top = bitmap(Keyboard.HALF_W, TOP_H, SHARP); private val one = bitmap(HOT_W, HOT_H, HOT_SHARP)
    private fun bitmap(w: Double, h: Double, sharp: Float) = Bitmap.createBitmap((2 * w * sharp).toInt(), (2 * h * sharp).toInt(), Bitmap.Config.ARGB_8888)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); color = Color.WHITE }
    private val full = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun Canvas.word(s: String, x: Double, y: Double, size: Float, alpha: Int = 255, room: Double = 1e6) {
        text.textAlign = Paint.Align.CENTER; text.textSize = size; text.alpha = alpha; val w = text.measureText(s); if (w > room) text.textSize = (size * room / w).toFloat()
        drawText(s, x.toFloat(), y.toFloat() - (text.ascent() + text.descent()) / 2, text)
    }
    private fun Canvas.plate(x: Double, y: Double, w: Double, h: Double, corner: Double, color: Int) { full.color = color; drawRoundRect(RectF((x - w).toFloat(), (y - h).toFloat(), (x + w).toFloat(), (y + h).toFloat()), corner.toFloat(), corner.toFloat(), full) }

    /** The thin style: no colour, and dark on the white key you point at. */
    var thin = false; private var ink = Color.WHITE
    fun keys(k: Keyboard, color: Int): Bitmap {
        board.eraseColor(Color.TRANSPARENT); val c = Canvas(board); c.scale(SHARP, SHARP); c.translate(Keyboard.HALF_W.toFloat(), Keyboard.HALF_H.toFloat())
        for (o in k.keys) {
            val main = o.kind == Keyboard.Kind.LETTER && o.text.length == 1 && o.text != "." || o.kind == Keyboard.Kind.SPACE; val held = o.kind == Keyboard.Kind.SHIFT && k.shift != Keyboard.Shift.OFF
            if (!o.small) c.plate(o.x, o.y, o.halfW, o.halfH, 44.0, if (o.kind == Keyboard.Kind.GO && thin) Color.argb(84, 255, 255, 255) else if (o.kind == Keyboard.Kind.GO) Color.rgb(color shr 16 and 255, color shr 8 and 255, color and 255) else Color.argb(if (held) 96 else if (main) 32 else 16, 255, 255, 255))
            face(c, k, o, o.x, o.y)
        }
        for (o in k.rounds) { c.plate(o.x, o.y, o.halfW, o.halfH, 59.0, Color.argb(20, 255, 255, 255)); face(c, k, o, o.x, o.y) }
        return board
    }
    private fun face(c: Canvas, k: Keyboard, o: Keyboard.Key, x: Double, y: Double, clear: Boolean = false) {
        text.color = ink; fun sign(id: Int) = context.sign(c, id, x.toFloat(), y.toFloat(), 34f, color = ink)
        when (o.kind) {
            Keyboard.Kind.LETTER -> { val s = k.textOf(o); if (o.small) c.word(s, x, y, if (clear) 52f else 44f, if (clear) 255 else 165) else c.word(if (s.length == 1 && s[0] in MARKS) "\u25cc$s" else s, x, y, if (s.length > 1) 46f else 72f, room = 2 * o.halfW - 24) }
            Keyboard.Kind.SHIFT -> sign(if (k.shift == Keyboard.Shift.LOCK) R.drawable.key_lock else R.drawable.key_shift)
            Keyboard.Kind.DELETE -> sign(R.drawable.key_delete); Keyboard.Kind.VOICE -> sign(R.drawable.key_mic); Keyboard.Kind.CLOSE -> sign(R.drawable.key_close)
            Keyboard.Kind.SIGNS -> c.word(if (k.page != Keyboard.Page.SIGNS) "?123" else if (k.hindi) "\u0915\u0916\u0917" else "abc", x, y, 48f)
            Keyboard.Kind.TONGUE -> c.word(if (k.page == Keyboard.Page.HINDI) "English" else "\u0939\u093f\u0928\u094d\u0926\u0940", x, y, 48f)
            Keyboard.Kind.GO -> {
                val s = context.getString(GO.getValue(k.field.go)); val find = k.field.go == Field.Go.SEARCH
                if (find) { text.textSize = 52f; val w = minOf(text.measureText(s), 260f); context.sign(c, R.drawable.key_find, (x - w / 2 - 12).toFloat(), y.toFloat(), 29f, color = ink); c.word(s, x + 34, y, 52f, room = 260.0) } else c.word(s, x, y, 52f, room = 340.0)
            }
            Keyboard.Kind.WORD -> c.word(k.words.getOrNull((0..2).first { k.chip(it) === o }) ?: "", x, y, 48f, room = 370.0)
            Keyboard.Kind.SPACE -> Unit
        }
    }
    /** Your text with the caret, and the words it could become. */
    fun top(k: Keyboard): Bitmap {
        top.eraseColor(Color.TRANSPARENT); val c = Canvas(top); c.scale(SHARP, SHARP); c.translate(Keyboard.HALF_W.toFloat(), (TOP_H - TOP_Y).toFloat())
        c.plate(0.0, Keyboard.TEXT_Y, BOX, 59.0, 59.0, if (thin) Color.argb(96, 24, 21, 18) else Color.argb(190, 10, 11, 16)); val mid = Keyboard.TEXT_Y
        if (k.listening) { full.color = Color.rgb(255, 96, 88); c.drawCircle((-BOX + 62).toFloat(), mid.toFloat(), 15f, full) }
        val before = if (k.listening && k.field.before.isEmpty()) "" else k.field.before.replace('\n', ' '); val room = 2 * BOX - 120 - (if (k.listening) 50 else 0); val left = -BOX + 58 + (if (k.listening) 50 else 0)
        text.textAlign = Paint.Align.LEFT; text.textSize = 62f; val y = mid.toFloat() - (text.ascent() + text.descent()) / 2; val w = text.measureText(before); val x = (left - maxOf(0.0, w - room * 0.86)).toFloat()
        c.save(); c.clipRect(left.toFloat() - 4, mid.toFloat() - 59, (left + room).toFloat(), mid.toFloat() + 59)
        text.alpha = 255; c.drawText(before, x, y, text); full.color = if (thin) Color.WHITE else CARET; c.drawRoundRect(RectF(x + w + 3, mid.toFloat() - 35, x + w + 8, mid.toFloat() + 35), 2.5f, 2.5f, full)
        val behind = if (k.listening) (if (before.isEmpty()) " " else "  ") + context.getString(R.string.voice_listens) else k.field.after.replace('\n', ' ').ifEmpty { k.rest }
        text.alpha = if (k.field.after.isEmpty() || k.listening) 105 else 255; c.drawText(behind, x + w + 11, y, text); c.restore()
        for (i in k.words.indices) { val o = k.chip(i); c.plate(o.x, o.y, o.halfW, o.halfH, o.halfH, Color.argb(if (i == 0) 44 else 22, 255, 255, 255)); face(c, k, o, o.x, o.y) }
        return top
    }
    fun hot(k: Keyboard, o: Keyboard.Key): Bitmap { one.eraseColor(Color.TRANSPARENT); val c = Canvas(one); c.scale(HOT_SHARP, HOT_SHARP); c.translate(HOT_W.toFloat(), HOT_H.toFloat()); if (thin) ink = INK; face(c, k, o, 0.0, 0.0, true); ink = Color.WHITE; text.color = ink; return one }

    companion object {
        const val TOP_Y = -380.0; const val TOP_H = 120.0; const val HOT_W = 220.0; const val HOT_H = 80.0
        private const val SHARP = 0.62f; private const val HOT_SHARP = 1.1f; private const val BOX = Keyboard.TEXT_W; private val CARET = Color.rgb(109, 163, 255)
        /** Hindi signs that hang on a letter: shown on a dotted ring. */
        private const val MARKS = "\u0901\u0902\u0903\u093c\u093e\u093f\u0940\u0941\u0942\u0943\u0947\u0948\u0949\u094b\u094c\u094d"
        private val GO = mapOf(Field.Go.GO to R.string.key_go, Field.Go.SEARCH to R.string.key_search, Field.Go.SEND to R.string.key_send, Field.Go.NEXT to R.string.key_next, Field.Go.DONE to R.string.key_done, Field.Go.ENTER to R.string.key_enter)
    }
}
