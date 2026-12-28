package com.afluffywaffle.adbwifi

import android.content.pm.PackageManager
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Bonus Quick-Settings tile mirroring the launcher app: tap to flip Wireless
 * Debugging. Only usable where the QS shade is reachable; the launcher activity
 * is the primary entry point on the Supernote. Same WRITE_SECURE_SETTINGS grant.
 */
class AdbWifiTileService : TileService() {

    private val ADB_WIFI = "adb_wifi_enabled"

    override fun onStartListening() {
        super.onStartListening()
        sync()
    }

    override fun onClick() {
        super.onClick()
        val granted = checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return
        val now = Settings.Global.getInt(contentResolver, ADB_WIFI, 0) == 1
        try {
            Settings.Global.putInt(contentResolver, ADB_WIFI, if (now) 0 else 1)
        } catch (_: Exception) {
        }
        sync()
    }

    private fun sync() {
        val on = Settings.Global.getInt(contentResolver, ADB_WIFI, 0) == 1
        qsTile?.apply {
            state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "ADB WiFi"
            updateTile()
        }
    }
}
