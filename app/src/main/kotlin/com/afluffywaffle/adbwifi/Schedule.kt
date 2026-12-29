package com.afluffywaffle.adbwifi

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.provider.Settings
import android.util.Log
import java.time.ZonedDateTime

/**
 * Turns wireless debugging (and keeping Wi-Fi on during sleep) off at set times and back on
 * afterwards. It acts only when an off time starts or ends, so anything done by hand in
 * between lasts until the next change.
 */
object Schedule {
    private const val TAG = "AdbWifi"
    private const val ADB_WIFI = "adb_wifi_enabled"

    private const val PREF_ACTIVE = "schedule_active"
    private const val PREF_TIMES = "schedule_times_" // + template id
    private const val PREF_APPLIED_OFF = "schedule_applied_off"
    private const val PREF_DUE = "schedule_due"
    private const val PREF_WAITING_FOR_WIFI = "schedule_waiting_for_wifi"

    const val ACTION_CHANGE = "schedule_change"
    const val ACTION_WIFI = "schedule_wifi"

    private const val EVERY_DAY = 0b1111111
    private const val WEEKDAYS = 0b0011111

    enum class Template(val id: String, val label: String, val defaults: List<OffTime>) {
        NIGHT("night", "Off at night", listOf(OffTime(23 * 60, 7 * 60, EVERY_DAY))),
        WORK("work", "Off during work", listOf(OffTime(9 * 60, 17 * 60, WEEKDAYS))),
        BOTH("both", "Off at night and during work", NIGHT.defaults + WORK.defaults),
        WEEKENDS("weekends", "Only on weekends", listOf(OffTime(0, 0, WEEKDAYS))),
        CUSTOM("custom", "My own times", listOf(OffTime(22 * 60, 6 * 60, EVERY_DAY))),
    }

    fun active(c: Context): Template? {
        val id = KeepWifi.prefs(c).getString(PREF_ACTIVE, null)
        return Template.values().firstOrNull { it.id == id }
    }

    fun times(c: Context, t: Template): List<OffTime> =
        KeepWifi.prefs(c).getString(PREF_TIMES + t.id, null)?.let(OffTimes::decode) ?: t.defaults

    /** Starts [t] and puts the device in the state it asks for right now. */
    fun start(c: Context, t: Template) {
        apply(c, OffTimes.isOff(times(c, t), ZonedDateTime.now()))
        KeepWifi.prefs(c).edit().putString(PREF_ACTIVE, t.id).commit()
        Log.i(TAG, "[SCHEDULE] event=start id=${t.id} times=${OffTimes.encode(times(c, t))}")
        arm(c, t)
    }

    /**
     * Leaves wireless debugging as it is, but stops keeping Wi-Fi on during sleep: with no
     * schedule left to end that, it would empty the battery. A running timer still ends it.
     */
    fun stop(c: Context) {
        if (KeepWifi.isOn(c) && KeepWifi.endsAt(c) == 0L) KeepWifi.turnOff(c)
        KeepWifi.prefs(c).edit().remove(PREF_ACTIVE).commit()
        KeepWifi.cancelAlarm(c, intent(c, ACTION_CHANGE))
        stopWaitingForWifi(c)
        Log.i(TAG, "[SCHEDULE] event=stop")
    }

    fun edit(c: Context, t: Template, times: List<OffTime>) {
        KeepWifi.prefs(c).edit().putString(PREF_TIMES + t.id, OffTimes.encode(times)).commit()
        if (active(c) == t) sync(c, "edited")
    }

    /** Applies a change that is due, then sets the alarm for the next one. */
    fun sync(c: Context, why: String) {
        val t = active(c) ?: return
        val off = OffTimes.isOff(times(c, t), ZonedDateTime.now())
        if (off != KeepWifi.prefs(c).getBoolean(PREF_APPLIED_OFF, !off)) {
            val due = KeepWifi.prefs(c).getLong(PREF_DUE, 0L)
            try {
                apply(c, off)
                val late = System.currentTimeMillis() - due
                Log.i(TAG, "[SCHEDULE] event=changed off=$off lateMs=$late why=$why")
            } catch (e: SecurityException) {
                Log.w(TAG, "[SCHEDULE] event=change_failed why=$why error=${e.message}")
            }
        }
        arm(c, t)
    }

    /** Wi-Fi is connected: do the turning on that was waiting for it. */
    fun onWifi(c: Context) {
        if (!KeepWifi.prefs(c).getBoolean(PREF_WAITING_FOR_WIFI, false)) return
        try {
            Settings.Global.putInt(c.contentResolver, ADB_WIFI, 1)
            Log.i(TAG, "[SCHEDULE] event=turned_on")
        } catch (e: SecurityException) {
            Log.w(TAG, "[SCHEDULE] event=turn_on_failed error=${e.message}")
        }
        KeepWifi.prefs(c).edit().putBoolean(PREF_WAITING_FOR_WIFI, false).commit()
    }

    fun stopWaitingForWifi(c: Context) {
        KeepWifi.prefs(c).edit().putBoolean(PREF_WAITING_FOR_WIFI, false).commit()
        runCatching {
            c.getSystemService(ConnectivityManager::class.java)
                .unregisterNetworkCallback(intent(c, ACTION_WIFI))
        }
    }

    private fun apply(c: Context, off: Boolean) {
        if (off) {
            stopWaitingForWifi(c)
            KeepWifi.turnEverythingOff(c)
        } else {
            KeepWifi.turnOn(c, null)
            // Android refuses wireless debugging without Wi-Fi, which may be off during sleep.
            // This fires at once if Wi-Fi is connected, otherwise when it next connects.
            KeepWifi.prefs(c).edit().putBoolean(PREF_WAITING_FOR_WIFI, true).commit()
            val wifi = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            c.getSystemService(ConnectivityManager::class.java)
                .registerNetworkCallback(wifi, intent(c, ACTION_WIFI))
        }
        KeepWifi.prefs(c).edit().putBoolean(PREF_APPLIED_OFF, off).commit()
    }

    private fun arm(c: Context, t: Template) {
        val next = OffTimes.nextChange(times(c, t), ZonedDateTime.now())
        if (next == null) {
            KeepWifi.cancelAlarm(c, intent(c, ACTION_CHANGE))
            return
        }
        val at = next.toInstant().toEpochMilli()
        KeepWifi.prefs(c).edit().putLong(PREF_DUE, at).commit()
        KeepWifi.setAlarm(c, at, intent(c, ACTION_CHANGE))
        Log.i(TAG, "[SCHEDULE] event=armed next=$next")
    }

    private fun intent(c: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        c, 0, Intent(c, KeepWifiReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}
