package com.afluffywaffle.adbwifi

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import android.util.Log

/**
 * "Keep Wi-Fi on during sleep", either until switched off or for a set time.
 *
 * Settings.Global.WIFI_SLEEP_POLICY is deprecated in API 30 ("no longer used by the
 * platform"), but vendor sleep code (Supernote's) still reads it, at the moment the device
 * falls asleep. So a timer that ends mid-sleep turns Wi-Fi off itself, see [WifiRest], and
 * wireless debugging as well.
 *
 * Every write needs WRITE_SECURE_SETTINGS and throws SecurityException without it.
 */
object KeepWifi {
    private const val TAG = "AdbWifi"
    private const val WIFI_SLEEP_POLICY = "wifi_sleep_policy"
    private const val ADB_WIFI = "adb_wifi_enabled"
    private const val SLEEP_NEVER_WHILE_PLUGGED = 1
    private const val SLEEP_NEVER = 2

    private const val PREF_PREVIOUS_POLICY = "previous_wifi_sleep_policy"
    private const val PREF_ENDS_AT = "keep_wifi_ends_at"
    private const val PREF_HOURS = "keep_wifi_hours"

    // The file name version 1.1 used, so an upgrade keeps the saved previous policy.
    fun prefs(c: Context): SharedPreferences =
        c.getSharedPreferences("MainActivity", Context.MODE_PRIVATE)

    fun isOn(c: Context): Boolean = policy(c) == SLEEP_NEVER

    /** Wall-clock end time in ms, or 0 when no timer is running. */
    fun endsAt(c: Context): Long = prefs(c).getLong(PREF_ENDS_AT, 0L)

    /** The length last picked, or -1 if unknown. Means something only while a timer runs. */
    fun hours(c: Context): Int = prefs(c).getInt(PREF_HOURS, -1)

    /** [hours] = null keeps it on until switched off. */
    fun turnOn(c: Context, hours: Int?) {
        val current = policy(c)
        // Already on: the saved value is the device's own one, so don't overwrite it.
        if (current != SLEEP_NEVER) {
            prefs(c).edit().putInt(PREF_PREVIOUS_POLICY, current).commit()
        }
        Settings.Global.putInt(c.contentResolver, WIFI_SLEEP_POLICY, SLEEP_NEVER)
        val end = if (hours == null) 0L else System.currentTimeMillis() + hours * 3_600_000L
        prefs(c).edit().putLong(PREF_ENDS_AT, end).putInt(PREF_HOURS, hours ?: 0).commit()
        if (end > 0L) schedule(c, end) else cancel(c)
        Log.i(TAG, "[TIMER] event=on hours=$hours endsAt=$end")
    }

    /** Switched off by hand: restores the policy and leaves wireless debugging alone. */
    fun turnOff(c: Context) {
        restorePolicy(c)
        prefs(c).edit().putLong(PREF_ENDS_AT, 0L).commit()
        cancel(c)
        Log.i(TAG, "[TIMER] event=off")
    }

    /** For an off time in the schedule: ends any timer, restores the policy, debugging off. */
    fun turnEverythingOff(c: Context) {
        if (isOn(c)) restorePolicy(c)
        Settings.Global.putInt(c.contentResolver, ADB_WIFI, 0)
        prefs(c).edit().putLong(PREF_ENDS_AT, 0L).commit()
        cancel(c)
        WifiRest.begin(c)
    }

    /** Ends a timer that is due, or re-arms one that is not (alarms don't survive a reboot). */
    fun sync(c: Context, why: String?) {
        val end = endsAt(c)
        if (end == 0L) return
        if (System.currentTimeMillis() < end) {
            schedule(c, end)
            Log.i(TAG, "[TIMER] event=armed endsAt=$end why=$why")
            return
        }
        try {
            restorePolicy(c)
            Settings.Global.putInt(c.contentResolver, ADB_WIFI, 0)
            Schedule.stopWaitingForWifi(c)
            prefs(c).edit().putLong(PREF_ENDS_AT, 0L).commit()
            val late = System.currentTimeMillis() - end
            Log.i(TAG, "[TIMER] event=expired lateMs=$late policy=${policy(c)} why=$why")
            WifiRest.begin(c)
        } catch (e: SecurityException) {
            Log.w(TAG, "[TIMER] event=expire_failed why=$why error=${e.message}")
        }
    }

    private fun policy(c: Context): Int =
        Settings.Global.getInt(c.contentResolver, WIFI_SLEEP_POLICY, SLEEP_NEVER_WHILE_PLUGGED)

    private fun restorePolicy(c: Context) {
        val previous = prefs(c).getInt(PREF_PREVIOUS_POLICY, SLEEP_NEVER_WHILE_PLUGGED)
        Settings.Global.putInt(c.contentResolver, WIFI_SLEEP_POLICY, previous)
    }

    private fun alarm(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, 0, Intent(c, KeepWifiReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun schedule(c: Context, end: Long) = setAlarm(c, end, alarm(c))

    private fun cancel(c: Context) = cancelAlarm(c, alarm(c))

    fun setAlarm(c: Context, at: Long, what: PendingIntent) {
        val am = c.getSystemService(AlarmManager::class.java)
        // Supernote firmware strips the wakeup flag from this app's alarms ("Reset ... wakeup
        // alarm package" in logcat), so there the end can come late while the device sleeps.
        // RTC_WAKEUP, ELAPSED_REALTIME_WAKEUP and setAlarmClock all get the same treatment.
        // Exact alarms need no permission on Android 11; later versions may run a little late.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, what)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, what)
        }
    }

    fun cancelAlarm(c: Context, what: PendingIntent) =
        c.getSystemService(AlarmManager::class.java).cancel(what)
}

/**
 * Fires when the timer or a schedule change is due, when Wi-Fi the schedule waits for is
 * back, and after a reboot, app update or clock change to set the alarms again.
 */
class KeepWifiReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val why = intent.action ?: "alarm"
        WifiRest.sync(context, why)
        KeepWifi.sync(context, why)
        Schedule.sync(context, why) // second, so that a schedule change wins over the timer
        if (why == Schedule.ACTION_WIFI) Schedule.onWifi(context)
    }
}
