package io.github.kashyapdevansh.swapnaut.gallery

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import android.view.Display
import android.view.GestureDetector
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.OverScroller
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.Album
import io.github.kashyapdevansh.swapnaut.core.Cut
import io.github.kashyapdevansh.swapnaut.core.PageTouch
import io.github.kashyapdevansh.swapnaut.core.Shelf
import io.github.kashyapdevansh.swapnaut.core.Shot
import io.github.kashyapdevansh.swapnaut.web.Page
import kotlin.math.abs

/* The phone's albums, photos and videos in a window of their own, like a film service (the user's choice of 31 December 2026,
   drawing 3), and the player for the videos (drawing C: a strip of pictures to find a place). Like a website it lives on a display
   that exists only as a picture, so the window, the cinema and the touches work as for any page. Nothing leaves the phone. */
class GalleryPage(private val activity: Activity, private val w: Int, private val h: Int, private val photos: Photos, private val out: Out) : Page {
    interface Out {
        fun info(title: String)
        fun playing(on: Boolean)
        /** This window onto the cinema's screen; is it there already? */
        fun cinema()
        val inCinema: Boolean
        /** Its opening is over. */
        val begins: Boolean
        /** May the photos be looked at? And to ask for it. */
        val allowed: Boolean
        fun ask()
        fun subtitles(chosen: (Uri) -> Unit)
        fun say(what: Int)
        var seen: List<Shelf.Seen>
        fun subtitlesOf(id: Long): Uri?
        /** How this video is to be seen, as the user chose; null: not yet. */
        fun cutOf(id: Long): Cut?
        fun cut(id: Long, c: Cut)
        /** In 3D, or all round you: past this page, straight into the room. null: no longer. wide: one eye's picture for its height. */
        fun reel(c: Cut?, wide: Double, to: ((Surface) -> Unit)?)
        /** The player's buttons came or went. */
        fun controls(on: Boolean)
    }
    private enum class Place { HOME, ALBUM, PHOTO, VIDEO }

    private var display: VirtualDisplay? = null; private var show: Screen? = null
    private var shelf: Shelf? = null; private var look = 0
    private var place = Place.HOME; private var album: Album? = null; private var at = 0; private var video: Shot? = null; private var from = Place.HOME
    private var film: Film? = null; private var cut = Cut(); private var chosen = false; private var filmW = 0; private var filmH = 0
    private var downAt = 0L; private var still = false; private var goesOn = false

    override val url = "swapnaut:gallery"
    override val name get() = when (place) { Place.VIDEO -> video?.name; Place.ALBUM, Place.PHOTO -> album?.name; else -> null } ?: activity.getString(R.string.gallery)
    private fun tell() = out.info(name)

