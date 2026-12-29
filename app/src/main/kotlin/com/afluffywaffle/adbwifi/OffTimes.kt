package com.afluffywaffle.adbwifi

import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * One stretch of off time, repeated on each chosen day. Times are minutes after midnight.
 * [days] has one bit per day the stretch starts on, bit 0 = Monday. An [end] at or before
 * [start] is on the next day, so equal times mean a full 24 hours.
 */
data class OffTime(val start: Int, val end: Int, val days: Int) {
    fun startsOn(date: LocalDate): Boolean = days and (1 shl (date.dayOfWeek.value - 1)) != 0
}

/** Pure date arithmetic, kept free of Android classes so it can be unit tested. */
object OffTimes {

    fun isOff(times: List<OffTime>, at: ZonedDateTime): Boolean = times.any { t ->
        (0L..1L).any { back ->
            val (start, end) = stretch(t, at.toLocalDate().minusDays(back), at)
                ?: return@any false
            !at.isBefore(start) && at.isBefore(end)
        }
    }

    /** When off changes to on or back; stretches that touch or overlap count as one. */
    fun nextChange(times: List<OffTime>, from: ZonedDateTime): ZonedDateTime? {
        val now = isOff(times, from)
        return times
            .flatMap { t ->
                (-1L..8L).flatMap { day ->
                    stretch(t, from.toLocalDate().plusDays(day), from)?.toList() ?: emptyList()
                }
            }
            .filter { it.isAfter(from) }
            .sorted()
            .firstOrNull { isOff(times, it) != now }
    }

    private fun stretch(
        t: OffTime, date: LocalDate, zoneOf: ZonedDateTime
    ): Pair<ZonedDateTime, ZonedDateTime>? {
        if (!t.startsOn(date)) return null
        val endDate = if (t.end <= t.start) date.plusDays(1) else date
        return at(date, t.start, zoneOf) to at(endDate, t.end, zoneOf)
    }

    private fun at(date: LocalDate, minutes: Int, zoneOf: ZonedDateTime): ZonedDateTime =
        date.atTime(minutes / 60, minutes % 60).atZone(zoneOf.zone)

    fun encode(times: List<OffTime>): String =
        times.joinToString(";") { "${it.start},${it.end},${it.days}" }

    fun decode(s: String): List<OffTime> = s.split(";").map { part ->
        val (start, end, days) = part.split(",").map { it.toInt() }
        OffTime(start, end, days)
    }
}
