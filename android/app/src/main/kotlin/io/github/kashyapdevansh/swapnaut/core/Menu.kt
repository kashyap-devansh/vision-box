package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Something to open. color: its light, as 0xRRGGBB. */
class App(val id: String, val name: String, val url: String, val color: Int) {
    companion object {
        /** The first one gets the big card. */
        val ALL = listOf(
            App("youtube", "YouTube", "https://m.youtube.com/", 0xff8a5a),
            // (these three aren't websites)
            App("gallery", "Gallery", "swapnaut:gallery", 0xf1f1ee),
            App("cinema", "Cinema", "swapnaut:cinema", 0xffb36b),
            App("dinosaurs", "Dinosaur world", "swapnaut:dinosaurs", 0x9fc48a),
            App("browser", "Browser", "https://www.google.com/", 0x5ab0ff),
            App("spotify", "Spotify", "https://open.spotify.com/embed/playlist/37i9dQZF1DXcBWIGoYBM5M", 0x1ed760),
            App("whatsapp", "WhatsApp", "https://web.whatsapp.com/", 0x25d366),
            App("instagram", "Instagram", "https://www.instagram.com/", 0xff5f8f),
            App("music", "YouTube Music", "https://music.youtube.com/", 0xff5a5a),
            App("movies", "Free Movies", "https://archive.org/details/feature_films", 0xd6d9e6),
            App("cricinfo", "Cricinfo", "https://www.espncricinfo.com/", 0x3ba7e8),
            App("wikipedia", "Wikipedia", "https://en.m.wikipedia.org/wiki/Main_Page", 0xe8e8ee),
            App("imdb", "IMDb", "https://m.imdb.com/", 0xf5c518),
            App("maps", "Maps", "https://www.openstreetmap.org/", 0x8fd17f),
            App("amazon", "Amazon", "https://www.amazon.in/", 0xff9d2e),
            App("flipkart", "Flipkart", "https://www.flipkart.com/", 0xffd53b),
            App("ndtv", "NDTV", "https://www.ndtv.com/", 0xff5a5a),
            App("desmos", "Desmos", "https://www.desmos.com/calculator", 0x5fc98a),
            App("excalidraw", "Excalidraw", "https://excalidraw.com/", 0x8f8bff),
            App("photopea", "Photopea", "https://www.photopea.com/", 0x1fcdb8),
        )
        const val YOUTUBE = "youtube"; const val GALLERY = "gallery"; const val CINEMA = "cinema"; const val DINOSAURS = "dinosaurs"
        /** Of this one there may be several. */
        const val BROWSER = "browser"
        /** A website the user keeps in the menu. */
        const val OWN = "own:"
        const val MOST = 12
        /** An address as people type it. Null: it isn't one. */
        fun address(typed: String): String? {
            val s = typed.trim().replace(Regex("^(?i)https?://"), ""); val host = s.substringBefore('/').substringBefore('?')
            return if (s.any { it.isWhitespace() } || !Regex("(?i)([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}(:[0-9]{1,5})?").matches(host)) null else "https://" + host.lowercase() + s.substring(host.length)
        }
        fun own(name: String, url: String) = App(OWN + url, name, url, 0x8ab8ff)
    }
}

/* The menu (chosen by the user from drawings, 31 December 2026: "1 with calm and touch of 2"): the big card for YouTube stays, six
   apps beside it on glass that's hardly there until you point at it; pinch and pull sideways for the next six, which look in from
   the right. Above them the open windows in small. Sizes in a window's pixels, from the middle, y down. */