    override fun attach(surface: Surface?) {
        val d = display; if (d != null) { d.surface = surface; return }
        if (surface == null) return
        val made = activity.getSystemService(DisplayManager::class.java).createVirtualDisplay("Swapnaut page", w, h, 300, surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        if (made == null) { Log.w(TAG, "No virtual display"); return }
        display = made; show = Screen(activity, made.display).also { it.show() }; tell(); reload()
    }
    override fun touch(a: PageTouch.Action, x: Double, y: Double, time: Long) {
        val s = show ?: return; if (a == PageTouch.Action.DOWN) downAt = time
        val e = MotionEvent.obtain(downAt, time, when (a) { PageTouch.Action.DOWN -> MotionEvent.ACTION_DOWN; PageTouch.Action.MOVE -> MotionEvent.ACTION_MOVE; PageTouch.Action.UP -> MotionEvent.ACTION_UP; PageTouch.Action.CANCEL -> MotionEvent.ACTION_CANCEL }, x.toFloat(), y.toFloat(), 0)
        e.source = InputDevice.SOURCE_TOUCHSCREEN; s.window?.decorView?.dispatchTouchEvent(e); e.recycle()
    }
    /** Looks again what there is. */
    override fun reload() {
        // (only the latest look counts: what may be looked at can change while one is under way)
        val mine = ++look
        if (!out.allowed && !photos.pretend) { if (shelf != null) { if (own) leave(); shelf = null; photos.keep { false } }; draw(); return }
        photos.all { all -> if (mine != look) return@all
            val s = Shelf(all, activity.getString(R.string.gallery_videos), out.seen); val was = album?.shots?.getOrNull(at); shelf = s; photos.keep(s::has); album = album?.let(s::same)
            if (place == Place.PHOTO) { val now = album?.let { a -> was?.let { Shelf.place(a, it) } }; if (now != null) at = now else leave() }
            else if (place == Place.VIDEO && own && video?.let { s.has(it.uri) } == false) leave() else if (place == Place.ALBUM && album == null) leave()
            if (from == Place.ALBUM && album == null) from = Place.HOME
            draw() }
    }
    /** What's shown is from the phone's gallery (not a file of a test). */
    private val own get() = video?.id != -1L
    /** What was shown is no longer there: back to the beginning. */
    private fun leave() { stop(); place = Place.HOME; from = Place.HOME; album = null; tell(); show?.wall?.come() }
    override fun back() { when (place) { Place.VIDEO -> { stop(); place = from }; Place.PHOTO -> place = from; Place.ALBUM -> { place = Place.HOME; album = null }; Place.HOME -> Unit }; tell(); show?.wall?.come(); draw() }
    override fun pause() { if (!still) { still = true; goesOn = film?.playing == true }; film?.pause(); remember() }
    override fun resume() { val was = still; still = false; if (was && goesOn) film?.play(); if (shelf == null) reload() }
    override fun sleep() = pause()
    override fun close() { stop(); photos.close(); show?.dismiss(); show = null; display?.release(); display = null }
    private fun draw() { show?.wall?.invalidate() }

    /** Where the video stands is kept every few seconds and at its end. */
    private fun remember() { val f = film ?: return; val v = video ?: return; if (photos.pretend || f.long <= 0) return; out.seen = Shelf.keep(out.seen, v.id, f.at) }
    private fun stop() { remember(); film?.close(); film = null; video = null; if (!cut.plain) out.reel(null, 1.0, null); cut = Cut(); show?.picture?.visibility = View.VISIBLE; photos.forgetStrip(); out.playing(false); shelf = shelf?.let { s -> Shelf(s.rows.flatMap { it.shots }.distinctBy { it.uri }, activity.getString(R.string.gallery_videos), out.seen) } }
    private fun play(s: Shot) {
        val screen = show ?: return; if (place != Place.VIDEO) from = place; val begin = shelf?.stopped(s) ?: 0; stop(); place = Place.VIDEO; video = s; screen.wall.come(); photos.strip(s) { draw() }
        film = Film(activity, screen.picture, Uri.parse(s.uri), begin, out.subtitlesOf(s.id), object : Film.Out {
            override fun changed() { out.playing(film?.playing == true); screen.wall.stirred(); draw() }
            override fun shape(w: Int, h: Int, round: Boolean, eyes: Cut.Eyes?) { filmW = w; filmH = h; screen.fit(w, h); see(if (chosen) cut else Cut.guess(s.name, w, h, round, eyes)) }
            override fun failed() { out.say(R.string.gallery_not) ; back() }
        }); val c = out.cutOf(s.id); chosen = c != null; filmW = 0; filmH = 0; see(c ?: Cut()); film?.play(); tell(); draw()
    }
    /** Flat, half or all round you; with one picture or one for each eye. */
    private fun see(c: Cut) {
        val was = cut; cut = c; val f = film ?: return; val screen = show ?: return; val wide = c.wide(filmW, filmH)
        // (the player tells the size again each time it gets a new surface)
        if (c == was) { if (!c.plain && wide != wideNow) { wideNow = wide; out.reel(c, wide, null) }; return }; wideNow = wide
        if (c.plain) { if (!was.plain) { out.reel(null, 1.0, null); screen.picture.visibility = View.VISIBLE; f.onto(null) } }
        else { screen.picture.visibility = View.INVISIBLE; out.reel(c, wide) { if (film === f && !cut.plain) f.onto(it) } }
        screen.wall.stirred(); draw()
    }
    private var wideNow = 0.0
    private fun choose(c: Cut) { chosen = true; video?.let { if (!photos.pretend) out.cut(it.id, c) }; see(c) }
    private var see = 0.0
    override fun glass(see: Double) { this.see = see; draw() }
    override fun hold(on: Boolean) { val f = film ?: return; if (on) { held = f.playing; f.pause() } else if (held) { held = false; f.play() } }
    private var held = false
    override fun stir(on: Boolean) { val wall = show?.wall ?: return; if (on) wall.stirred() else wall.settle() }
    /** The film waits for the cinema's opening, so nothing of it is missed. */
    private var waits = false
    private fun cinema() { val f = film ?: return; val on = f.playing; f.pause(); out.cinema(); val wall = show?.wall ?: return; var looks = 0
        waits = true; fun look() { if (film !== f || still) { waits = false; return }; if (out.begins || ++looks > 20 && !out.inCinema || looks > 300) { waits = false; if (on) f.play(); draw() } else wall.postDelayed(::look, 100) }; wall.postDelayed(::look, 100) }
    private fun pick(a: Album, i: Int) { val s = a.shots[i]; if (s.video) play(s) else { from = place; album = a; at = i; place = Place.PHOTO; tell(); draw() } }

    private inner class Screen(context: Context, d: Display) : Presentation(context, d) {
        lateinit var wall: Wall; lateinit var picture: TextureView
        override fun onCreate(state: Bundle?) {
            super.onCreate(state); window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            val box = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }; picture = TextureView(context); wall = Wall(context)
            box.addView(picture, FrameLayout.LayoutParams(w, h, Gravity.CENTER)); box.addView(wall, FrameLayout.LayoutParams(MATCH, MATCH)); setContentView(box, ViewGroup.LayoutParams(MATCH, MATCH))
        }
        fun fit(vw: Int, vh: Int) { val (a, b) = Shelf.fit(vw.toDouble(), vh.toDouble(), w.toDouble(), h.toDouble()); picture.layoutParams = FrameLayout.LayoutParams(a.toInt(), b.toInt(), Gravity.CENTER) }
    }

