package com.afluffywaffle.adbwifi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import android.util.Log

/**
 * Turns Wi-Fi itself off when a timer or the schedule ends while the device sleeps, and back
 * on when the device wakes. Without this, Wi-Fi stays on for the rest of the sleep: vendor
 * sleep code reads the policy only as the device falls asleep. That emptied a Supernote.
 *
 * Android ignores setWifiEnabled from apps that target API 29 or later, hence targetSdk 28.
 */
@Suppress("DEPRECATION")
object WifiRest {
    private const val TAG = "AdbWifi"
    private const val PREF_RESTING = "wifi_off_until_wake"

    /** Does nothing when the device is in use, or when Wi-Fi is off already. */
    fun begin(c: Context) {
        if (isAwake(c)) return
        val wifi = wifi(c)
        if (!wifi.isWifiEnabled) {
            Log.i(TAG, "[WIFI] event=already_off")
            return
        }
        // Saved first: if the app dies right after, the next sync still turns Wi-Fi back on.
        setResting(c, true)
        val accepted = wifi.setWifiEnabled(false)
        Log.i(TAG, "[WIFI] event=off accepted=$accepted")
        if (accepted) waitForWake(c) else setResting(c, false)
    }

    /** Turns Wi-Fi back on if it is due, or keeps waiting. Also the way back after a restart. */
    fun sync(c: Context, why: String) {
        if (!isResting(c)) return
        if (!isAwake(c)) {
            waitForWake(c)
            return
        }
        val accepted = wifi(c).setWifiEnabled(true)
        setResting(c, false)
        Log.i(TAG, "[WIFI] event=back_on accepted=$accepted why=$why")
    }

    fun isResting(c: Context): Boolean = KeepWifi.prefs(c).getBoolean(PREF_RESTING, false)

    private fun setResting(c: Context, on: Boolean) {
        KeepWifi.prefs(c).edit().putBoolean(PREF_RESTING, on).commit()
    }

    private fun waitForWake(c: Context) {
        try {
            c.startForegroundService(Intent(c, WakeService::class.java))
        } catch (e: RuntimeException) {
            // Opening the app or restarting the device still brings Wi-Fi back.
            Log.w(TAG, "[WIFI] event=wait_failed error=${e.message}")
        }
    }

    private fun isAwake(c: Context) = c.getSystemService(PowerManager::class.java).isInteractive

    private fun wifi(c: Context) =
        c.applicationContext.getSystemService(WifiManager::class.java)
}

/**
 * Waits for the screen to come on, which Android only announces to a running app. Runs only
 * while Wi-Fi is off because of [WifiRest], and doesn't keep the device awake.
 */
class WakeService : Service() {
    private val onScreen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = check("woke")
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Wi-Fi off during sleep", NotificationManager.IMPORTANCE_MIN)
        )
        startForeground(
            1,
            Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setContentTitle("Wi-Fi is off until you wake the device")
                .build()
        )
        registerReceiver(onScreen, IntentFilter(Intent.ACTION_SCREEN_ON))
        Log.i("AdbWifi", "[WIFI] event=waiting_for_wake")
    }

    // Also checks here, in case the device woke before the receiver was registered.
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val awake = getSystemService(PowerManager::class.java).isInteractive
        if (awake || !WifiRest.isResting(this)) check("service_started")
        return START_STICKY
    }

    private fun check(why: String) {
        WifiRest.sync(this, why)
        if (!WifiRest.isResting(this)) stopSelf()
    }

    override fun onDestroy() {
        unregisterReceiver(onScreen)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object {
        const val CHANNEL = "wifi_rest"
    }
}
