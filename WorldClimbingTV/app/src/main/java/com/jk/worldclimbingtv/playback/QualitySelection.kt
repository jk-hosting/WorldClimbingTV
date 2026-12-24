package com.jk.worldclimbingtv.playback

import android.util.Pair
import android.view.Display
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.RendererCapabilities
import com.google.android.exoplayer2.source.TrackGroup
import com.google.android.exoplayer2.source.TrackGroupArray
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector
import com.google.android.exoplayer2.trackselection.TrackSelection
import com.google.android.exoplayer2.util.MimeTypes
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Picks the best renditions a stream has for this device: AV1 when it is on ([av1]), else the
 * high-bitrate 1080p when the connection keeps up with it, else VP9. ExoPlayer adapts within the first video group
 * that has adaptive tracks, and SmartTube's DASH parser lists the MP4 (H.264) group first, so every
 * video played in H.264: capped at 1080p and softer at the same bitrate. The SHIELD decodes VP9
 * in hardware up to 4K60 (SmartTube's default there is VP9 too). Streams without VP9, or a device
 * that can't decode it, fall back to the next group as before. Picks made in the Quality menu
 * (overrides) are untouched.
 *
 * Also keeps to the normal audio when YouTube offers a "voice boost" copy of it next to it: same
 * language and bitrate, so ExoPlayer could pick either (SmartTube avoids it in its app layer).
 */
class QualityTrackSelector(factory: TrackSelection.Factory) : DefaultTrackSelector(factory) {

    /** AV1 may be used: hardware for it, or the software decoder turned on. */
    @Volatile
    var av1 = false
        set(value) {
            field = value
            invalidate()
        }

    /** Auto may pick the high-bitrate version (off once the connection couldn't keep up). */
    @Volatile
    var autoHighBitrate = true
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** Auto's decision per stream: a later re-selection (captions, audio) must not flip it. */
    private var decided: kotlin.Pair<TrackGroup, Boolean>? = null

    /**
     * AV1 has its own renderer when decoded in software. ExoPlayer takes the first video renderer
     * with anything to play, and would run two at once with a Quality pick on the other: here
     * exactly one gets a track.
     */
    override fun selectAllTracks(
        info: MappedTrackInfo,
        formatSupports: Array<Array<IntArray>>,
        mixedMimeTypeAdaptationSupports: IntArray,
        params: DefaultTrackSelector.Parameters,
    ): Array<TrackSelection.Definition?> {
        val definitions = super.selectAllTracks(info, formatSupports, mixedMimeTypeAdaptationSupports, params)
        // HLS lists an ID3 track: nothing here reads it, but choosing it would download the video.
        for (r in 0 until info.rendererCount) {
            if (info.getRendererType(r) == C.TRACK_TYPE_METADATA) definitions[r] = null
        }
        val video = (0 until info.rendererCount).filter {
            info.getRendererType(it) == C.TRACK_TYPE_VIDEO && info.getTrackGroups(it).length > 0
        }
        val chosen = video.firstOrNull { params.hasSelectionOverride(it, info.getTrackGroups(it)) }
        if (chosen != null) {
            video.forEach { if (it != chosen) definitions[it] = null }
            return definitions
        }
        val groups = video.flatMap { r ->
            val list = info.getTrackGroups(r)
            (0 until list.length).map { Candidate(r, list[it], formatSupports[r][it]) }
        }.filter { it.playable }
        fun use(renderer: Int, definition: TrackSelection.Definition) {
            video.forEach { definitions[it] = null }
            definitions[renderer] = definition
        }

        if (av1) {
            val limit = params.viewportHeight
            val best = groups.filter { it.mime == MimeTypes.VIDEO_AV1 }.maxByOrNull { it.height }
            val others = groups.filter { it.mime != MimeTypes.VIDEO_AV1 }.maxOfOrNull { it.height } ?: 0
            if (best != null && minOf(best.height, limit) >= minOf(others, limit)) {
                selectVideoTrack(
                    TrackGroupArray(best.group), arrayOf(best.supports), mixedMimeTypeAdaptationSupports[best.renderer], params, true
                )?.let {
                    use(best.renderer, it)
                    return definitions
                }
            }
        }
        val high = groups.firstOrNull { it.group.isHighBitrate }
        if (high != null && autoHighBitrate && high.height <= params.viewportHeight && keepsUp(high.group)) {
            use(high.renderer, TrackSelection.Definition(high.group, 0))
        }
        return definitions
    }

    private class Candidate(val renderer: Int, val group: TrackGroup, val supports: IntArray) {
        private val tracks = (0 until group.length).filter { isHandled(supports[it]) }
        val playable = tracks.isNotEmpty()
        val height = tracks.maxOfOrNull { group.getFormat(it).height } ?: 0
        val mime: String? = group.getFormat(0).sampleMimeType
    }

    private fun keepsUp(group: TrackGroup): Boolean {
        decided?.takeIf { it.first === group }?.let { return it.second }
        val yes = bandwidthMeter.bitrateEstimate * 0.8 >= group.getFormat(0).bitrate
        decided = group to yes
        return yes
    }

    override fun selectVideoTrack(
        groups: TrackGroupArray,
        formatSupports: Array<IntArray>,
        mixedMimeTypeAdaptationSupports: Int,
        params: DefaultTrackSelector.Parameters,
        enableAdaptiveTrackSelection: Boolean,
    ): TrackSelection.Definition? {
        val order = (0 until groups.length).sortedBy {
            when {
                groups[it].isHighBitrate -> 2
                isVp9(groups[it]) -> 0
                else -> 1
            }
        }
        if (order == (0 until groups.length).toList()) {
            return super.selectVideoTrack(groups, formatSupports, mixedMimeTypeAdaptationSupports, params, enableAdaptiveTrackSelection)
        }
        // A definition refers to the group itself, not its index, so a reordered view is enough.
        val reordered = TrackGroupArray(*order.map { groups[it] }.toTypedArray())
        val supports = order.map { formatSupports[it] }.toTypedArray()
        return super.selectVideoTrack(reordered, supports, mixedMimeTypeAdaptationSupports, params, enableAdaptiveTrackSelection)
    }

    override fun selectAudioTrack(
        groups: TrackGroupArray,
        formatSupports: Array<IntArray>,
        mixedMimeTypeAdaptationSupports: Int,
        params: DefaultTrackSelector.Parameters,
        enableAdaptiveTrackSelection: Boolean,
    ): Pair<TrackSelection.Definition, AudioTrackScore>? {
        // Voice boost copies count as unsupported here, unless the language has nothing else.
        val normalLanguages = (0 until groups.length).flatMap { g ->
            (0 until groups[g].length)
                .filter { isHandled(formatSupports[g][it]) && !groups[g].getFormat(it).isVb }
                .map { groups[g].getFormat(it).language }
        }.toSet()
        val supports = Array(groups.length) { g ->
            IntArray(groups[g].length) { t ->
                val f = groups[g].getFormat(t)
                if (f.isVb && f.language in normalLanguages) RendererCapabilities.FORMAT_UNSUPPORTED_TYPE
                else formatSupports[g][t]
            }
        }
        return super.selectAudioTrack(groups, supports, mixedMimeTypeAdaptationSupports, params, enableAdaptiveTrackSelection)
    }

    private fun isVp9(group: TrackGroup): Boolean =
        (0 until group.length).any { group.getFormat(it).sampleMimeType == MimeTypes.VIDEO_VP9 }
}

private fun isHandled(support: Int): Boolean =
    (support and RendererCapabilities.FORMAT_SUPPORT_MASK) == RendererCapabilities.FORMAT_HANDLED

/** [tracks] of this audio group without the voice boost copies, unless there is nothing else. */
fun TrackGroup.withoutVoiceBoost(tracks: List<Int>): List<Int> =
    tracks.filter { !getFormat(it).isVb }.ifEmpty { tracks }

/**
 * Display mode whose refresh rate fits [fps] (same resolution as now), for smooth motion: IFSC
 * broadcasts are mostly 50 fps (or 25), which judder on the usual 60 Hz output. Exact rates
 * first (59.94 for 29.97/59.94, 50 for 25/50, 23.976 for film), then the cleaner multiple: twice
 * the frame rate below 30 fps, the frame rate itself above. Null when nothing fits.
 */
fun matchingDisplayMode(display: Display, fps: Float): Display.Mode? {
    if (fps < 10f) return null
    val current = display.mode
    data class Fit(val mode: Display.Mode, val multiple: Int, val error: Float)
    val fits = display.supportedModes
        .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
        .mapNotNull { m ->
            val ratio = m.refreshRate / fps
            val n = ratio.roundToInt()
            val error = abs(ratio - n) / n.coerceAtLeast(1)
            if (n in 1..3 && error < 0.005f) Fit(m, n, error) else null
        }
    val preferred = if (fps < 30f) 2 else 1
    return fits.minWithOrNull(
        compareBy<Fit>({ it.error > 0.0005f }, { abs(it.multiple - preferred) }, { it.error })
    )?.mode
}