    /** All that's drawn over the video, or in its place. What can be tapped is noted down while drawing. */
    private inner class Wall(context: Context) : View(context), GestureDetector.OnGestureListener {
        private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = INK }; private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val clip = Path(); private val r = RectF()
        private val medium = Typeface.create(Typeface.SANS_SERIF, 500, false); private val bold = Typeface.create(Typeface.SANS_SERIF, 700, false)
        private val hits = ArrayList<Pair<RectF, () -> Unit>>(); private val touch = GestureDetector(context, this).apply { setIsLongpressEnabled(false) }
        private val down = OverScroller(context); private val along = OverScroller(context); private var row: Album? = null; private val shifts = HashMap<String, Float>(); private val scrolls = HashMap<String, Float>()
        private var tall = 0f; private var wide = 0f; private var drag = 0; private var seek = -1f; private var pressed: RectF? = null; private var swipe = 0f; private var stir = 0L; private var veil = 1f; private var savedAt = 0L
        private val key get() = if (place == Place.ALBUM) "in ${album?.name}" else "home"
        private var top: Float get() = scrolls[key] ?: 0f; set(v) { scrolls[key] = v }
        fun come() { down.forceFinished(true); along.forceFinished(true); swipe = 0f; stirred() }
        fun stirred() { stir = SystemClock.uptimeMillis(); veil = 1f; told(); invalidate() }
        fun settle() { stir = 0; invalidate() }
        private var said = true
        /** Whether the buttons can be seen: the room has to know when the video isn't in the window. */
        private fun told() { val on = veil > .3f; if (on != said) { said = on; out.controls(on) } }

