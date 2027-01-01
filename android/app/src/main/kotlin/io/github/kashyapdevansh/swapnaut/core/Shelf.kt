package io.github.kashyapdevansh.swapnaut.core

/** A photo or a video on the phone. at: when it was made (s); long: how long it plays (ms). */
class Shot(val id: Long, val uri: String, val video: Boolean, val name: String, val album: String, val at: Long, val long: Long = 0)
/** An album, or all videos (video: that one). The newest first. */
class Album(val name: String, val shots: List<Shot>, val videos: Boolean = false)

/* What's in the gallery, in the order it's shown: all videos first, then the albums, the one used last on top. And where a video
   goes on (the user's choice of 31 December 2026: drawing 3, like a film service; its controls: drawing C, a strip of pictures). */
class Shelf(all: List<Shot>, videos: String, val seen: List<Seen> = emptyList()) {
    /** A video that was begun: where it stopped (ms). The latest first. */
    data class Seen(val id: Long, val at: Long)
    private val sorted = all.sortedByDescending { it.at }
    private val films = sorted.filter { it.video }
    val rows: List<Album> = (if (films.isEmpty()) emptyList() else listOf(Album(videos, films, true))) + sorted.groupBy { it.album }.map { (n, s) -> Album(n, s) }.sortedByDescending { it.shots[0].at }
    /** On top: the video to go on with; else the newest one. */
    val first: Shot? = seen.firstNotNullOfOrNull { s -> films.find { it.id == s.id && goesOn(s.at, it.long) } } ?: films.firstOrNull()
    /** This album, as it is now; null: it's gone. */
    fun same(a: Album) = rows.find { it.name == a.name && it.videos == a.videos }
    fun has(uri: String) = sorted.any { it.uri == uri }
    fun stopped(s: Shot): Long = seen.find { it.id == s.id }?.at?.takeIf { goesOn(it, s.long) } ?: 0

    companion object {
        const val KEPT = 60
        /** Where this one is in it now; null: no longer. */
        fun place(a: Album, s: Shot) = a.shots.indexOfFirst { it.uri == s.uri }.takeIf { it >= 0 }
        /** Hardly begun, or as good as over: then it starts from the beginning. */
        fun goesOn(at: Long, long: Long) = at >= 10_000 && at < long - maxOf(5_000, minOf(long / 20, 180_000))
        /** Remembered: this one first, the oldest forgotten. */
        fun keep(seen: List<Seen>, id: Long, at: Long) = (listOf(Seen(id, at)) + seen.filter { it.id != id }).take(KEPT)
        fun time(ms: Long): String { val s = ms.coerceAtLeast(0) / 1000; val m = s / 60 % 60; val h = s / 3600; val x = (s % 60).toString().padStart(2, '0'); return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$x" else "$m:$x" }
        /** Whole in a frame, as large as it fits: width and height. */
        fun fit(w: Double, h: Double, inW: Double, inH: Double): Pair<Double, Double> { if (w <= 0 || h <= 0) return inW to inH; val k = minOf(inW / w, inH / h); return w * k to h * k }
        val SPEEDS = floatArrayOf(1f, 1.25f, 1.5f, 2f, 0.5f)
    }
}
