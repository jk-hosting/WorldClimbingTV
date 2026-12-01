package com.jk.worldclimbingtv.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Discipline filter on the Seasons screen. Paraclimbing events only show under [Para]. */
enum class Category(val label: String) {
    All("All"), Boulder("Boulder"), Lead("Lead"), Speed("Speed"), Para("Para");

    fun matches(e: Event): Boolean = when (this) {
        All -> true
        Para -> e.isParaclimbing
        Boulder -> !e.isParaclimbing && "boulder" in e.disciplines
        Lead -> !e.isParaclimbing && "lead" in e.disciplines
        Speed -> !e.isParaclimbing && "speed" in e.disciplines
    }
}

/** The series an event belongs to, for grouping: World Climbing's own series first, then Games. */
data class Series(val name: String, val order: Int)

val Event.isCancelled: Boolean get() = name.contains("cancel", ignoreCase = true)

/** "World Climbing Series Keqiao 2026" / "IFSC: World Cup - Bern" without the IFSC prefix or tags. */
val Event.displayName: String
    get() = name.removePrefix("IFSC:").replace(Regex("\\[[^\\]]*\\]"), "").replace(Regex("\\s+"), " ").trim()

/**
 * The feed has three leagues: "World Cups and World Championships", "IFSC Paraclimbing" and
 * "Games". Games are split by their own name, taken from the event name
 * ("Asian Beach Games Sanya 2026", "IFSC: Olympic Games - Paris" → "Asian Beach Games", "Olympic Games").
 */
val Event.series: Series
    get() = when {
        isParaclimbing -> Series(if (season >= 2026) "World Climbing Para Series" else "Paraclimbing", 1)
        league.contains("game", ignoreCase = true) -> Series(gamesName(), 2)
        else -> Series(if (season >= 2026) "World Climbing Series" else "World Cups & World Championships", 0)
    }

private fun Event.gamesName(): String {
    var n = displayName.substringBefore(" - ")
    n = n.replace(Regex("\\b(19|20)\\d{2}\\b"), "")
    val city = location.substringBefore(',').trim()
    if (city.isNotEmpty()) n = n.replace(city, "", ignoreCase = true)
    // Anything after the last "Games" is the host city (e.g. "Aichi-Nagoya").
    val i = n.lastIndexOf("Games", ignoreCase = true)
    if (i >= 0) n = n.substring(0, i + "Games".length)
    return n.replace(Regex("\\s+"), " ").trim().ifEmpty { "Games" }
}

/** Short status for an event card, most important first. Null when there is nothing to flag. */
sealed interface EventStatus {
    data object Cancelled : EventStatus
    data object Live : EventStatus
    data object OnNow : EventStatus
    data class Upcoming(val days: Long) : EventStatus
    data object Elsewhere : EventStatus
    data object NotStreamed : EventStatus
}

fun Event.status(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): EventStatus? = when {
    isCancelled -> EventStatus.Cancelled
    broadcasts.any { it.state(now) == BroadcastState.LIVE } -> EventStatus.Live
    startsAt.isAfter(now) -> EventStatus.Upcoming(
        ChronoUnit.DAYS.between(LocalDate.now(zone), startsAt.atZone(zone).toLocalDate()).coerceAtLeast(0)
    )
    !endsAt.isBefore(now) -> EventStatus.OnNow
    broadcasts.none { it.isPlayable } && broadcasts.any { it.state(now) == BroadcastState.EXTERNAL } -> EventStatus.Elsewhere
    broadcasts.none { it.isPlayable } -> EventStatus.NotStreamed
    else -> null
}

/** Flag emoji from the feed's IOC country code (e.g. "SUI" → 🇨🇭). Null when unknown. */
object Flags {
    // IOC codes that differ from ISO 3166 alpha-3 (the rest map through Locale).
    private val ioc = mapOf(
        "GER" to "DE", "SUI" to "CH", "NED" to "NL", "SLO" to "SI", "POR" to "PT", "CRO" to "HR",
        "INA" to "ID", "CHI" to "CL", "RSA" to "ZA", "GUA" to "GT", "BUL" to "BG", "DEN" to "DK",
        "GRE" to "GR", "IRI" to "IR", "KSA" to "SA", "MAS" to "MY", "PHI" to "PH", "TPE" to "TW",
        "UAE" to "AE", "VIE" to "VN", "LAT" to "LV", "MGL" to "MN", "HKG" to "HK", "PUR" to "PR",
        "URU" to "UY", "PAR" to "PY", "ALG" to "DZ", "SRI" to "LK", "NEP" to "NP", "CRC" to "CR",
        "ESA" to "SV", "HON" to "HN", "NCA" to "NI", "HAI" to "HT", "BAN" to "BD", "MYA" to "MM",
        "ZIM" to "ZW", "ANG" to "AO", "NGR" to "NG", "LBA" to "LY", "KUW" to "KW", "OMA" to "OM",
        "BRN" to "BH", "SIN" to "SG", "TAN" to "TZ", "ZAM" to "ZM", "MRI" to "MU", "MON" to "MC",
    )
    private val iso3: Map<String, String> by lazy {
        Locale.getISOCountries().mapNotNull { c ->
            runCatching { Locale("", c).isO3Country.uppercase(Locale.ROOT) to c }.getOrNull()
        }.toMap()
    }

    private fun alpha2(code: String?): String? {
        val c = code?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.length == 3 } ?: return null
        return ioc[c] ?: iso3[c]
    }

    fun emoji(code: String?): String? =
        alpha2(code)?.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }?.joinToString("")

    /** English country name for feeds that only carry the code. */
    fun name(code: String?): String? =
        alpha2(code)?.let { Locale("", it).getDisplayCountry(Locale.ENGLISH) }?.takeIf { it.isNotBlank() }
}
