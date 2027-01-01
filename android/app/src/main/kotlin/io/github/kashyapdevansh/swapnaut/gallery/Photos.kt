package io.github.kashyapdevansh.swapnaut.gallery

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache
import android.util.Size
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.Asked
import io.github.kashyapdevansh.swapnaut.core.Shelf
import io.github.kashyapdevansh.swapnaut.core.Shot
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Finds the phone's photos and videos, and their pictures. Everything asked for on the main thread, looked up beside it.
 *  pretend: only what comes with the app, for tests over the cable. */
class Photos(private val context: Context, val pretend: Boolean) {
    private val main = Handler(Looper.getMainLooper()); private val finder = Executors.newSingleThreadExecutor(); private val painters = Executors.newFixedThreadPool(3)
    private val smalls = object : LruCache<String, Bitmap>(72 shl 20) { override fun sizeOf(k: String, b: Bitmap) = b.allocationByteCount }
    private val larges = object : LruCache<String, Bitmap>(48 shl 20) { override fun sizeOf(k: String, b: Bitmap) = b.allocationByteCount }
    private val asked = Asked(); private val failed = HashSet<String>(); private var round = 0
    private var strips: Array<Bitmap?> = arrayOfNulls(STRIP); @Volatile private var stripOf = ""; @Volatile private var over = false

    private fun later(on: ExecutorService, work: () -> Unit) { if (!on.isShutdown) on.execute { try { work() } catch (_: SecurityException) { } } }
    fun all(then: (List<Shot>) -> Unit) { if (finder.isShutdown) return; finder.execute { val l = try { if (pretend) own() else find(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false) + find(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true) } catch (_: SecurityException) { emptyList() }; main.post { if (!over) then(l) } } }

    private fun find(where: Uri, video: Boolean): List<Shot> {
        val want = listOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, BUCKET, MediaStore.MediaColumns.DATE_MODIFIED, TAKEN) + if (video) listOf(MediaStore.Video.VideoColumns.DURATION) else emptyList()
        val out = ArrayList<Shot>()
        val c = try { context.contentResolver.query(where, want.toTypedArray(), null, null, null) } catch (_: IllegalArgumentException) { null } ?: return out
        c.use { while (it.moveToNext()) { val id = it.getLong(0); val taken = it.number(4) / 1000
            out.add(Shot(id, ContentUris.withAppendedId(where, id).toString(), video, (it.getString(1) ?: "").substringBeforeLast('.'), it.getString(2) ?: "0", if (taken > 0) taken else it.number(3), if (video) it.number(5) else 0)) } }
        return out
    }
    private fun Cursor.number(i: Int) = if (isNull(i)) 0L else getLong(i)
    private fun own(): List<Shot> {
        fun at(id: Int) = "android.resource://${context.packageName}/$id"
        val films = listOf(R.raw.film_earth to R.string.film_earth, R.raw.film_storm to R.string.film_storm, R.raw.film_desert to R.string.film_desert).mapIndexed { i, (f, n) -> val u = at(f); Shot(i + 1L, u, true, context.getString(n), "Films", 900L - i, reader(u) { it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() } ?: 0) }
        val shots = listOf(R.drawable.hall_black_lamps, R.drawable.hall_red_lamps, R.drawable.hall_giant_lamps, R.drawable.hall_biggest_lamps, R.drawable.first_globe, R.drawable.hall_biggest_side_lamps, R.drawable.hall_red_near_lamps)
        return films + (0 until 24).map { Shot(100L + it, at(shots[it % shots.size]) + "#$it", false, "Hall $it", if (it % 3 == 0) "Halls" else "Camera", 800L - it) }
    }
    private fun <T> reader(uri: String, use: (MediaMetadataRetriever) -> T?): T? { val m = MediaMetadataRetriever(); return try { m.setDataSource(context, Uri.parse(uri)); use(m) } catch (_: RuntimeException) { null } finally { try { m.release() } catch (_: IOException) { } } }

    /** A small picture of it, if it's there already; else then() once it is. */
    fun small(s: Shot, then: () -> Unit) = get(smalls, s.uri, then) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !pretend) try { context.contentResolver.loadThumbnail(Uri.parse(s.uri), Size(480, 360), null) } catch (_: IOException) { null }
        else if (s.video) reader(s.uri) { it.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 360) } else picture(s, 480, 360)
    }
    /** As large as the window; of a video the picture at that time (ms). */
    fun large(s: Shot, at: Long, then: () -> Unit) = get(larges, if (s.video) "${s.uri}@$at" else s.uri, then) { if (s.video) reader(s.uri) { it.getScaledFrameAtTime((if (at > 0) at else minOf(s.long / 5, 60_000)) * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 1280, 720) } else picture(s, 1920, 1080) }
    private fun picture(s: Shot, w: Int, h: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, Uri.parse(s.uri.substringBefore('#')))) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val (a, b) = Shelf.fit(i.size.width.toDouble(), i.size.height.toDouble(), w.toDouble(), h.toDouble()); if (a < i.size.width) d.setTargetSize(maxOf(1, a.toInt()), maxOf(1, b.toInt())) }
    } catch (_: IOException) { null }

    private fun get(from: LruCache<String, Bitmap>, key: String, then: () -> Unit, make: () -> Bitmap?): Bitmap? {
        from.get(key)?.let { return it }; if (key in failed) return null
        // (asked for in every picture that needs it; what has scrolled away meanwhile isn't made any more)
        if (painters.isShutdown || !asked.ask(key, SystemClock.uptimeMillis())) return null; val mine = round
        later(painters) {
            val wanted = !over && asked.wanted(key, SystemClock.uptimeMillis())
            // (one that can't be read, or no longer may be, stays empty until the gallery looks again)
            val b = if (wanted) try { make() } catch (e: RuntimeException) { if (!over) Log.w("Swapnaut", "A picture can't be made: ${e.javaClass.simpleName}"); null } else null
            main.post { asked.done(key); if (over) return@post; if (mine == round) { if (b != null) from.put(key, b) else if (wanted) failed.add(key) }; then() }
        }
        return null
    }

    /** The gallery has looked again: forgets the pictures of what's no longer there, and what failed may be tried again. */
    fun keep(there: (uri: String) -> Boolean) { round++; failed.clear(); for (c in listOf(smalls, larges)) for (k in c.snapshot().keys) if (!there(k.substringBefore('@'))) c.remove(k) }

    /** Pictures from the whole video, to find a place by. */
    fun strip(s: Shot, then: () -> Unit) {
        forgetStrip(); stripOf = s.uri; if (s.long <= 0) return
        later(finder) { reader(s.uri) { m -> for (i in 0 until STRIP) { if (stripOf != s.uri || over) break; val b = m.getScaledFrameAtTime((s.long * (i + .5) / STRIP * 1000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 210, 118); main.post { if (stripOf == s.uri) { strips[i] = b; then() } } } } }
    }
    fun piece(i: Int) = strips[i]
    fun forgetStrip() { stripOf = ""; strips = arrayOfNulls(STRIP) }
    fun close() { over = true; stripOf = ""; finder.shutdownNow(); painters.shutdownNow() }

    companion object { const val STRIP = 8; private const val BUCKET = "bucket_display_name"; private const val TAKEN = "datetaken" }
}