        private fun say(c: Canvas, s: String, x: Float, y: Float, size: Float, room: Float = 1700f, strong: Boolean = false, color: Int = INK, align: Paint.Align = Paint.Align.LEFT): Float { text.typeface = if (strong) bold else medium; text.textSize = size; text.color = color; text.textAlign = align; val t = TextUtils.ellipsize(s, text, room, TextUtils.TruncateAt.END).toString(); c.drawText(t, x, y, text); return text.measureText(t) }
        private fun shade(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, a: Int, b: Int, l: Float, t: Float, rr: Float, bb: Float) { p.shader = LinearGradient(x0, y0, x1, y1, a, b, Shader.TileMode.CLAMP); c.drawRect(l, t, rr, bb, p); p.shader = null }
        private fun fill(c: Canvas, b: Bitmap, l: Float, t: Float, ww: Float, hh: Float) { val k = maxOf(ww / b.width, hh / b.height); val dx = (b.width * k - ww) / 2; val dy = (b.height * k - hh) / 2; r.set(l - dx, t - dy, l - dx + b.width * k, t - dy + b.height * k); c.drawBitmap(b, null, r, p) }
        /** Of a video with two pictures only the left eye's. */
        private fun piece(c: Canvas, b: Bitmap, l: Float, t: Float, ww: Float, hh: Float) { if (cut.eyes == Cut.Eyes.ONE) return fill(c, b, l, t, ww, hh); part.set(0, 0, if (cut.eyes == Cut.Eyes.SIDE) b.width / 2 else b.width, if (cut.eyes == Cut.Eyes.OVER) b.height / 2 else b.height); r.set(l, t, l + ww, t + hh); c.drawBitmap(b, part, r, p) }
        private val part = Rect()
        private fun hit(l: Float, t: Float, rr: Float, b: Float, on: () -> Unit) { hits.add(RectF(l, t, rr, b) to on) }
        private fun tile(c: Canvas, s: Shot, l: Float, t: Float, ww: Float, hh: Float, on: () -> Unit) {
            clip.rewind(); clip.addRoundRect(l, t, l + ww, t + hh, 24f, 24f, Path.Direction.CW); c.save(); c.clipPath(clip); p.color = CARD; c.drawRect(l, t, l + ww, t + hh, p); p.color = -1
            photos.small(s) { invalidate() }?.let { fill(c, it, l, t, ww, hh) }
            if (s.video) { val n = Shelf.time(s.long); text.typeface = medium; text.textSize = 24f; val tw = text.measureText(n) + 54; p.color = 0xb0000000.toInt(); c.drawRoundRect(l + ww - tw - 14, t + hh - 52, l + ww - 14, t + hh - 14, 13f, 13f, p); p.color = -1; arrow(c, l + ww - tw + 8, t + hh - 33, 9f, INK); say(c, n, l + ww - 28, t + hh - 24, 24f, align = Paint.Align.RIGHT)
                val seen = shelf?.stopped(s) ?: 0; if (seen > 0) { p.color = 0x66ffffff; c.drawRect(l, t + hh - 6, l + ww, t + hh, p); p.color = -1; c.drawRect(l, t + hh - 6, l + ww * seen / s.long, t + hh, p) } }
            c.restore(); if (pressed?.contains(l + ww / 2, t + hh / 2) == true) { p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = -1; c.drawRoundRect(l + 2, t + 2, l + ww - 2, t + hh - 2, 23f, 23f, p); p.style = Paint.Style.FILL }
            hit(l, t, l + ww, t + hh, on)
        }
        private fun arrow(c: Canvas, x: Float, y: Float, s: Float, color: Int) { clip.rewind(); clip.moveTo(x - s * .7f, y - s); clip.lineTo(x + s, y); clip.lineTo(x - s * .7f, y + s); clip.close(); p.color = color; c.drawPath(clip, p); p.color = -1 }
        private fun pill(c: Canvas, l: Float, t: Float, ww: Float, hh: Float, on: Boolean, does: () -> Unit) { val push = pressed?.let { it.left == l && it.top == t } == true; p.color = if (on || push) INK else PILL; c.drawRoundRect(l, t, l + ww, t + hh, hh / 2, hh / 2, p); p.color = -1; hit(l, t, l + ww, t + hh, does) }
        private fun sign(c: Canvas, id: Int, x: Float, y: Float, half: Float, color: Int = INK) { val d = context.getDrawable(id)?.mutate() ?: return; d.setTint(color); d.setBounds((x - half).toInt(), (y - half).toInt(), (x + half).toInt(), (y + half).toInt()); d.draw(c) }

