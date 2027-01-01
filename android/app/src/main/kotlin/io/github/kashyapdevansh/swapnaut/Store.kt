package io.github.kashyapdevansh.swapnaut

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import io.github.kashyapdevansh.swapnaut.core.App
import io.github.kashyapdevansh.swapnaut.core.Booth
import io.github.kashyapdevansh.swapnaut.core.Choice
import io.github.kashyapdevansh.swapnaut.core.Cinema
import io.github.kashyapdevansh.swapnaut.core.Cut
import io.github.kashyapdevansh.swapnaut.core.Desk
import io.github.kashyapdevansh.swapnaut.core.Keyboard
import io.github.kashyapdevansh.swapnaut.core.Lens
import io.github.kashyapdevansh.swapnaut.core.Panel
import io.github.kashyapdevansh.swapnaut.core.Hall
import io.github.kashyapdevansh.swapnaut.core.Seat
import io.github.kashyapdevansh.swapnaut.core.Settings
import io.github.kashyapdevansh.swapnaut.core.Shelf
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** What's kept until the next time, on this phone only: which windows were open and where, and the last video. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("room", Context.MODE_PRIVATE)
    private val file = File(context.filesDir, "last.webp")

    /** Three times: how to open the menu. */
    fun hint(): Boolean { val n = prefs.getInt("hints", 0); if (n >= 3) return false; prefs.edit().putInt("hints", n + 1).apply(); return true }

    /** The first minute was seen to its end. */
    var welcomed: Boolean
        get() = prefs.getBoolean("welcomed", false)
        set(v) { prefs.edit().putBoolean("welcomed", v).apply() }

    /** The safety page was read. */
    var safe: Boolean
        get() = prefs.getBoolean("safe", false)
        set(v) { prefs.edit().putBoolean("safe", v).apply() }

    /** The question about phone calls was asked. */
    var askedCalls: Boolean
        get() = prefs.getBoolean("asked calls", false)
        set(v) { prefs.edit().putBoolean("asked calls", v).apply() }

    var askedOver: Boolean
        get() = prefs.getBoolean("asked over", false)
        set(v) { prefs.edit().putBoolean("asked over", v).apply() }
    var askedWalks: Boolean
        get() = prefs.getBoolean("asked walks", false)
        set(v) { prefs.edit().putBoolean("asked walks", v).apply() }
    var toldWalks: Boolean
        get() = prefs.getBoolean("told walks", false)
        set(v) { prefs.edit().putBoolean("told walks", v).apply() }
    var askedHush: Boolean
        get() = prefs.getBoolean("asked hush", false)
        set(v) { prefs.edit().putBoolean("asked hush", v).apply() }

    // (in a file of their own: a test version kept a number called "sounds" in the other one)
    private val chosen = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var settings: Settings
        get() { var s = Settings(light = chosen.getFloat("light", 1f).toDouble().coerceIn(Panel.DARKEST, 1.0), lamps = chosen.getFloat("lamps", Cinema.GLOW.toFloat()).toDouble().coerceIn(0.0, 1.0), spill = chosen.getFloat("spill", 1f).toDouble().coerceIn(0.0, Booth.MOST_SPILL), seat = chosen.getInt("seat", Seat.USUAL).coerceIn(0, Seat.COUNT - 1), hall = chosen.getInt("hall", 0).coerceIn(Hall.ALL.indices)); for (c in Choice.entries) s = s.with(c, chosen.getInt("pick " + c.name, c.usual)); return s }
        set(s) { val e = chosen.edit().putFloat("light", s.light.toFloat()).putFloat("lamps", s.lamps.toFloat()).putFloat("spill", s.spill.toFloat()).putInt("seat", s.seat).putInt("hall", s.hall); for (c in Choice.entries) e.putInt("pick " + c.name, s[c]); e.apply() }

    /** The user's VR box, once it was fitted. (A fit made with another box's numbers says nothing about this one) */
    var lens: Lens?
        get() = if (prefs.getString("box", null) == BOX) Lens.MONSTER.with(prefs.getFloat("apart", 0f).toDouble(), prefs.getFloat("tilt", 0f).toDouble(), prefs.getFloat("bend", 1f).toDouble()) else null
        set(l) { if (l != null) prefs.edit().putString("box", BOX).putFloat("apart", l.apart.toFloat()).putFloat("tilt", l.tilt.toFloat()).putFloat("bend", l.bend.toFloat()).apply() }

    /** Where the user put the keyboard: in the box one place, in the hand another. */
    fun keys(vr: Boolean): Keyboard.Place? { val k = if (vr) "keys box" else "keys hand"; return if (prefs.contains(k)) prefs.getString(k, "")!!.split(' ').mapNotNull { it.toDoubleOrNull() }.takeIf { it.size == 3 }?.let { Keyboard.Place(it[0], it[1], it[2]) } else null }
    fun keys(vr: Boolean, p: Keyboard.Place?) { val k = if (vr) "keys box" else "keys hand"; prefs.edit().apply { if (p == null) remove(k) else putString(k, "${p.aside} ${p.low} ${p.far}") }.apply() }

    /** The last video's address, if it was one. */
    val video: String? get() = prefs.getString("video", null)
    val title: String get() = prefs.getString("title", null) ?: ""
    /** (upside down: see RoomRenderer.Layer.still) */
    @Volatile var still: Bitmap? = null
        get() = field ?: (if (file.exists()) BitmapFactory.decodeFile(file.path) else null)?.also { field = it }
        set(b) {
            field = b; if (b == null) return
            writer.execute {
                @Suppress("DEPRECATION") val kind = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
                // (a newer one came meanwhile, or it was all forgotten)
                if (field === b) whole(file) { b.compress(kind, 85, it) }
            }
        }

    /** The websites the user keeps in the menu, and those shown as on a computer. */
    var sites: List<App>
        get() = try { val a = JSONArray(prefs.getString("sites", null) ?: "[]"); List(a.length()) { val o = a.getJSONObject(it); App.own(o.getString("name"), o.getString("url")) }.filter { it.url.startsWith("https://") } } catch (_: JSONException) { emptyList() }
        set(all) {
            prefs.edit().putString("sites", JSONArray().apply { for (s in all) put(JSONObject().put("name", s.name).put("url", s.url)) }.toString()).apply()
            val used = all.map { sign(it.url).name }.toSet(); known.keys.retainAll(all.map { it.url }.toSet()); writer.execute { signs.listFiles()?.forEach { if (it.name !in used) it.delete() } }
        }
    private val signs = File(context.filesDir, "signs"); private val known = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()
    private fun sign(url: String) = File(signs, Integer.toHexString(url.hashCode()) + ".png")
    fun signOf(url: String): Bitmap? = known[url] ?: sign(url).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.also { known[url] = it }
    fun setSign(url: String, b: Bitmap) { known[url] = b; writer.execute { signs.mkdirs(); if (known[url] === b) whole(sign(url)) { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    // (kept before 0.12.2: then the ones that came later aren't in it yet)
    private fun desktops() = prefs.getStringSet("desktop", DESKTOP).orEmpty() + if (prefs.getBoolean("desktop2", false)) emptySet() else LATER
    fun desktop(host: String) = desktops().contains(host)
    fun desktop(host: String, on: Boolean) { val was = desktops(); prefs.edit().putStringSet("desktop", if (on) was + host else was - host).putBoolean("desktop2", true).apply() }

    /** Where the user's own videos stopped, and how often each app was opened: numbers only. */
    var seen: List<Shelf.Seen>
        get() = pairs("seen").mapNotNull { (a, b) -> Shelf.Seen(a.toLongOrNull() ?: return@mapNotNull null, b) }
        set(all) { prefs.edit().putString("seen", all.joinToString(",") { "${it.id}:${it.at}" }).apply() }
    val uses: Map<String, Int> get() = pairs("uses").associate { (a, b) -> a to b.toInt() }
    fun used(app: String) { val u = uses; prefs.edit().putString("uses", (u + (app to (u[app] ?: 0) + 1)).entries.joinToString(",") { "${it.key}:${it.value}" }).apply() }
    private fun pairs(key: String) = (prefs.getString(key, null) ?: "").split(',').mapNotNull { p -> p.substringBeforeLast(':', "").takeIf { it.isNotEmpty() }?.let { a -> p.substringAfterLast(':').toLongOrNull()?.let { a to it } } }
    fun cut(id: Long): Cut? = Cut.of(prefs.getString("cut $id", null))
    fun cut(id: Long, c: Cut) { prefs.edit().putString("cut $id", c.toString()).apply() }
    fun words(id: Long): String? = prefs.getString("words $id", null)
    fun words(id: Long, file: String) { prefs.edit().putString("words $id", file).apply() }

    /** The websites' part of it all is gone: the last video and what was open. */
    fun forget() { prefs.edit().remove("video").remove("title").remove("windows").apply(); still = null; writer.execute { file.delete() } }

    fun keep(url: String, title: String) {
        val video = url.contains("youtube.com/watch") || url.contains("youtube.com/shorts/")
        prefs.edit().putString("video", if (video) url else null).putString("title", title.removeSuffix(" - YouTube")).apply()
    }

    fun windows(all: List<Triple<String, String?, Desk.Place>>) {
        val a = JSONArray()
        for ((url, app, p) in all) a.put(JSONObject().put("url", url).put("app", app ?: JSONObject.NULL).put("far", p.far).put("size", p.size).put("follow", p.follow).put("yaw", p.yaw).put("pitch", p.pitch).put("back", p.back))
        prefs.edit().putString("windows", a.toString()).apply()
    }
    fun windows(): List<Triple<String, String?, Desk.Place>> = try {
        val a = JSONArray(prefs.getString("windows", null) ?: "[]")
        List(a.length()) { val o = a.getJSONObject(it); Triple(o.getString("url"), if (o.isNull("app")) null else o.getString("app"), Desk.Place(0, o.getDouble("far"), o.getDouble("size"), o.optBoolean("follow"), o.optDouble("yaw").takeIf { it.isFinite() }, o.optDouble("pitch", 0.0), o.optDouble("back", 1.0))) }
            .filter { (url, app) -> (url.startsWith("https://") || app == App.GALLERY) && (app == null || app.startsWith(App.OWN) || App.ALL.any { it.id == app }) }
    } catch (_: JSONException) { emptyList() }

    private companion object {
        /** One for all rooms, so that what's written and deleted stays in order from one to the next. It knows no room. */
        private val writer = Executors.newSingleThreadExecutor { Thread(it, "store").apply { isDaemon = true } }
        /** All of it or nothing: a picture half written would be all there is the next time. */
        private fun whole(to: File, write: (java.io.OutputStream) -> Unit) { val part = File(to.path + ".part"); try { part.outputStream().use(write); if (!part.renameTo(to)) part.delete() } catch (_: IOException) { part.delete() } }
 const val BOX = "MonsterVR"; val DESKTOP = setOf("web.whatsapp.com", "photopea.com")      // these want a big screen
        /** Their pages for phones look lost in a wide window, and only want you to open their app. */
        val LATER = setOf("instagram.com", "amazon.in", "flipkart.com") }
}
