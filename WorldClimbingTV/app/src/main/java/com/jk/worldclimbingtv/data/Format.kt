package com.jk.worldclimbingtv.data

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Format {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val dayTime = DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", Locale.getDefault())
    private val day = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())
    private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    private val dayMonthYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    private val dayOnly = DateTimeFormatter.ofPattern("d", Locale.getDefault())

    /** "Sat 24 May · 18:00" in the TV's time zone. */
    fun dayTime(t: Instant): String = dayTime.format(t.atZone(zone))

    /** "Saturday 24 May" (section headers). */
    fun day(t: Instant): String = day.format(t.atZone(zone))

    /** "22–24 May 2026" / "30 May – 2 Jun 2026". */
    fun range(start: Instant, end: Instant): String {
        val s = start.atZone(zone)
        val e = end.atZone(zone)
        return when {
            s.toLocalDate() == e.toLocalDate() -> dayMonthYear.format(s)
            s.month == e.month && s.year == e.year -> "${dayOnly.format(s)}–${dayMonthYear.format(e)}"
            else -> "${dayMonth.format(s)} – ${dayMonthYear.format(e)}"
        }
    }

    /** "in 2d 4h" / "in 3h 10m" / "in 25 min". */
    fun countdown(to: Instant, now: Instant = Instant.now()): String {
        val d = Duration.between(now, to)
        if (d.isNegative) return "starting"
        val days = d.toDays()
        val hours = d.toHours() % 24
        val minutes = d.toMinutes() % 60
        return when {
            days > 0 -> "in ${days}d ${hours}h"
            hours > 0 -> "in ${hours}h ${minutes}m"
            else -> "in ${maxOf(minutes, 1)} min"
        }
    }

    /** "1:02:03" / "4:05". */
    fun clock(ms: Long): String {
        if (ms < 0) return "0:00"
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }

    /** "1h 5m" / "35m" / "45s". */
    fun duration(ms: Long): String {
        val totalMin = ms / 60_000
        return when {
            totalMin >= 60 -> "${totalMin / 60}h ${totalMin % 60}m"
            totalMin >= 1 -> "${totalMin}m"
            else -> "${(ms / 1000).coerceAtLeast(0)}s"
        }
    }

    fun discipline(d: String): String = d.replaceFirstChar { it.uppercase() }

    fun disciplines(list: List<String>): String = list.joinToString(" · ") { discipline(it) }
}