        override fun onDraw(c: Canvas) {
            hits.clear(); val s = shelf
            when {
                place == Place.VIDEO -> controls(c)
                s == null -> { c.drawColor(ground); if (!out.allowed && !photos.pretend) { say(c, context.getString(R.string.gallery_ask), 960f, 470f, 50f, strong = true, align = Paint.Align.CENTER); say(c, context.getString(R.string.gallery_ask_do), 960f, 536f, 31f, color = SOFT, align = Paint.Align.CENTER); pill(c, 790f, 596f, 340f, 100f, true) { out.ask() }; say(c, context.getString(R.string.gallery_allow), 960f, 658f, 34f, color = BLACK, align = Paint.Align.CENTER) } }
                s.rows.isEmpty() -> { c.drawColor(ground); say(c, context.getString(R.string.gallery_none), 960f, 550f, 46f, strong = true, align = Paint.Align.CENTER) }
                place == Place.PHOTO -> photo(c)
                place == Place.ALBUM -> grid(c)
                else -> home(c, s)
            }
        }
        /** See-through, as a website's plain background (see WebPage.GLASS). */
        private val ground get() = if (see > 0) { val b = ((1 - see) * 12).toInt(); val a = (see * 255 + (1 - see) * 12).toInt(); android.graphics.Color.rgb(a, b, a) } else BLACK
        private fun home(c: Canvas, s: Shelf) {
            c.drawColor(ground); var y = -top; val f = s.first
            if (f != null) {
                if (y > -600) {
                    val stopped = s.stopped(f); c.save(); if (see > 0) { edge.rewind(); edge.addRoundRect(36f, y + 36, 1884f, y + 470, 36f, 36f, android.graphics.Path.Direction.CW); c.clipPath(edge) } else c.clipRect(0f, y, 1920f, y + 580); (photos.large(f, stopped) { invalidate() } ?: photos.small(f) { invalidate() })?.let { fill(c, it, 0f, y, 1920f, 580f) }
                    shade(c, 60f, 0f, 1180f, 0f, BLACK, CLEAR, 0f, y, 1920f, y + 580); shade(c, 0f, y + 580, 0f, y + 300, BLACK, CLEAR, 0f, y, 1920f, y + 580); c.restore()
                    say(c, context.getString(if (stopped > 0) R.string.gallery_go_on else R.string.gallery_newest), 72f, y + 138, 28f, color = SOFT); say(c, f.name, 72f, y + 216, 64f, 1250f, true)
                    say(c, if (stopped > 0) context.getString(R.string.gallery_left, Shelf.time(f.long - stopped)) else Shelf.time(f.long), 72f, y + 272, 31f, color = SOFT); if (stopped > 0) { p.color = 0x44ffffff; c.drawRoundRect(72f, y + 300, 492f, y + 308, 4f, 4f, p); p.color = -1; c.drawRoundRect(72f, y + 300, 72f + 420f * stopped / f.long, y + 308, 4f, 4f, p) }
                    pill(c, 72f, y + 344, 250f, 96f, true) { play(f) }; arrow(c, 72f + 66, y + 392, 16f, BLACK); say(c, context.getString(R.string.gallery_play), 72f + 98, y + 403, 33f, 140f, color = BLACK)
                    if (!out.inCinema) { pill(c, 342f, y + 344, 380f, 96f, false) { play(f); cinema() }; sign(c, R.drawable.set_cinema, 342f + 62, y + 392, 23f); say(c, context.getString(R.string.gallery_cinema), 342f + 100, y + 403, 33f, 260f) }
                }
                y += 500
            } else { say(c, context.getString(R.string.gallery), 72f, y + 110, 52f, strong = true); y += 130 }
            for (a in s.rows) {
                if (y < 1080 && y > -ROW) {
                    val x0 = say(c, a.name, 72f, y + 46, 35f, 900f, true); say(c, "${a.shots.size}", 72f + x0 + 20, y + 46, 27f, color = SOFT); say(c, context.getString(R.string.gallery_all), 1848f, y + 46, 27f, color = SOFT, align = Paint.Align.RIGHT)
                    hit(0f, y - 8, 1920f, y + 64) { album = a; place = Place.ALBUM; come(); tell() }
                    val ww = if (a.videos) 372f else 296f; val n = minOf(a.shots.size, MOST); val x = 72f - (shifts[a.name] ?: 0f)
                    for (i in 0 until n) { val l = x + i * (ww + 18); if (l > -ww && l < 1920) tile(c, a.shots[i], l, y + 72, ww, TILE) { pick(a, i) } }
                }
                y += ROW
            }
            tall = y + top + 30
        }
        private fun grid(c: Canvas) {
            val a = album ?: return; c.drawColor(ground); val first = ((top - 150) / 262).toInt().coerceAtLeast(0) * 5
            c.save(); if (see > 0) c.clipRect(0f, 132f, 1920f, 1080f)
            for (i in first until minOf(a.shots.size, first + 35)) { val l = 72f + i % 5 * 358.4f; val t = 150f + i / 5 * 262f - top; if (t < 1080 && t > -262) tile(c, a.shots[i], l, t, 342.4f, 246f) { pick(a, i) } }
            c.restore(); tall = 150f + (a.shots.size + 4) / 5 * 262f + 40
            hits.removeAll { it.first.top < 120 && it.first.bottom < 130 }; if (see == 0.0) shade(c, 0f, 100f, 0f, 150f, BLACK, CLEAR, 0f, 0f, 1920f, 150f); back(c); val x = say(c, a.name, 190f, 86f, 44f, 1300f, true); say(c, "${a.shots.size}", 190f + x + 22, 86f, 28f, color = SOFT)
        }
        private val edge = android.graphics.Path()
        private fun back(c: Canvas) { pill(c, 72f, 26f, 90f, 90f, false) { this@GalleryPage.back() }; sign(c, R.drawable.set_back, 117f, 71f, 24f) }
        private fun photo(c: Canvas) {
            val a = album ?: return; c.drawColor(0xff000000.toInt())
            for (i in at - 1..at + 1) { val s = a.shots.getOrNull(i) ?: continue; val x = swipe + (i - at) * 1960f; if (abs(x) >= 1920) { if (!s.video) photos.large(s, 0) { invalidate() }; continue }; val b = photos.large(s, 0) { invalidate() } ?: photos.small(s) { invalidate() } ?: continue; val (ww, hh) = Shelf.fit(b.width.toDouble(), b.height.toDouble(), 1920.0, 1080.0); r.set(x + 960 - ww.toFloat() / 2, 540 - hh.toFloat() / 2, x + 960 + ww.toFloat() / 2, 540 + hh.toFloat() / 2); c.drawBitmap(b, null, r, p) }
            val s = a.shots[at]; if (s.video) { pill(c, 880f, 460f, 160f, 160f, true) { play(s) }; arrow(c, 966f, 540f, 34f, BLACK) }
            if (veil > .01f) { val o = c.saveLayerAlpha(0f, 0f, 1920f, 1080f, (255 * veil).toInt()); back(c); pill(c, 1690f, 32f, 158f, 78f, false) { }; say(c, "${at + 1} / ${a.shots.size}", 1769f, 81f, 27f, 140f, align = Paint.Align.CENTER); c.restoreToCount(o) }; fade(true)
        }
        /** They go by themselves while it plays. */
        private fun fade(goes: Boolean) { val left = STAYS - (SystemClock.uptimeMillis() - stir); if ((!goes || pressed != null || seek >= 0) && !(cut.around && stir == 0L)) { veil = 1f; told(); return }; if (left > 0) postInvalidateDelayed(left) else if (veil > 0) { veil = maxOf(0f, veil - .07f); told(); postInvalidateOnAnimation() } }

