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

/* The menu (chosen by the user from drawings, 29 December 2026; asked for again on the 31st, "as it was before but keep the
   sliding"): a big card for YouTube, a slim one for every other app, and below them the time with round buttons beside it. What
   doesn't fit lies on the next page: pinch and pull sideways. Above them the open windows in small. Sizes in a window's pixels,
   from the middle, y down. */
class Menu(halfW: Double) {
    /** A card: middle and half size; an app, or an open window. page: on which of the pages that slide it lies; -1: it stands still. */
    class Card(private val home: Double, val y: Double, val halfW: Double, val halfH: Double, val app: App?, val window: WebWindow?, val page: Int = -1) {
        var x = home; private set
        /** How much of it is to be seen: fainter where the next page looks in, gone further out and under the big card. */
        var show = 1.0; private set
        val hot = Spring(0.0, 0.18)
        fun away(px: Double, py: Double) = max(abs(px - x) - halfW, abs(py - y) - halfH)
        internal fun slide(at: Double) { x = home + (page - at) * PAGE; show = (1 - (abs(x) + halfW - LEFT) / (W * .8)).coerceIn(0.0, 1.0) }
    }

    /** The sheet it's on. */
    val sheet = WebWindow(halfW, 2.0, 0).apply { shown.set(0.0); shown.to = 0.0 }
    val open get() = sheet.shown.to == 1.0
    private val big = Card(at(0) + (W + GAP) / 2, TOP + H + GAP / 2, W + GAP / 2, H + GAP / 2, App.ALL[0], null, 0)
    /** In four columns, page after page; first: how many places the big card takes from the first page. */
    private fun lay(all: List<App>, first: Int) = all.mapIndexed { i, a ->
        val n = if (first == 0) i else if (i < 4) i / 2 * 4 + 2 + i % 2 else i + first; val k = n % PLACES
        Card(at(k % 4), TOP + H / 2 + k / 4 * (H + GAP), W / 2, H / 2, a, null, n / PLACES).also { it.slide(0.0) }
    }
    /** The big card first, then page after page. (The cinema has its own button beside the time) */
    var apps: List<Card> = listOf(big) + lay(App.ALL.drop(1).filter { it.id != App.CINEMA }, 4); private set
    /** How often each app was opened: after the gallery and the dinosaurs those used most come first. (Only told at the start: while you use it nothing changes its place) */
    fun arrange(uses: Map<String, Int>) { val (first, rest) = App.ALL.drop(1).filter { it.id != App.CINEMA }.partition { it.id == App.GALLERY || it.id == App.DINOSAURS }; apps = listOf(big) + lay(first + rest.sortedByDescending { uses[it.id] ?: 0 }, 4); turn(0, true) }
    var windows: List<Card> = emptyList(); private set
    /** The user's own websites, on pages of their own: the star beside the time goes there and back. */
    var sites: List<App> = emptyList(); set(v) { field = v; mine = lay(v.take(App.MOST), 0); if (own) turn(0, true) }
    private var mine: List<Card> = emptyList()
    var own = false; set(v) { if (field != v) { field = v; turn(0, true) } }
    val cards get() = if (own) mine else apps
    val star = Card(-(PILL_W + GAP + PILL_H), PILL_Y, PILL_H, PILL_H, null, null)
    /** Beside the time: to the settings. */
    val gear = Card(PILL_W + GAP + PILL_H, PILL_Y, PILL_H, PILL_H, null, null)
    /** Beside that: to call somebody. */
    val phone = Card(PILL_W + 2 * GAP + 2 * PILL_H + 130, PILL_Y, 130.0, PILL_H, null, null)
    /** Left of the star: the cinema, and out of it. */
    val film = Card(-(PILL_W + 2 * GAP + 2 * PILL_H + 130), PILL_Y, 130.0, PILL_H, null, null)
    var hot: Card? = null

    // The pages
    val pages get() = (cards.lastOrNull()?.page ?: 0) + 1
    val slid = Spring(0.0, 0.34, 0.9); val page get() = slid.to.toInt()
    /** One for each page, below the cards. */
    val dots: List<Card> get() { if (pages != row.size) row = List(if (pages > 1) pages else 0) { Card((it - (pages - 1) / 2.0) * DOT, DOTS_Y, DOT / 2, 30.0, null, null) }; return row }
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
        for (c in cards) look(c)
        for (c in windows) look(c); for (c in dots) look(c)
        look(star); look(phone); look(film); look(gear); return best
    }
    /** Far enough beside it all to mean "away with it". */
    fun outside(x: Double, y: Double) = x < -LEFT - 60 || x > LEFT + 60 || y < HIGH - 60 || y > LOW + 60

    private fun light(c: Card, dt: Long) { c.hot.to = if (c === hot && !(pulled && speed != 0.0 && abs(slid.x - grabbed) > .03)) 1.0 else 0.0; c.hot.step(dt) }
    fun step(dt: Long) {
        if (!pulled && slid.x != slid.to) { slid.step(dt); place() } else if (pulled) place()
        for (c in cards) light(c, dt); for (c in windows) light(c, dt); for (c in dots) light(c, dt)
        light(star, dt); light(phone, dt); light(film, dt); light(gear, dt); sheet.step(dt)
    }

    companion object {
        const val W = 378.0; const val H = 150.0; const val GAP = 26.0; const val TOP = -290.0; const val MINI = 304.0; const val LEFT = 2 * W + 1.5 * GAP
        /** So many slim cards fill a page; so far is it to the next. */
        const val PLACES = 20; const val PAGE = 4 * (W + GAP); const val DOT = 58.0; const val DOTS_Y = 724.0
        /** Where all of it begins and ends; and the time, below the cards. */
        const val HIGH = -540.0; const val LOW = 760.0; const val PILL_Y = 638.0; const val PILL_W = 240.0; const val PILL_H = 46.0
        private fun at(column: Int) = -LEFT + W / 2 + column * (W + GAP)
    }
}
