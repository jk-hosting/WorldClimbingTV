package com.jk.worldclimbingtv.data

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

data class Season(val year: Int, val events: List<Event>)

data class Event(
    val id: Int,
    val season: Int,
    val name: String,
    val league: String,
    val location: String,
    val countryName: String?,
    /** IOC country code from the feed ("SUI", "USA"); every feed generation has it. */
    val countryCode: String?,
    val disciplines: List<String>,
    val startsAt: Instant,
    val endsAt: Instant,
    val zone: ZoneId?,
    val rounds: List<Round>,
) {
    /** "Bern, Switzerland" for both feed generations (older ones already include the country). */
    val place: String
        get() = if (countryName.isNullOrBlank() || location.contains(countryName, ignoreCase = true)) location
        else "$location, $countryName"

    val isParaclimbing: Boolean get() = league.contains("para", ignoreCase = true)

    /** Rounds grouped into what can actually be watched: one card per stream (several rounds often
     *  share one broadcast), plus one card per round that has no stream. */
    val broadcasts: List<Broadcast> by lazy { buildBroadcasts(this) }

    /** Artwork for the event: the thumbnail of its last streamed round (usually a final). */
    val artworkVideoId: String? get() = broadcasts.lastOrNull { it.videoId != null }?.videoId

    /** Backdrop candidates, final first: if one round's video has no image, the next one is used. */
    val artworkUrls: List<String>
        get() = Thumbs.heroTiers(broadcasts.mapNotNull { it.videoId }.distinct().reversed().take(8))

    val key: String get() = "$season-$id"
}

data class Round(
    val name: String,
    val categories: List<String>,
    val disciplines: List<String>,
    val kind: String,
    val startsAt: Instant,
    val endsAt: Instant,
    val scheduleStatus: String,
    val streamUrl: String?,
)

enum class BroadcastState { LIVE, UPCOMING, REPLAY, NO_STREAM, EXTERNAL }

data class Broadcast(
    val key: String,
    val event: Event,
    val rounds: List<Round>,
    val title: String,
    val startsAt: Instant,
    val endsAt: Instant,
    val videoId: String?,
    val externalUrl: String?,
) {
    val disciplines: List<String> get() = rounds.flatMap { it.disciplines }.distinct()
    val isEstimated: Boolean get() = rounds.all { it.scheduleStatus == "estimated" }

    fun state(now: Instant = Instant.now()): BroadcastState = when {
        videoId == null && externalUrl != null -> BroadcastState.EXTERNAL
        now.isBefore(startsAt.minus(LIVE_LEAD)) -> BroadcastState.UPCOMING
        videoId != null && !now.isAfter(endsAt.plus(LIVE_TAIL)) -> BroadcastState.LIVE
        videoId != null -> BroadcastState.REPLAY
        now.isBefore(endsAt) -> BroadcastState.UPCOMING
        else -> BroadcastState.NO_STREAM
    }

    val isPlayable: Boolean get() = videoId != null

    companion object {
        private val LIVE_LEAD: Duration = Duration.ofMinutes(15)
        private val LIVE_TAIL: Duration = Duration.ofMinutes(30)
    }
}

private val YOUTUBE_ID = Regex("""(?:youtu\.be/|[?&]v=|/live/|/embed/|/shorts/)([A-Za-z0-9_-]{11})""")

fun youTubeId(url: String?): String? = url?.let { YOUTUBE_ID.find(it)?.groupValues?.get(1) }

private fun buildBroadcasts(event: Event): List<Broadcast> {
    val groups = LinkedHashMap<String, MutableList<Round>>()
    for (round in event.rounds.sortedBy { it.startsAt }) {
        val id = youTubeId(round.streamUrl)
        val key = when {
            id != null -> "yt:$id"
            !round.streamUrl.isNullOrBlank() -> "ext:${round.streamUrl}"
            else -> "round:${round.name}:${round.startsAt.epochSecond}"
        }
        groups.getOrPut(key) { mutableListOf() }.add(round)
    }
    return groups.map { (key, rounds) ->
        val url = rounds.first().streamUrl
        val id = youTubeId(url)
        Broadcast(
            key = "${event.key}:$key",
            event = event,
            rounds = rounds,
            title = mergeTitles(rounds.map { it.name }),
            startsAt = rounds.minOf { it.startsAt },
            endsAt = rounds.maxOf { it.endsAt },
            videoId = id,
            externalUrl = if (id == null && !url.isNullOrBlank()) url else null,
        )
    }
}

private val CATEGORY_PREFIXES = listOf("Men's & Women's ", "Women's & Men's ", "Men's ", "Women's ")

/** "Men's Boulder Final" + "Women's Boulder Final" -> "Men's & Women's Boulder Final". */
internal fun mergeTitles(names: List<String>): String {
    val distinct = names.distinct()
    if (distinct.size == 1) return distinct.first()
    val split = distinct.map { name ->
        val prefix = CATEGORY_PREFIXES.firstOrNull { name.startsWith(it) }
        if (prefix == null) null else name.removePrefix(prefix)
    }
    if (split.all { it != null } && split.map { it!!.lowercase() }.distinct().size == 1) {
        return "Men's & Women's ${split.first()}"
    }
    return distinct.joinToString(" + ")
}

object Thumbs {
    /** 4:3 with letterbox bars; cropped to 16:9 it is exactly the frame. Always exists. */
    fun card(videoId: String) = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    /** Card images, sharpest first: 640×480 (cropped to its 640×360 frame), else 480×360. */
    fun cardUrls(videoId: String) = listOf("https://i.ytimg.com/vi/$videoId/sddefault.jpg", card(videoId))

    /** Hero backdrop: 1280×720 when YouTube has it, else 640×480, else the card image. */
    fun hero(videoId: String) = heroTiers(listOf(videoId))

    /**
     * Backdrop candidates for several videos (preferred first), best resolution first across all
     * of them: every video's 1280×720 image is tried before any 640×480 one, and those before any
     * 480×360. A sharp image of another round beats a blurry one of the final.
     */
    fun heroTiers(videoIds: List<String>): List<String> =
        listOf("maxresdefault", "sddefault", "hqdefault").flatMap { q -> videoIds.map { "https://i.ytimg.com/vi/$it/$q.jpg" } }
}