        private fun controls(c: Canvas) {
            val f = film ?: return; if (waits) return; val now = SystemClock.uptimeMillis(); if (now - savedAt > 5000) { savedAt = now; remember() }
            f.words?.let { w -> val lines = w.split('\n').takeLast(3); val y0 = if (veil > .5f) 640f else 1000f; lines.forEachIndexed { i, l -> text.setShadowLayer(8f, 0f, 2f, 0xff000000.toInt()); say(c, l, 960f, y0 - (lines.size - 1 - i) * 62, 50f, align = Paint.Align.CENTER); text.clearShadowLayer() } }
            if (veil > .01f) {
                val o = c.saveLayerAlpha(0f, 0f, 1920f, 1080f, (255 * veil).toInt()); shade(c, 0f, 1080f, 0f, 560f, 0xe6000000.toInt(), CLEAR, 0f, 560f, 1920f, 1080f); shade(c, 0f, 0f, 0f, 190f, 0xb0000000.toInt(), CLEAR, 0f, 0f, 1920f, 190f)
                back(c); say(c, video?.name ?: "", 190f, 84f, 38f, 1400f, true)
                val k = if (seek >= 0) seek else if (f.long > 0) (f.at.toFloat() / f.long).coerceIn(0f, 1f) else 0f; val x = L + (R0 - L) * k
                clip.rewind(); clip.addRoundRect(L, S, R0, S + SH, 24f, 24f, Path.Direction.CW); c.save(); c.clipPath(clip); p.color = CARD; c.drawRect(L, S, R0, S + SH, p); p.color = -1; val each = (R0 - L) / Photos.STRIP
                for (i in 0 until Photos.STRIP) photos.piece(i)?.let { c.save(); c.clipRect(L + i * each, S, L + (i + 1) * each + 1, S + SH); piece(c, it, L + i * each, S, each + 1, SH); c.restore() }
                p.color = 0x8c000000.toInt(); c.drawRect(x, S, R0, S + SH, p); p.color = -1; c.restore(); c.drawRoundRect(x - 6, S - 16, x + 6, S + SH + 16, 6f, 6f, p)
                val t = Shelf.time((k * f.long).toLong()); text.typeface = medium; text.textSize = 32f; val tw = text.measureText(t) + 36; val tx = x.coerceIn(L + tw / 2, R0 - tw / 2); c.drawRoundRect(tx - tw / 2, S - 78, tx + tw / 2, S - 28, 16f, 16f, p); say(c, t, tx, S - 42, 32f, color = BLACK, align = Paint.Align.CENTER); say(c, Shelf.time(f.long), 1846f, S + SH / 2 + 11, 31f, 160f, align = Paint.Align.RIGHT)
                pill(c, 86f, S - 5, 128f, 128f, true) { f.toggle(); stirred() }
                if (f.playing) { p.color = BLACK; c.drawRoundRect(131f, S + 35, 143f, S + 83, 5f, 5f, p); c.drawRoundRect(157f, S + 35, 169f, S + 83, 5f, 5f, p); p.color = -1 } else arrow(c, 154f, S + 59, 26f, BLACK)
                val cinema = !out.inCinema && !cut.around; var q = 960f - (if (cinema) 664f else 528f); fun button(ww: Float, s: String, does: () -> Unit) { pill(c, q, 946f, ww, 92f, false, does); say(c, s, q + ww / 2, 1003f, 31f, ww - 20, align = Paint.Align.CENTER); q += ww + 16 }
                button(170f, "\u2212 10 s") { f.jump(-10_000); stirred() }; button(170f, "+ 10 s") { f.jump(10_000); stirred() }; button(186f, context.getString(R.string.gallery_words)) { words(f) }; button(130f, "${"%.2f".format(java.util.Locale.ROOT, f.speed).trimEnd('0').trimEnd('.')}\u00d7") { f.faster(); stirred() }
                button(170f, context.getString(when (cut.shape) { Cut.Shape.FLAT -> R.string.cut_flat; Cut.Shape.HALF -> R.string.cut_half; Cut.Shape.ROUND -> R.string.cut_round })) { choose(cut.nextShape()) }
                button(182f, context.getString(when (cut.eyes) { Cut.Eyes.ONE -> R.string.cut_one; Cut.Eyes.SIDE -> R.string.cut_side; Cut.Eyes.OVER -> R.string.cut_over })) { choose(cut.nextEyes()) }
                if (cinema) { pill(c, q, 946f, 256f, 92f, false) { cinema() }; sign(c, R.drawable.set_cinema, q + 50, 992f, 22f); say(c, context.getString(R.string.cinema), q + 86, 1003f, 31f, 160f) }
                c.restoreToCount(o)
            }
            fade(f.playing); if (f.playing || f.words != null) postInvalidateDelayed(if (veil > .01f) 100 else 200)
        }
        private fun words(f: Film) { stirred(); if (f.nextWords()) return; out.subtitles { f.add(it) } }

