package com.afluffywaffle.adbwifi

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Finds the port this device announces for wireless debugging. Other devices on the network
 * announce theirs in the same way, so only one at an address of this device counts.
 */
class PortFinder(c: Context, private val onChange: () -> Unit) {
    private val nsd = c.getSystemService(NsdManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var search: NsdManager.DiscoveryListener? = null
    @Volatile private var ownName: String? = null

    /** The port, or -1 while it is not known. */
    @Volatile var port: Int = -1
        private set

    val running: Boolean get() = search != null

    fun start() {
        if (search != null) return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, code: Int) {
                Log.w(TAG, "[PORT] event=search_failed code=$code")
            }
            override fun onStopDiscoveryFailed(t: String, code: Int) {}
            override fun onServiceLost(s: NsdServiceInfo) {
                if (search !== this || s.serviceName != ownName) return
                port = -1
                onChange()
            }
            override fun onServiceFound(s: NsdServiceInfo) = resolve(this, s, RETRIES)
        }
        search = listener
        try {
            nsd.discoverServices(TLS_CONNECT, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            search = null
            Log.w(TAG, "[PORT] event=search_failed error=${e.message}")
        }
    }

    fun stop() {
        val listener = search ?: return
        search = null
        port = -1
        try {
            nsd.stopServiceDiscovery(listener)
        } catch (_: Exception) {
        }
    }

    fun restart() {
        stop()
        start()
    }

    @Suppress("DEPRECATION")
    private fun resolve(from: NsdManager.DiscoveryListener, s: NsdServiceInfo, retries: Int) {
        if (search !== from) return
        try {
            nsd.resolveService(s, object : NsdManager.ResolveListener {
                override fun onResolveFailed(si: NsdServiceInfo, code: Int) {
                    // Android 11 resolves one at a time, so a second device's can get in the way.
                    if (retries > 0) main.postDelayed({ resolve(from, s, retries - 1) }, RETRY_MS)
                    else Log.w(TAG, "[PORT] event=resolve_failed code=$code")
                }
                override fun onServiceResolved(si: NsdServiceInfo) {
                    if (search !== from) return
                    val own = si.host?.let(::isOwn) ?: false
                    Log.i(TAG, "[PORT] event=found port=${si.port} own=$own")
                    if (!own) return
                    ownName = s.serviceName
                    port = si.port
                    onChange()
                }
            })
        } catch (e: Exception) {
            Log.w(TAG, "[PORT] event=resolve_failed error=${e.message}")
        }
    }

    private fun isOwn(host: InetAddress): Boolean = host.isLoopbackAddress ||
        runCatching { NetworkInterface.getByInetAddress(host) != null }.getOrDefault(false)

    private companion object {
        const val TAG = "AdbWifi"
        const val TLS_CONNECT = "_adb-tls-connect._tcp"
        const val RETRIES = 5
        const val RETRY_MS = 400L
    }
}
