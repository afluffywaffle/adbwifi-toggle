package com.afluffywaffle.adbwifi

import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.app.Activity
import java.net.NetworkInterface

/**
 * One-screen "surface the Wireless-Debugging Quick-Settings tile as an app".
 *
 * Turns Android 11's Wireless Debugging (Settings.Global.adb_wifi_enabled) on and
 * off, and shows the address(es) + mDNS-advertised port to `adb connect` to — so
 * on a Supernote (where the Developer-Options / QS shade is hard to reach) you get
 * a one-tap toggle from the launcher, reachable over Tailscale.
 *
 * Requires the WRITE_SECURE_SETTINGS runtime permission, granted once over a cable:
 *   adb shell pm grant com.afluffywaffle.adbwifi android.permission.WRITE_SECURE_SETTINGS
 */
class MainActivity : Activity() {

    private val ADB_WIFI = "adb_wifi_enabled"
    private val TLS_CONNECT = "_adb-tls-connect._tcp"

    // A timer can end while this screen is open; held here because prefs keep only a weak ref.
    private val onTimerChange = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> render() }

    private lateinit var status: TextView
    private lateinit var info: TextView
    private lateinit var keepWifi: Button
    private var nsd: NsdManager? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    @Volatile private var discoveredPort: Int = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        status = TextView(this).apply { textSize = 22f; setTextColor(Color.BLACK) }
        root.addView(status)

        root.addView(space(16))
        root.addView(bigButton("Turn ON  (Wireless debugging)") { setWifiAdb(true) })
        root.addView(space(12))
        root.addView(bigButton("Turn OFF") { setWifiAdb(false) })
        root.addView(space(12))
        root.addView(bigButton("Refresh") { render() })

        root.addView(space(28))
        keepWifi = bigButton("") {
            changeKeepWifi {
                if (KeepWifi.isOn(this)) KeepWifi.turnOff(this) else KeepWifi.turnOn(this, null)
            }
        }
        root.addView(keepWifi)
        root.addView(space(12))
        root.addView(LinearLayout(this).apply {
            for (hours in listOf(2, 4, 8)) {
                addView(
                    bigButton("$hours hours") {
                        changeKeepWifi { KeepWifi.turnOn(this@MainActivity, hours) }
                    },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
            }
        })
        root.addView(TextView(this).apply {
            textSize = 15f
            setTextColor(Color.DKGRAY)
            text = "Some devices turn Wi-Fi off when they sleep on battery, which also turns " +
                "wireless debugging off. ON asks the device to keep Wi-Fi running. " +
                "Uses more battery; not every device obeys it.\n\n" +
                "Pick 2, 4 or 8 hours to have it end by itself. Wireless debugging turns off " +
                "then too. If the device is asleep at that moment, Wi-Fi itself may stay on " +
                "until the next time it wakes and sleeps.\n\n" +
                "On a Supernote, a timer that runs out during sleep can end late, " +
                "by an hour or more."
        })

        root.addView(space(20))
        info = TextView(this).apply { textSize = 15f; setTextColor(Color.DKGRAY) }
        root.addView(info)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        KeepWifi.sync(this, "app_opened")
        KeepWifi.prefs(this).registerOnSharedPreferenceChangeListener(onTimerChange)
        startDiscovery()
        render()
    }

    override fun onPause() {
        super.onPause()
        KeepWifi.prefs(this).unregisterOnSharedPreferenceChangeListener(onTimerChange)
        stopDiscovery()
    }

    private fun hasPermission(): Boolean =
        checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") ==
            PackageManager.PERMISSION_GRANTED

    private fun isOn(): Boolean =
        Settings.Global.getInt(contentResolver, ADB_WIFI, 0) == 1

    private fun setWifiAdb(on: Boolean) {
        if (!hasPermission()) {
            toast("Missing WRITE_SECURE_SETTINGS — grant it once over a cable (see the app notes).")
            render()
            return
        }
        // Old port is stale the moment we toggle; clear it so render() never shows it.
        discoveredPort = -1
        try {
            Settings.Global.putInt(contentResolver, ADB_WIFI, if (on) 1 else 0)
            toast(if (on) "Wireless debugging requested ON" else "Wireless debugging OFF")
        } catch (e: Exception) {
            toast("Failed: ${e.message}")
        }
        // The state (and mDNS port) settle a moment after the write.
        status.postDelayed({ if (!isFinishing) render() }, 800)
    }

    private fun changeKeepWifi(change: () -> Unit) {
        if (!hasPermission()) {
            toast("Missing WRITE_SECURE_SETTINGS — grant it once over a cable (see the app notes).")
            render()
            return
        }
        try {
            change()
        } catch (e: Exception) {
            toast("Failed: ${e.message}")
        }
        render()
    }

    private fun render() {
        val on = isOn()
        val granted = hasPermission()
        val endsAt = KeepWifi.endsAt(this)
        keepWifi.text = "Keep Wi-Fi on during sleep: " + when {
            !KeepWifi.isOn(this) -> "OFF"
            endsAt > 0L -> "ON until " + DateUtils.formatDateTime(
                this, endsAt, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY
            )
            else -> "ON"
        }
        status.text = when {
            !granted -> "⚠ Permission not granted"
            on -> "● Wireless debugging: ON"
            else -> "○ Wireless debugging: OFF"
        }
        status.setTextColor(if (on) Color.rgb(0, 120, 0) else Color.BLACK)

        val sb = StringBuilder()
        if (!granted) {
            sb.append("This app needs WRITE_SECURE_SETTINGS (one-time, over a cable):\n\n")
            sb.append("adb shell pm grant com.afluffywaffle.adbwifi \\\n")
            sb.append("    android.permission.WRITE_SECURE_SETTINGS\n\n")
        }
        sb.append("Connect from your computer with:\n")
        val port = discoveredPort
        val portStr = if (port > 0) port.toString() else "<port>"
        for (ip in localIps()) {
            sb.append("  adb connect $ip:$portStr\n")
        }
        if (port <= 0 && on) {
            sb.append("\n(searching for the wireless-debug port over mDNS…)")
        }
        sb.append("\n\nNote: the port changes each time wireless debugging is\n")
        sb.append("re-enabled or the device reboots. Re-open this app to read it.")
        info.text = sb.toString()
    }

    /** Non-loopback IPv4 addresses; Tailscale (100.x) sorted to the top. */
    private fun localIps(): List<String> {
        val out = mutableListOf<String>()
        try {
            for (nif in NetworkInterface.getNetworkInterfaces()) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in nif.inetAddresses) {
                    val h = addr.hostAddress ?: continue
                    if (addr.isLoopbackAddress) continue
                    if (h.contains(':')) continue // IPv4 only
                    out.add(h)
                }
            }
        } catch (_: Exception) {
        }
        return out.sortedByDescending { it.startsWith("100.") }
    }

    private fun startDiscovery() {
        if (nsd == null) nsd = getSystemService(NsdManager::class.java)
        if (discovery != null) return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, code: Int) {}
            override fun onStopDiscoveryFailed(t: String, code: Int) {}
            override fun onServiceLost(s: NsdServiceInfo) {
                // The adb-tls service went away — its port is no longer valid.
                discoveredPort = -1
                runOnUiThread { render() }
            }
            override fun onServiceFound(s: NsdServiceInfo) {
                if (s.serviceType.trimEnd('.').endsWith(TLS_CONNECT.trimEnd('.'))) {
                    resolve(s)
                }
            }
        }
        try {
            nsd?.discoverServices(TLS_CONNECT, NsdManager.PROTOCOL_DNS_SD, listener)
            discovery = listener
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun resolve(s: NsdServiceInfo) {
        try {
            nsd?.resolveService(s, object : NsdManager.ResolveListener {
                override fun onResolveFailed(si: NsdServiceInfo, code: Int) {}
                override fun onServiceResolved(si: NsdServiceInfo) {
                    discoveredPort = si.port
                    runOnUiThread { render() }
                }
            })
        } catch (_: Exception) {
        }
    }

    private fun stopDiscovery() {
        try {
            discovery?.let { nsd?.stopServiceDiscovery(it) }
        } catch (_: Exception) {
        }
        discovery = null
    }

    // ---- tiny UI helpers (no XML / no appcompat) ----
    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()

    private fun space(h: Int): View =
        View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(h)) }

    private fun bigButton(text: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(20), dp(16), dp(20))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { onClick() }
        }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
}