        // Touches
        @SuppressLint("ClickableViewAccessibility")      // (the click is told where a tap is known to be one: onSingleTapUp)
        override fun onTouchEvent(e: MotionEvent): Boolean {
            touch.onTouchEvent(e)
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                if (seek >= 0) { val f = film; if (f != null && e.actionMasked == MotionEvent.ACTION_UP) f.seek((seek * f.long).toLong(), true); seek = -1f; stirred() }
                if (place == Place.PHOTO && drag == 1) settle(0f)
                pressed = null; drag = 0; invalidate()
            }
            return true
        }
        override fun onDown(e: MotionEvent): Boolean {
            down.forceFinished(true); along.forceFinished(true); drag = 0; pressed = hits.lastOrNull { it.first.contains(e.x, e.y) }?.first
            if (place == Place.VIDEO && veil > .3f && e.x in L - 30..R0 + 30 && e.y in S - 40..S + SH + 24) { seek = place(e.x); stir = SystemClock.uptimeMillis() }
            row = if (place == Place.HOME) at(e.y) else null; invalidate(); return true
        }
        private fun place(x: Float) = ((x - L) / (R0 - L)).coerceIn(0f, 1f)
        private fun at(y: Float): Album? { val s = shelf ?: return null; val i = Math.floor(((y + top - (if (s.first != null) 500 else 130)) / ROW).toDouble()).toInt(); return s.rows.getOrNull(i) }
        private fun widest(a: Album) = (72 * 2 - 18 + minOf(a.shots.size, MOST) * ((if (a.videos) 372f else 296f) + 18) - 1920).coerceAtLeast(0f)
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (seek >= 0) { seek = place(e2.x); val f = film; if (f != null) f.seek((seek * f.long).toLong(), false); stirred(); return true }
            pressed = null; if (drag == 0) drag = if (abs(dx) > abs(dy)) 1 else 2; val a = row
            when { place == Place.PHOTO -> if (drag == 1) swipe -= dx; place == Place.VIDEO -> Unit
                drag == 1 && a != null -> shifts[a.name] = ((shifts[a.name] ?: 0f) + dx).coerceIn(0f, widest(a)); drag == 2 -> top = (top + dy).coerceIn(0f, (tall - 1080).coerceAtLeast(0f)) }
            invalidate(); return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (seek >= 0) return true; val a = row
            when { place == Place.PHOTO -> if (drag == 1) { settle(vx); drag = 0 }; place == Place.VIDEO -> Unit
                drag == 1 && a != null -> along.fling((shifts[a.name] ?: 0f).toInt(), 0, -vx.toInt(), 0, 0, widest(a).toInt(), 0, 0); drag == 2 -> down.fling(0, top.toInt(), 0, -vy.toInt(), 0, 0, 0, (tall - 1080).coerceAtLeast(0f).toInt()) }
            postInvalidateOnAnimation(); return true
        }
        /** The photo pulled aside: to the next one, or back. */
        private fun settle(v: Float) { val n = album?.shots?.size ?: return; val to = if (swipe + v * .15f < -480 && at < n - 1) 1 else if (swipe + v * .15f > 480 && at > 0) -1 else 0; at += to; swipe += to * 1960f; along.startScroll(swipe.toInt(), 0, -swipe.toInt(), 0, 320); if (to != 0) stirred(); invalidate() }
        override fun computeScroll() {
            if (down.computeScrollOffset()) { top = down.currY.toFloat(); postInvalidateOnAnimation() }
            if (along.computeScrollOffset()) { if (place == Place.PHOTO) swipe = along.currX.toFloat() else row?.let { shifts[it.name] = along.currX.toFloat() }; postInvalidateOnAnimation() }
        }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (seek >= 0) return true; val hidden = (place == Place.VIDEO || place == Place.PHOTO) && veil < .3f; val h = if (hidden) null else hits.lastOrNull { it.first.contains(e.x, e.y) }
            // (on the film itself: the controls come, or go)
            if (h != null) h.second() else if (place == Place.VIDEO || place == Place.PHOTO) if (hidden) stirred() else { stir = 0; invalidate() }
            performClick(); invalidate(); return true
        }
        override fun performClick(): Boolean { super.performClick(); return true }
        override fun onShowPress(e: MotionEvent) = Unit
        override fun onLongPress(e: MotionEvent) = Unit
    }

    /** For tests over the cable: straight to one of its places. */
    fun test(where: String, file: String = "") { val s = shelf ?: return; when (where) { "video" -> s.first?.let(::play); "file", "hall" -> { play(Shot(-1, "file:///data/local/tmp/swapnaut/$file", true, file.substringBeforeLast('.'), "", 0, 12_000)); if (where == "hall") cinema() }; "cinema" -> { s.first?.let(::play); cinema() }; "album" -> { album = s.rows.last(); place = Place.ALBUM }; "photo" -> { val a = s.rows.last(); pick(a, a.shots.indexOfFirst { !it.video }) } }; draw() }

    private companion object {
        const val TAG = "Swapnaut"; const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val BLACK = 0xff0b0c0e.toInt(); const val CLEAR = 0x000b0c0e; const val INK = 0xfff4f4f1.toInt(); const val SOFT = 0xffb4b4ae.toInt(); const val CARD = 0xff1a1c20.toInt(); const val PILL = 0xd9202227.toInt()
        const val ROW = 330f; const val TILE = 222f; const val MOST = 40; const val STAYS = 3500L
        const val L = 250f; const val R0 = 1670f; const val S = 786f; const val SH = 118f      // the strip
    }
}
