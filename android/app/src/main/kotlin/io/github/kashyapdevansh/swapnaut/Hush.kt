package io.github.kashyapdevansh.swapnaut

import android.app.AlarmManager
import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.service.notification.Condition
import android.service.notification.ZenPolicy
import android.util.Log

/* The phone's own banner for a call lies over the room, in the middle of the picture. Android lets nobody take away another
   app's banner, but the user may allow an app a "do not disturb" rule of its own: ours holds back calls, while the room is
   on the screen and no longer. Nobody may miss a call because of it: it's lifted when the room is left, when the app starts,
   when it fails, and every ten minutes somebody looks whether the room is still there. */
class Hush(context: Context) {
    private val app = context.applicationContext; private val notes = app.getSystemService(NotificationManager::class.java)
    private val prefs = app.getSharedPreferences("hush", Context.MODE_PRIVATE)
    var active = false; private set
    /** The phone wasn't silent when we began. */
    var rings = false; private set
    val allowed get() = POSSIBLE && notes.isNotificationPolicyAccessGranted

    // (commit: it must be written before the rule is on, or nobody would know of it after a failure)
    @android.annotation.SuppressLint("ApplySharedPref")
    fun on() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !allowed) return
        if (!active) rings = app.getSystemService(AudioManager::class.java).ringerMode == AudioManager.RINGER_MODE_NORMAL
        try {
            val id = prefs.getString(RULE, null)?.takeIf { notes.getAutomaticZenRule(it) != null } ?: notes.addAutomaticZenRule(rule())?.also { prefs.edit().putString(RULE, it).apply() } ?: return
            // (switched off by the user in the phone's settings: then it stays off)
            if (notes.getAutomaticZenRule(id)?.isEnabled != true) return
            if (!prefs.edit().putBoolean(ON, true).commit()) return Unit.also { Log.w("Swapnaut", "hush: can't be written down, so not switched on") }
            notes.setAutomaticZenRuleState(id, Condition(WHEN, app.getString(R.string.set_hush), Condition.STATE_TRUE)); active = true; there = true
            app.getSystemService(AlarmManager::class.java).set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + LOOK, look())
        } catch (e: RuntimeException) { Log.w("Swapnaut", "hush", e) }
    }
    /** Somebody the phone lets through all the same (on ColorOS the user's favourites: it goes by its own rules, not by ours). */
    fun passes(number: String) = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && try { notes.matchesCallFilter(Uri.fromParts("tel", number, null)) } catch (e: RuntimeException) { Log.w("Swapnaut", "hush: who (${e.javaClass.simpleName})"); false }
    fun off() {
        there = false; if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !active && !prefs.getBoolean(ON, false)) return
        active = false; app.getSystemService(AlarmManager::class.java).cancel(look())
        try { prefs.getString(RULE, null)?.let { notes.setAutomaticZenRuleState(it, Condition(WHEN, app.getString(R.string.set_hush), Condition.STATE_FALSE)) }; prefs.edit().putBoolean(ON, false).apply() } catch (e: RuntimeException) { Log.w("Swapnaut", "hush", e) }
    }
    private fun look() = PendingIntent.getBroadcast(app, 0, Intent(app, Look::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun rule() = AutomaticZenRule(app.getString(R.string.app_name), null, ComponentName(app, MainActivity::class.java), WHEN,
        // Only calls, and no banners: messages, alarms, reminders and music sound as always
        ZenPolicy.Builder().allowAllSounds().allowCalls(ZenPolicy.PEOPLE_TYPE_NONE).allowRepeatCallers(false).showPeeking(false).showFullScreenIntent(false).build(),
        NotificationManager.INTERRUPTION_FILTER_PRIORITY, true)

    /** Is the room still there? If the app was ended in between, this starts it anew, and then it isn't. */
    class Look : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { val h = Hush(c); if (there) h.on() else h.off() } }

    companion object {
        private const val RULE = "rule"; private const val ON = "on"; private const val LOOK = 600_000L; private val WHEN: Uri = Uri.parse("condition://io.github.kashyapdevansh.swapnaut/room")
        val POSSIBLE = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        @Volatile private var there = false
    }
}
