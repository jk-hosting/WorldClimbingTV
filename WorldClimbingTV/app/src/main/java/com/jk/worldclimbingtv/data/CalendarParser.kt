package com.jk.worldclimbingtv.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Parses the ifsc-calendar JSON format (sportclimbing/ifsc-calendar releases and the per-season
 * files in sportclimbing/web). Field sets differ slightly between season generations, so every
 * field is optional and a broken event or round is skipped rather than failing the whole file.
 */
object CalendarParser {

    fun parse(json: String): List<Event> {
        val root = JSONObject(json)
        val events = root.optJSONArray("events") ?: return emptyList()
        return (0 until events.length()).mapNotNull { i ->
            runCatching { parseEvent(events.getJSONObject(i)) }.getOrNull()
        }
    }

    private fun parseEvent(o: JSONObject): Event? {
        val startsAt = time(o.optString("starts_at")) ?: return null
        val endsAt = time(o.optString("ends_at")) ?: startsAt
        val rounds = o.optJSONArray("rounds")?.let { arr ->
            (0 until arr.length()).mapNotNull { i -> runCatching { parseRound(arr.getJSONObject(i)) }.getOrNull() }
        } ?: emptyList()
        return Event(
            id = o.optInt("id"),
            season = o.optInt("season"),
            name = o.optString("name").trim(),
            league = o.optString("league_name"),
            location = o.optString("location"),
            countryName = o.optStringOrNull("country_name"),
            countryCode = o.optStringOrNull("country"),
            disciplines = strings(o.optJSONArray("disciplines")),
            startsAt = startsAt,
            endsAt = endsAt,
            zone = o.optStringOrNull("timezone")?.let { runCatching { ZoneId.of(it) }.getOrNull() },
            rounds = rounds,
        )
    }

    private fun parseRound(o: JSONObject): Round? {
        val startsAt = time(o.optString("starts_at")) ?: return null
        return Round(
            name = o.optString("name").trim(),
            categories = strings(o.optJSONArray("categories")),
            disciplines = strings(o.optJSONArray("disciplines")),
            kind = o.optString("kind"),
            startsAt = startsAt,
            endsAt = time(o.optString("ends_at")) ?: startsAt,
            scheduleStatus = o.optString("schedule_status"),
            streamUrl = o.optStringOrNull("stream_url"),
        )
    }

    private fun time(s: String?): Instant? =
        if (s.isNullOrBlank()) null else runCatching { OffsetDateTime.parse(s).toInstant() }.getOrNull()

    private fun strings(arr: JSONArray?): List<String> =
        if (arr == null) emptyList() else (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
}
