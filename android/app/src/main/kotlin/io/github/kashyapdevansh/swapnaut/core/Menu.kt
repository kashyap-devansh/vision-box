package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.max

/** Something to open. color: its light, as 0xRRGGBB. */
class App(val id: String, val name: String, val url: String, val color: Int) {
    companion object {
        /** The first one gets the big card. */
        val ALL = listOf(
            App("youtube", "YouTube", "https://m.youtube.com/", 0xff8a5a),
            App("browser", "Browser", "https://www.google.com/", 0x5ab0ff),
            App("spotify", "Spotify", "https://open.spotify.com/embed/playlist/37i9dQZF1DXcBWIGoYBM5M", 0x1ed760),
            App("music", "YouTube Music", "https://music.youtube.com/", 0xff5a5a),
            App("cricinfo", "Cricinfo", "https://www.espncricinfo.com/", 0x3ba7e8),
            App("wikipedia", "Wikipedia", "https://en.m.wikipedia.org/wiki/Main_Page", 0xe8e8ee),
            App("maps", "Maps", "https://www.openstreetmap.org/", 0x8fd17f),
            App("imdb", "IMDb", "https://m.imdb.com/", 0xf5c518),
            App("amazon", "Amazon", "https://www.amazon.in/", 0xff9d2e),
            App("flipkart", "Flipkart", "https://www.flipkart.com/", 0xffd53b),
            App("ndtv", "NDTV", "https://www.ndtv.com/", 0xff5a5a),
            App("desmos", "Desmos", "https://www.desmos.com/calculator", 0x5fc98a),
            App("excalidraw", "Excalidraw", "https://excalidraw.com/", 0x8f8bff),
            App("photopea", "Photopea", "https://www.photopea.com/", 0x1fcdb8),
            App("whatsapp", "WhatsApp", "https://web.whatsapp.com/", 0x25d366),
            App("instagram", "Instagram", "https://www.instagram.com/", 0xff5f8f),
            App("movies", "Free Movies", "https://archive.org/details/feature_films", 0xd6d9e6),
        )
        const val YOUTUBE = "youtube"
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

/* The menu (chosen by the user from drawings, 29 December 2026): a big card for YouTube, a card for every other app, the open
   windows in small above them. Sizes in a window's pixels, from the middle, y down. */
class Menu(halfW: Double) {
    /** A card: middle and half size; an app, or an open window. */
    class Card(val x: Double, val y: Double, val halfW: Double, val halfH: Double, val app: App?, val window: WebWindow?) {
        val hot = Spring(0.0, 0.18)
        fun away(px: Double, py: Double) = max(abs(px - x) - halfW, abs(py - y) - halfH)
    }

    /** The sheet it's on. */
    val sheet = WebWindow(halfW, 2.0, 0).apply { shown.set(0.0); shown.to = 0.0 }
    val open get() = sheet.shown.to == 1.0
    val apps: List<Card> = App.ALL.mapIndexed { i, a ->
        if (i == 0) Card(at(0) + (W + GAP) / 2, TOP + H + GAP / 2, W + GAP / 2, H + GAP / 2, a, null)
        else { val n = if (i <= 4) (i - 1) / 2 * 4 + 2 + (i - 1) % 2 else i + 3; Card(at(n % 4), TOP + H / 2 + n / 4 * (H + GAP), W / 2, H / 2, a, null) }
    }
    var windows: List<Card> = emptyList(); private set
    /** The user's own websites, on a page of their own: the star beside the time goes there and back. */
    var sites: List<App> = emptyList(); set(v) { field = v; mine = v.take(App.MOST).mapIndexed { i, a -> Card(at(i % 4), TOP + H / 2 + i / 4 * (H + GAP), W / 2, H / 2, a, null) } }
    private var mine: List<Card> = emptyList()
    var own = false
    val cards get() = if (own) mine else apps
    val star = Card(-(PILL_W + GAP + PILL_H), PILL_Y, PILL_H, PILL_H, null, null)
    /** Beside the time: to the settings. */
    val gear = Card(PILL_W + GAP + PILL_H, PILL_Y, PILL_H, PILL_H, null, null)
    /** Beside that: to call somebody. */
    val phone = Card(PILL_W + 2 * GAP + 2 * PILL_H + 130, PILL_Y, 130.0, PILL_H, null, null)
    /** Left of the star: the cinema, and out of it. */
    val film = Card(-(PILL_W + 2 * GAP + 2 * PILL_H + 130), PILL_Y, 130.0, PILL_H, null, null)
    var hot: Card? = null

    fun show(all: List<WebWindow>) {
        own = false
        val w = all.filter { !it.closing }.sortedBy { it.id }; val n = w.size
        val wide = minOf(MINI, (4 * W + 3 * GAP - (n - 1) * GAP) / max(n, 1)); val high = wide * WebWindow.H / WebWindow.W
        windows = w.mapIndexed { i, it -> Card((i - (n - 1) / 2.0) * (wide + GAP), TOP - 70 - high / 2, wide / 2, high / 2, null, it) }
    }

    /** The card there; a little beside one counts too. */
    fun find(x: Double, y: Double): Card? {
        var best: Card? = null; var far = GAP / 2 + 1
        for (c in cards) { val d = c.away(x, y); if (d < far) { far = d; best = c } }
        for (c in windows) { val d = c.away(x, y); if (d < far) { far = d; best = c } }
        if (gear.away(x, y) < far) best = gear else if (phone.away(x, y) < far) best = phone else if (film.away(x, y) < far) best = film else if (star.away(x, y) < far) best = star
        return best
    }
    /** Far enough beside it all to mean "away with it". */
    fun outside(x: Double, y: Double) = abs(x) > LEFT + 60 || y < HIGH - 60 || y > LOW + 60

    fun step(dt: Long) {
        star.hot.to = if (star === hot) 1.0 else 0.0; star.hot.step(dt)
        for (c in cards) { c.hot.to = if (c === hot) 1.0 else 0.0; c.hot.step(dt) }
        for (c in windows) { c.hot.to = if (c === hot) 1.0 else 0.0; c.hot.step(dt) }
        gear.hot.to = if (gear === hot) 1.0 else 0.0; gear.hot.step(dt)
        film.hot.to = if (film === hot) 1.0 else 0.0; film.hot.step(dt)
        phone.hot.to = if (phone === hot) 1.0 else 0.0; phone.hot.step(dt)
        sheet.step(dt)
    }

    companion object {
        const val W = 378.0; const val H = 150.0; const val GAP = 26.0; const val TOP = -290.0; const val MINI = 304.0
        const val LEFT = 2 * W + 1.5 * GAP
        /** Where all of it begins and ends; and the time, below the cards. */
        const val HIGH = -540.0; const val LOW = 690.0; const val PILL_Y = 638.0; const val PILL_W = 240.0; const val PILL_H = 46.0
        private fun at(column: Int) = -LEFT + W / 2 + column * (W + GAP)
    }
}