class Menu(halfW: Double) {
    /** A card: middle and half size; an app, or an open window. page: on which of the pages that slide it lies; -1: it stands still. */
    class Card(private val home: Double, val y: Double, val halfW: Double, val halfH: Double, val app: App?, val window: WebWindow?, val page: Int = -1) {
        var x = home; private set
        /** How much of it is to be seen: fainter where the next page looks in, gone further out and under the big card. */
        var show = 1.0; private set
        val hot = Spring(0.0, 0.18)
        fun away(px: Double, py: Double) = max(abs(px - x) - halfW, abs(py - y) - halfH)
        internal fun slide(at: Double) {
            x = home + (page - at) * PAGE; val left = GRID - (x - halfW); val right = x + halfW - LEFT
            show = if (left > 0) 1 - left / (CARD_W * .8) else if (right > 0) if (right < STEP) 1 - (1 - PEEK) * right / STEP else PEEK * (1 - (right - STEP) / (CARD_W * .6)) else 1.0
            show = show.coerceIn(0.0, 1.0)
        }
    }

    /** The sheet it's on. */
    val sheet = WebWindow(halfW, 2.0, 0).apply { shown.set(0.0); shown.to = 0.0 }
    val open get() = sheet.shown.to == 1.0
    private val big = Card(-LEFT + BIG_W / 2, TOP + HIGH_ALL / 2, BIG_W / 2, HIGH_ALL / 2, App.ALL[0], null)
    private fun lay(all: List<App>) = all.mapIndexed { i, a -> val n = i % SIX; Card(GRID + CARD_W / 2 + n % 3 * STEP, TOP + CARD_H / 2 + n / 3 * (CARD_H + GAP), CARD_W / 2, CARD_H / 2, a, null, i / SIX).also { it.slide(0.0) } }
    /** The big card first, then page after page. */
    var apps: List<Card> = listOf(big) + lay(App.ALL.drop(1)); private set
    /** How often each app was opened: after the gallery and the cinema those used most come first. (Only told at the start: while you use it nothing changes its place) */
    fun arrange(uses: Map<String, Int>) { val (first, rest) = App.ALL.drop(1).partition { it.id == App.GALLERY || it.id == App.CINEMA || it.id == App.DINOSAURS }; apps = listOf(big) + lay(first + rest.sortedByDescending { uses[it.id] ?: 0 }); turn(0, true) }
    var windows: List<Card> = emptyList(); private set
    /** The user's own websites, on pages of their own: the star beside the time goes there and back. */
    var sites: List<App> = emptyList(); set(v) { field = v; mine = lay(v.take(App.MOST)); if (own) turn(0, true) }
    private var mine: List<Card> = emptyList()
    var own = false; set(v) { if (field != v) { field = v; turn(0, true) } }
    val cards get() = if (own) mine else apps
    val star = Card(-262.0, PILL_Y, PILL_H, PILL_H, null, null)
    val phone = Card(-162.0, PILL_Y, PILL_H, PILL_H, null, null)
    val gear = Card(-62.0, PILL_Y, PILL_H, PILL_H, null, null)
    /** The cinema, and out of it. */
    val film get() = apps.first { it.app?.id == App.CINEMA }
    var hot: Card? = null

