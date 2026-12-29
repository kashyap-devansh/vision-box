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
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.Choice
import io.github.kashyapdevansh.swapnaut.core.Fit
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
        status(c, 0f, Menu.PILL_Y.toFloat(), time, battery); context.sign(c, R.drawable.set_gear, m.gear.x.toFloat(), m.gear.y.toFloat(), 25f)
        return menu
    }
    private fun status(c: Canvas, x: Float, y: Float, time: String, battery: String) {
        icon(c, R.drawable.icon_clock, x - 172, y, 17f); write(c, time, x - 144, y + 11, 31f, 150f)
        icon(c, R.drawable.icon_battery, x + 52, y, 20f); write(c, battery, x + 84, y + 11, 31f, 120f)
    }

    private companion object {
        val SQUARE = setOf(R.drawable.icon_cricinfo, R.drawable.icon_amazon, R.drawable.icon_flipkart, R.drawable.icon_ndtv, R.drawable.icon_desmos)
        val ICONS = mapOf("youtube" to R.drawable.icon_youtube, "browser" to R.drawable.icon_globe, "spotify" to R.drawable.icon_spotify, "cricinfo" to R.drawable.icon_cricinfo, "wikipedia" to R.drawable.icon_wikipedia,
            "maps" to R.drawable.icon_openstreetmap, "imdb" to R.drawable.icon_imdb, "amazon" to R.drawable.icon_amazon, "flipkart" to R.drawable.icon_flipkart, "ndtv" to R.drawable.icon_ndtv, "desmos" to R.drawable.icon_desmos,
            "excalidraw" to R.drawable.icon_excalidraw, "movies" to R.drawable.icon_internetarchive)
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
            Welcome.Say.NAME -> { line(context.getString(R.string.app_name), 200f, 210f, "sans-serif-medium", 255, 0.02f); line(context.getString(R.string.say_name), 320f, 64f, "sans-serif", 230, 0.03f) }
        }
        return bitmap
    }
}

