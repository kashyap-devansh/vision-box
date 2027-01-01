package io.github.kashyapdevansh.swapnaut

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract.CommonDataKinds
import android.util.Log
import android.util.LruCache
import io.github.kashyapdevansh.swapnaut.core.Person
import io.github.kashyapdevansh.swapnaut.core.Phone
import io.github.kashyapdevansh.swapnaut.core.Recent
import java.io.IOException
import java.util.concurrent.Executors

/** Who can be called: from the phone's contacts and its list of calls. Read when it's needed, only kept in memory while the room is open, nothing of it logged. all, recents: not on the main thread. */
class People(context: Context) {
    private val app = context.applicationContext
    private fun may(p: String) = app.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    fun all(): List<Person> {
        if (!may(Manifest.permission.READ_CONTACTS)) return emptyList()
        val out = ArrayList<Person>(); val known = HashMap<String, ArrayList<String>>()
        try {
            app.contentResolver.query(CommonDataKinds.Phone.CONTENT_URI, arrayOf(CommonDataKinds.Phone.DISPLAY_NAME, CommonDataKinds.Phone.NUMBER, CommonDataKinds.Phone.STARRED, CommonDataKinds.Phone.PHOTO_URI), null, null, null)?.use { c ->
                while (c.moveToNext()) { val name = c.getString(0) ?: continue; val number = c.getString(1) ?: continue; val had = known.getOrPut(name) { ArrayList() }; if (had.none { Phone.same(it, number) }) { had.add(number); out.add(Person(name, number, c.getInt(2) == 1, c.getString(3))) } }
            }
        } catch (e: RuntimeException) { Log.w("Swapnaut", "people (${e.javaClass.simpleName})") }
        return out
    }
    fun recents(): List<Recent> {
        if (!may(Manifest.permission.READ_CALL_LOG)) return emptyList()
        val out = ArrayList<Recent>()
        try {
            val how = Bundle().apply { putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(CallLog.Calls.DATE)); putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING); putInt(ContentResolver.QUERY_ARG_LIMIT, MANY) }
            app.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE), how, null)?.use { c ->
                while (c.moveToNext() && out.size < MANY) {
                    val number = c.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                    out.add(Recent(number, c.getString(1)?.takeIf { it.isNotBlank() }, when (c.getInt(2)) { CallLog.Calls.OUTGOING_TYPE -> Recent.Kind.OUT; CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> Recent.Kind.IN; else -> Recent.Kind.MISSED }, c.getLong(3)))
                }
            }
        } catch (e: RuntimeException) { Log.w("Swapnaut", "recents (${e.javaClass.simpleName})") }
        return out
    }
    private val photos = LruCache<String, Bitmap>(40); private val asked = HashSet<String>(); private val reader = Executors.newSingleThreadExecutor()
    /** Off the main thread. */
    fun later(what: () -> Unit) { if (!reader.isShutdown) reader.execute(what) }
    /** The picture, if it's read already; else it's read now, and `came` says when it's there. From the drawing thread. */
    fun photo(of: String, came: () -> Unit): Bitmap? {
        photos.get(of)?.let { return it }
        if (synchronized(asked) { asked.add(of) }) later {
            val b = try { app.contentResolver.openInputStream(Uri.parse(of))?.use { it.readBytes() }?.let { all ->
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(all, 0, all.size, o)
                BitmapFactory.decodeByteArray(all, 0, all.size, BitmapFactory.Options().apply { inSampleSize = maxOf(1, Integer.highestOneBit(maxOf(1, minOf(o.outWidth, o.outHeight) / 300))) }) } }
                catch (_: IOException) { null } catch (_: RuntimeException) { null }
            // (one that can't be read isn't asked for again; one that had to make room is)
            if (b != null) { photos.put(of, b); synchronized(asked) { asked.remove(of) }; came() }
        }
        return null
    }
    fun end() { reader.shutdownNow(); photos.evictAll() }
    private companion object { const val MANY = 60 }
}
