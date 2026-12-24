package com.jk.worldclimbingtv.playback

import com.google.android.exoplayer2.Format
import com.google.android.exoplayer2.source.TrackGroup
import com.google.android.exoplayer2.util.MimeTypes

/**
 * YouTube's high-bitrate 1080p ("1080p Premium", itag 616): VP9 at about twice the usual bitrate,
 * listed for some replays, and only in their HLS playlist.
 */
object HighBitrate {

    private class Variant(val info: String, val url: String) {
        val bandwidth = Regex("[:,]BANDWIDTH=(\\d+)").find(info)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val height = Regex("RESOLUTION=\\d+x(\\d+)").find(info)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val videoCodec = Regex("CODECS=\"([^\"]*)\"").find(info)?.groupValues?.get(1).orEmpty()
            .split(',').map { it.trim() }.firstOrNull { it.startsWith("vp09") || it.startsWith("vp9") }
        val itag = Regex("/itag/(\\d+)").find(url)?.groupValues?.get(1)
        val sdr = Regex("VIDEO-RANGE=([A-Z]+)").find(info)?.groupValues?.get(1).let { it == null || it == "SDR" }

        fun attribute(name: String): String? = Regex("[:,]($name=[^,]*)").find(info)?.groupValues?.get(1)
    }

    /**
     * A playlist with only the high-bitrate video of [master], or null when it has none. Everything
     * else in it (the usual qualities, audio, captions) already comes with the normal stream.
     */
    fun only(master: String): String? {
        val lines = master.lines().map { it.trim() }
        val variants = lines.indices
            .filter { lines[it].startsWith("#EXT-X-STREAM-INF:") }
            .mapNotNull { i -> lines.drop(i + 1).firstOrNull { it.isNotEmpty() }?.takeIf { it.startsWith("https://") }?.let { Variant(lines[i], it) } }
            .filter { it.height == 1080 && it.videoCodec != null && it.sdr }
            .sortedByDescending { it.bandwidth }
            // Listed once per audio quality.
            .distinctBy { it.itag ?: it.url }
        val best = variants.firstOrNull() ?: return null
        val usual = variants.getOrNull(1)
        val high = best.itag == PREMIUM_ITAG || (usual != null && best.bandwidth >= usual.bandwidth * 1.25)
        if (!high || best.bandwidth <= 0) return null
        val attributes = listOfNotNull(
            "BANDWIDTH=${best.bandwidth}",
            best.attribute("AVERAGE-BANDWIDTH"),
            "CODECS=\"${best.videoCodec}\"",
            best.attribute("RESOLUTION"),
            best.attribute("FRAME-RATE"),
        )
        return "#EXTM3U\n#EXT-X-INDEPENDENT-SEGMENTS\n#EXT-X-STREAM-INF:${attributes.joinToString(",")}\n${best.url}\n"
    }

    private const val PREMIUM_ITAG = "616"
}

/** The one-track group [HighBitrate.only] ends up as (live HLS streams list several). */
val TrackGroup.isHighBitrate: Boolean
    get() = length == 1 && getFormat(0).isHlsVideo

private val Format.isHlsVideo: Boolean
    get() = containerMimeType == MimeTypes.APPLICATION_M3U8 && height > 0