/** One of our own signs, drawn as lines. */
private fun Context.sign(c: Canvas, id: Int, x: Float, y: Float, half: Float, alpha: Int = 255) {
    val d = getDrawable(id) ?: return; d.setBounds((x - half).toInt(), (y - half).toInt(), (x + half).toInt(), (y + half).toInt()); d.alpha = alpha; d.draw(c)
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
        for (k in m.cards) card(c, k, m)
        return bitmap
    }
    private fun card(c: Canvas, k: Panel.Card, m: Panel) {
        if (k.item == Panel.Item.TEXT) return lines(c, k, R.string.privacy_camera to word(R.string.privacy_camera_is), R.string.privacy_net to word(R.string.privacy_net_is), R.string.privacy_kept to word(R.string.privacy_kept_is), R.string.privacy_count to word(R.string.privacy_count_is))
        if (k.item == Panel.Item.BACK) { context.sign(c, R.drawable.set_back, (k.x - k.halfW + 62).toFloat(), k.y.toFloat(), 25f); return write(c, word(R.string.set_back), k.x + 14, k.y + 13, 38f, 230.0, align = Paint.Align.CENTER) }
        val x = k.x - k.halfW + 36; val top = k.y - k.halfH; val room = 2 * k.halfW - 66; val seen = if (m.ready(k)) 255 else 110
        val what: Any = k.choice ?: k.page ?: k.item ?: return; val (sign, name, more) = SAYS[what] ?: return; val h = k.choice
        context.sign(c, sign, (x + 26).toFloat(), (top + 58).toFloat(), 31f, seen)
        if (k.item == Panel.Item.LIGHT) return write(c, word(name), x + 74, top + 71, 38f, room - 74)
        // Of a choice: how many there are and which one it is, as dots
        if (h != null) { val n = m.now[h]; for (i in 0 until h.count) { dot.alpha = if (i == n) 255 else 90; c.drawCircle((k.x + k.halfW - 40 - (h.count - 1 - i) * 24).toFloat(), (top + 58).toFloat(), if (i == n) 8f else 6f, dot) } }
        val state = when (h) { null -> word(more); Choice.REST -> if (m.now.rest == 0) word(R.string.set_off) else context.getString(R.string.set_minutes, m.now.rest)
            else -> word(OPTIONS.getValue(h)[m.now[h]]) + if (more != 0) "  ·  " + word(if (h == Choice.PALM && !m.now.on(h)) R.string.sign_palm_off else more) else "" }
        write(c, word(name), x, top + 136, 38f, room, alpha = seen); write(c, state, x, top + 178, 30f, room, soft = true, alpha = seen * 225 / 255)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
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
            Choice.NIGHT to STRENGTH, Choice.COLOUR to COLOURS + R.string.col_silver, Choice.GLASS to listOf(R.string.glass_frosted, R.string.glass_clear, R.string.glass_dark), Choice.GLOW to listOf(R.string.set_off, R.string.opt_normal, R.string.opt_strong), Choice.DIM to SWITCH, Choice.SHARP to listOf(R.string.opt_normal, R.string.sharp_more, R.string.sharp_most),
            Choice.SIZE to listOf(R.string.opt_small, R.string.opt_normal, R.string.opt_large, R.string.opt_huge), Choice.FAR to listOf(R.string.opt_near, R.string.opt_normal, R.string.opt_far), Choice.SCROLL to listOf(R.string.opt_slow, R.string.opt_normal, R.string.opt_fast), Choice.KEEP to SWITCH,
            Choice.HAND to listOf(R.string.set_off, R.string.opt_thin, R.string.opt_bold), Choice.HAND_COLOUR to listOf(R.string.col_white) + COLOURS, Choice.CURSOR to listOf(R.string.opt_small, R.string.opt_normal, R.string.opt_large), Choice.PINCH to listOf(R.string.pinch_easy, R.string.opt_normal, R.string.pinch_firm),
            Choice.PALM to SWITCH, Choice.FIST to SWITCH, Choice.TWO to SWITCH, Choice.CROSS to SWITCH, Choice.SOUNDS to SWITCH, Choice.BUZZ to STRENGTH)
        /** Of each card: its sign, its name, and a few words more (0: none). */
        val SAYS: Map<Any, Triple<Int, Int, Int>> = mapOf(
            Choice.NIGHT to Triple(R.drawable.set_night, R.string.set_night, 0), Panel.Item.LIGHT to Triple(R.drawable.set_light, R.string.set_light, 0), Choice.REST to Triple(R.drawable.set_rest, R.string.set_rest, 0),
            Panel.Page.LOOK to Triple(R.drawable.set_look, R.string.set_look, R.string.set_look_do), Panel.Page.WINDOWS to Triple(R.drawable.set_windows, R.string.set_windows, R.string.set_windows_do), Panel.Page.HANDS to Triple(R.drawable.set_hands, R.string.set_hands, R.string.set_hands_do),
            Panel.Page.SIGNS to Triple(R.drawable.set_signs, R.string.set_signs, R.string.set_signs_do), Panel.Page.FEEL to Triple(R.drawable.set_sounds, R.string.set_feel, R.string.set_feel_do), Panel.Page.PRIVACY to Triple(R.drawable.set_lock, R.string.set_privacy, R.string.set_privacy_do),
            Panel.Item.FIT to Triple(R.drawable.set_box, R.string.fit, R.string.set_fit_do), Panel.Item.WELCOME to Triple(R.drawable.set_star, R.string.welcome, R.string.set_welcome_do), Panel.Item.UNDO to Triple(R.drawable.set_undo, R.string.set_undo, R.string.set_undo_do), Panel.Item.RESET to Triple(R.drawable.set_star, R.string.set_reset, R.string.set_reset_do),
            Choice.COLOUR to Triple(R.drawable.set_look, R.string.set_colour, R.string.set_colour_do), Choice.GLASS to Triple(R.drawable.set_windows, R.string.set_glass, R.string.set_glass_do), Choice.GLOW to Triple(R.drawable.set_light, R.string.set_glow, R.string.set_glow_do), Choice.DIM to Triple(R.drawable.set_night, R.string.set_dim, R.string.set_dim_do), Choice.SHARP to Triple(R.drawable.set_size, R.string.set_sharp, R.string.set_sharp_do),
            Choice.SIZE to Triple(R.drawable.set_size, R.string.set_size, R.string.set_size_do), Choice.FAR to Triple(R.drawable.set_far, R.string.set_far, R.string.set_far_do), Choice.SCROLL to Triple(R.drawable.set_scroll, R.string.set_scroll, R.string.set_scroll_do), Choice.KEEP to Triple(R.drawable.set_undo, R.string.set_keep, R.string.set_keep_do),
            Choice.HAND to Triple(R.drawable.set_hands, R.string.set_hand, R.string.set_hand_do), Choice.HAND_COLOUR to Triple(R.drawable.set_look, R.string.set_hand_colour, 0), Choice.CURSOR to Triple(R.drawable.set_cursor, R.string.set_cursor, R.string.set_cursor_do), Choice.PINCH to Triple(R.drawable.set_far, R.string.set_pinch, R.string.set_pinch_do),
            Choice.PALM to Triple(R.drawable.set_hands, R.string.sign_palm, R.string.sign_palm_do), Choice.FIST to Triple(R.drawable.set_hands, R.string.sign_fist, R.string.sign_fist_do), Choice.TWO to Triple(R.drawable.set_signs, R.string.sign_two, R.string.sign_two_do), Choice.CROSS to Triple(R.drawable.set_signs, R.string.sign_cross, R.string.sign_cross_do),
            Choice.SOUNDS to Triple(R.drawable.set_sounds, R.string.set_sounds, R.string.set_sounds_do), Choice.BUZZ to Triple(R.drawable.set_buzz, R.string.set_buzz, R.string.set_buzz_do))
    }
}
