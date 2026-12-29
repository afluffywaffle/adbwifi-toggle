package com.afluffywaffle.adbwifi

import android.app.Activity
import android.app.TimePickerDialog
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.net.NetworkInterface
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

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

    // A timer can end while this screen is open; held here because prefs keep only a weak ref.
    private val onTimerChange = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> render() }

    private lateinit var ui: Ui
    private lateinit var connection: Section
    private lateinit var keepWifi: Section
    private lateinit var schedule: Section
    private lateinit var ports: PortFinder
    private var keepWifiHelp = false
    private var keepWifiByHand = false // shows the row although the schedule handles it
    private var scheduleHelp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        ports = PortFinder(this) { runOnUiThread { if (!isFinishing) render() } }
        connection = Section(this)
        keepWifi = Section(this)
        schedule = Section(this)

        val page = ui.column().apply {
            setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(28))
            addView(connection)
            addView(ui.space(28))
            addView(keepWifi) // brings its own space below, as it can be empty
            addView(schedule)
        }
        // On a large screen a full-width page puts each label far from its control.
        val width = minOf(resources.configuration.screenWidthDp, MAX_WIDTH_DP)
        val centered = LinearLayout(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(page, LinearLayout.LayoutParams(ui.dp(width), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.WHITE)
            addView(centered)
        })
    }

    override fun onResume() {
        super.onResume()
        WifiRest.sync(this, "app_opened")
        KeepWifi.sync(this, "app_opened")
        Schedule.sync(this, "app_opened")
        KeepWifi.prefs(this).registerOnSharedPreferenceChangeListener(onTimerChange)
        ports.start()
        render()
    }

    override fun onPause() {
        super.onPause()
        KeepWifi.prefs(this).unregisterOnSharedPreferenceChangeListener(onTimerChange)
        ports.stop()
    }

    private fun hasPermission(): Boolean =
        checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") ==
            PackageManager.PERMISSION_GRANTED

    private fun isOn(): Boolean =
        Settings.Global.getInt(contentResolver, ADB_WIFI, 0) == 1

    private fun setWifiAdb(on: Boolean) {
        Schedule.stopWaitingForWifi(this) // a choice made by hand wins until the next change
        if (on == isOn()) return
        change { Settings.Global.putInt(contentResolver, ADB_WIFI, if (on) 1 else 0) }
        lookAgainIn(800)
    }

    private fun change(what: () -> Unit) {
        if (!hasPermission()) {
            toast("Not allowed yet. See the command at the top of this screen.")
            return
        }
        try {
            what()
        } catch (e: Exception) {
            toast("Failed: ${e.message}")
        }
        render()
    }

    /** The state and the port settle a moment after a change. */
    private fun lookAgainIn(ms: Long) {
        connection.postDelayed({
            if (!isFinishing && ports.running) {
                if (isOn() && ports.port <= 0) ports.restart()
                render()
            }
        }, ms)
    }

    private fun render() {
        renderConnection()
        renderKeepWifi()
        renderSchedule()
    }

    // ---- Port and address ----

    private fun renderConnection() {
        val on = isOn()
        val granted = hasPermission()
        val port = ports.port
        val ips = localIps()
        connection.show("$on|$granted|$port|$ips") {
            addView(ui.row(
                ui.title("Wireless debugging"),
                ui.segments(listOf("Off", "On"), if (on) 1 else 0) { setWifiAdb(it == 1) }
            ))
            addView(ui.space(12))
            addView(ui.card().apply {
                when {
                    !granted -> {
                        addView(ui.body("One step left: allow this app to change the setting. " +
                            "Connect a cable and run this on your computer once:"))
                        addView(ui.space(8))
                        addView(ui.code("adb shell pm grant com.afluffywaffle.adbwifi " +
                            "android.permission.WRITE_SECURE_SETTINGS"))
                    }
                    !on -> addView(ui.body("Turn it on to see the port and address for your computer."))
                    ips.isEmpty() -> addView(ui.body("This device isn't on Wi-Fi. Connect it to " +
                        "Wi-Fi, then come back here."))
                    else -> addConnectDetails(port, ips)
                }
            })
        }
    }

    private fun LinearLayout.addConnectDetails(port: Int, ips: List<String>) {
        addView(ui.row(
            ui.label("Port"),
            ui.smallButton("Refresh") {
                ports.restart()
                render()
            }
        ))
        if (port > 0) {
            addView(ui.big(port.toString()))
        } else {
            addView(ui.title("Looking for the port…"))
            // Android stops announcing the port when it closes an app that searched for it.
            addView(ui.note("If it doesn't show up in a few seconds, turn wireless debugging off " +
                "and on again. That gives you a new port."))
        }
        for (ip in ips) {
            addView(ui.space(12))
            addView(ui.label(if (ip.startsWith("100.")) "Over Tailscale" else "On the same Wi-Fi"))
            addView(ui.code(if (port > 0) "adb connect $ip:$port" else ip))
        }
        addView(ui.space(12))
        addView(ui.note("The port changes each time wireless debugging turns on."))
    }

    // ---- Keep Wi-Fi on during sleep ----

    /** True while the running schedule decides this, with no timer or choice by hand on top. */
    private fun scheduleHandlesWifi(): Boolean {
        val times = Schedule.times(this, Schedule.active(this) ?: return false)
        return KeepWifi.endsAt(this) == 0L &&
            KeepWifi.isOn(this) != OffTimes.isOff(times, ZonedDateTime.now())
    }

    private fun renderKeepWifi() {
        if (scheduleHandlesWifi() && !keepWifiByHand) {
            keepWifi.show("schedule") {}
            return
        }
        val on = KeepWifi.isOn(this)
        val endsAt = KeepWifi.endsAt(this)
        val chosen = when {
            !on -> 0
            endsAt == 0L -> KEEP_LABELS.lastIndex
            else -> KEEP_HOURS.indexOf(KeepWifi.hours(this)) // -1: started by an older version
        }
        val text = when {
            !on -> "Wi-Fi may turn off in sleep, and wireless debugging with it."
            endsAt > 0L -> "On until ${moment(endsAt)}. Wireless debugging turns off then too."
            else -> scheduledEnd()?.let { "On until ${moment(it)}, when the schedule turns it off." }
                ?: "On until you turn it off. This uses a lot of battery."
        }
        keepWifi.show("$chosen|$text|$keepWifiHelp") {
            addView(ui.title("Keep Wi-Fi on during sleep"))
            addView(ui.space(8))
            addView(ui.segments(KEEP_LABELS, chosen, fill = true) { i ->
                change {
                    if (i == 0) KeepWifi.turnOff(this@MainActivity)
                    else KeepWifi.turnOn(this@MainActivity, KEEP_HOURS[i])
                }
            })
            addView(ui.space(8))
            addView(ui.note(text))
            addView(ui.link(if (keepWifiHelp) "Hide details" else "How this works") {
                keepWifiHelp = !keepWifiHelp
                render()
            })
            if (keepWifiHelp) addView(ui.note(
                "Some devices turn Wi-Fi off when they sleep on battery. On asks the device to keep " +
                    "it running. Not every device obeys it.\n\n" +
                    "A Supernote Nomad lost about 3% an hour asleep with this on, and about 0.1% an " +
                    "hour with Wi-Fi off.\n\n" +
                    "If the device is asleep when the time runs out, Wi-Fi turns off as well, and " +
                    "comes back when you wake it. On a Supernote that can happen late, by an hour or more."
            ))
            addView(ui.space(28))
        }
    }

    /** When the running schedule next starts an off time, if it is what keeps Wi-Fi on now. */
    private fun scheduledEnd(): Long? {
        val times = Schedule.times(this, Schedule.active(this) ?: return null)
        val now = ZonedDateTime.now()
        if (OffTimes.isOff(times, now)) return null
        return OffTimes.nextChange(times, now)?.toInstant()?.toEpochMilli()
    }

    // ---- Schedule ----

    private fun renderSchedule() {
        val active = Schedule.active(this)
        val next = active?.let { nextChangeText(it) }
            ?: ("Turns wireless debugging and Wi-Fi during sleep off together at set times, and " +
                "back on afterwards.")
        val canChangeWifi = scheduleHandlesWifi()
        val key = "$active|$next|$scheduleHelp|$canChangeWifi|$keepWifiByHand|" + Schedule.Template.values()
            .joinToString("|") { describe(Schedule.times(this, it)) }
        schedule.show(key) {
            addView(ui.title("Schedule"))
            addView(ui.note(next))
            if (canChangeWifi) {
                addView(ui.link(if (keepWifiByHand) "Hide the Wi-Fi choices" else "Change Wi-Fi just for now") {
                    keepWifiByHand = !keepWifiByHand
                    render()
                })
            } else {
                addView(ui.space(8))
            }
            addView(ui.option("No schedule", "", active == null) {
                if (active != null) changeSchedule { Schedule.stop(this@MainActivity) }
            })
            for (t in Schedule.Template.values()) {
                val times = Schedule.times(this@MainActivity, t)
                addView(ui.line())
                addView(ui.option(t.label, describe(times), t == active) {
                    keepWifiByHand = false
                    if (t != active) changeSchedule { Schedule.start(this@MainActivity, t) }
                })
                if (t == active) times.forEachIndexed { i, time -> addView(editor(t, times, i, time)) }
            }
            addView(ui.space(4))
            addView(ui.link(if (scheduleHelp) "Hide details" else "How this works") {
                scheduleHelp = !scheduleHelp
                render()
            })
            if (scheduleHelp) addView(ui.note(
                "You can still turn things on and off by hand. That lasts until the schedule's next " +
                    "change.\n\n" +
                    "On a Supernote, a change can come late during sleep, by an hour or more. If " +
                    "Wi-Fi is off by then, wireless debugging comes back when you wake it."
            ))
        }
    }

    private fun editor(t: Schedule.Template, all: List<OffTime>, i: Int, time: OffTime): LinearLayout {
        fun save(new: OffTime) = changeSchedule {
            Schedule.edit(this, t, all.toMutableList().also { it[i] = new })
        }
        return ui.column().apply {
            setPadding(ui.dp(32), 0, 0, ui.dp(12))
            addView(LinearLayout(this@MainActivity).apply {
                addView(ui.smallButton("Off at " + clock(time.start)) {
                    pickTime(time.start) { save(time.copy(start = it)) }
                })
                addView(ui.space(8))
                addView(ui.smallButton("Back on at " + clock(time.end)) {
                    pickTime(time.end) { save(time.copy(end = it)) }
                })
            })
            addView(ui.space(8))
            addView(LinearLayout(this@MainActivity).apply {
                DAYS.forEachIndexed { d, name ->
                    val bit = 1 shl d
                    addView(ui.day(name, time.days and bit != 0) {
                        save(time.copy(days = time.days xor bit))
                    })
                }
            })
        }
    }

    private fun changeSchedule(what: () -> Unit) {
        change(what)
        // Turning on waits for a Wi-Fi callback, so look again shortly after.
        lookAgainIn(1500)
    }

    private fun pickTime(minutes: Int, onPicked: (Int) -> Unit) = TimePickerDialog(
        this, { _, h, m -> onPicked(h * 60 + m) },
        minutes / 60, minutes % 60, DateFormat.is24HourFormat(this)
    ).show()

    private fun nextChangeText(t: Schedule.Template): String {
        val times = Schedule.times(this, t)
        val now = ZonedDateTime.now()
        val off = OffTimes.isOff(times, now)
        val next = OffTimes.nextChange(times, now)
            ?: return if (off) "Always off with these times." else "Pick at least one day."
        val then = OffTimes.nextChange(times, next)
        val what = "Wireless debugging and Wi-Fi during sleep"
        return if (off) "$what: off now, back on ${moment(next)}."
        else "$what: off ${moment(next)}" + (then?.let { ", back on ${moment(it)}." } ?: ".")
    }

    private fun moment(at: ZonedDateTime): String = moment(at.toInstant().toEpochMilli())

    private fun moment(at: Long): String = DateUtils.formatDateTime(
        this, at,
        DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
    )

    private fun clock(minutes: Int): String = LocalTime.of(minutes / 60, minutes % 60).format(
        DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm a")
    )

    private fun describe(times: List<OffTime>): String = times.joinToString("\n") {
        (if (it.start == it.end && it.start == 0) "all day" else "${clock(it.start)} to ${clock(it.end)}") +
            ", " + describeDays(it.days)
    }

    private fun describeDays(days: Int): String = when (days) {
        0 -> "no days"
        0b1111111 -> "every day"
        0b0011111 -> "Mon to Fri"
        0b1100000 -> "Sat and Sun"
        else -> DAYS.filterIndexed { d, _ -> days and (1 shl d) != 0 }.joinToString(" ")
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

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    private companion object {
        const val MAX_WIDTH_DP = 680
        val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val KEEP_LABELS = listOf("Off", "2 hours", "4 hours", "8 hours", "On")
        val KEEP_HOURS = listOf(0, 2, 4, 8, null) // same order as KEEP_LABELS
    }
}