    // The pages
    val pages get() = ((if (own) mine.size else apps.size - 1) + SIX - 1) / SIX
    val slid = Spring(0.0, 0.34, 0.9); val page get() = slid.to.toInt()
    /** One for each page, below the cards. */
    val dots: List<Card> get() { if (pages != row.size) row = List(if (pages > 1) pages else 0) { Card(GRID + (LEFT - GRID) / 2 + (it - (pages - 1) / 2.0) * DOT, DOTS_Y, DOT / 2, 30.0, null, null) }; return row }
    private var row: List<Card> = emptyList()
    private var grabbed = 0.0; private var pulled = false; private var was = 0.0; private var wasAt = 0L; private var speed = 0.0
    fun turn(to: Int, atOnce: Boolean = false) { slid.to = to.coerceIn(0, max(pages - 1, 0)).toDouble(); if (atOnce) slid.set(slid.to); place() }
    fun grab(now: Long) { grabbed = slid.x; pulled = true; was = slid.x; wasAt = now; speed = 0.0 }
    /** Pulled so far from where it was taken (pixels). Past the ends it gives way, less and less. */
    fun pull(px: Double, now: Long) {
        val last = max(pages - 1, 0).toDouble(); var x = grabbed - px / PAGE
        x = if (x < 0) -soft(-x) else if (x > last) last + soft(x - last) else x
        val dt = now - wasAt; if (dt > 0) { val k = min(1.0, dt / 60.0); speed += ((x - was) / dt * 1000 - speed) * k; was = x; wasAt = now }
        slid.set(x)
    }
    private fun soft(x: Double) = x * .5 / (.5 + x) * .6
    /** Let go: to the page it was flying to, but never past the next one. */
    fun letGo() { if (!pulled) return; pulled = false; val x = slid.x; val from = Math.round(grabbed); slid.set(x, speed); turn(Math.round(x + speed * .22).coerceIn(from - 1, from + 1).toInt()) }
    private fun place() { for (c in cards) if (c.page >= 0) c.slide(slid.x) }

    fun show(all: List<WebWindow>) {
        own = false; turn(0, true)
        val w = all.filter { !it.closing }.sortedBy { it.id }; val n = w.size
        val wide = minOf(MINI, (2 * LEFT - (n - 1) * GAP) / max(n, 1)); val high = wide * WebWindow.H / WebWindow.W
        windows = w.mapIndexed { i, it -> Card((i - (n - 1) / 2.0) * (wide + GAP), TOP - 70 - high / 2, wide / 2, high / 2, null, it) }
    }

    /** The card there; a little beside one counts too. */
    fun find(x: Double, y: Double): Card? {
        var best: Card? = null; var far = GAP / 2 + 1
        fun look(c: Card) { val d = c.away(x, y); if (c.show > 0.3 && d < far) { far = d; best = c } }
        for (c in cards) look(c); if (own) look(big)
        for (c in windows) look(c); for (c in dots) look(c)
        look(star); look(phone); look(gear); return best
    }
    /** It only looks in from the side: a pinch there turns the page. */
    fun looksIn(c: Card) = c.page >= 0 && c.page != page
    /** Far enough beside it all to mean "away with it". */
    fun outside(x: Double, y: Double) = x < -LEFT - 60 || x > LEFT + 60 + (if (page < pages - 1) STEP else 0.0) || y < HIGH - 60 || y > LOW + 60

    private fun light(c: Card, dt: Long) { c.hot.to = if (c === hot && !(pulled && speed != 0.0 && abs(slid.x - grabbed) > .03)) 1.0 else 0.0; c.hot.step(dt) }
    fun step(dt: Long) {
        if (!pulled && slid.x != slid.to) { slid.step(dt); place() } else if (pulled) place()
        for (c in cards) light(c, dt); if (own) light(big, dt); for (c in windows) light(c, dt); for (c in dots) light(c, dt)
        light(star, dt); light(phone, dt); light(gear, dt); sheet.step(dt)
    }

    companion object {
        const val W = 378.0; const val GAP = 26.0; const val MINI = 304.0; const val LEFT = 2 * W + 1.5 * GAP      // (the settings stand on the same lines)
        const val SIX = 6; const val CARD_W = 314.0; const val CARD_H = 279.0; const val STEP = CARD_W + GAP; const val PAGE = 3 * STEP
        const val BIG_W = 2 * LEFT - PAGE; const val GRID = LEFT - PAGE + GAP; const val HIGH_ALL = 2 * CARD_H + GAP; const val TOP = -230.0
        private const val PEEK = 0.5; const val DOT = 58.0; const val DOTS_Y = TOP + HIGH_ALL + 40
        /** Where all of it begins and ends; and the time, below the cards. */
        const val HIGH = -480.0; const val PILL_Y = 486.0; const val PILL_W = 372.0; const val PILL_H = 48.0; const val LOW = 540.0
    }
}
