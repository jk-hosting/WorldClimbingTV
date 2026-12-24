package com.jk.worldclimbingtv.playback

import android.util.Pair
import android.view.Display
import com.google.android.exoplayer2.RendererCapabilities
import com.google.android.exoplayer2.source.TrackGroup
import com.google.android.exoplayer2.source.TrackGroupArray
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector
import com.google.android.exoplayer2.trackselection.TrackSelection
import com.google.android.exoplayer2.util.MimeTypes
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Picks the VP9 renditions when a stream has them. ExoPlayer adapts within the first video group
 * that has adaptive tracks, and SmartTube's DASH parser lists the MP4 (H.264) group first, so every
 * video played in H.264: capped at 1080p and softer at the same bitrate. The SHIELD decodes VP9
 * in hardware up to 4K60 (SmartTube's default there is VP9 too). Streams without VP9, or a device
 * that can't decode it, fall back to the next group as before. Picks made in the Quality menu
 * (overrides) are untouched.
 *
 * Also keeps to the normal audio when YouTube offers a "voice boost" copy of it next to it: same
 * language and bitrate, so ExoPlayer could pick either (SmartTube avoids it in its app layer).
 */
class PreferVp9TrackSelector(factory: TrackSelection.Factory) : DefaultTrackSelector(factory) {

    override fun selectVideoTrack(
        groups: TrackGroupArray,
        formatSupports: Array<IntArray>,
        mixedMimeTypeAdaptationSupports: Int,
        params: DefaultTrackSelector.Parameters,
        enableAdaptiveTrackSelection: Boolean,
    ): TrackSelection.Definition? {
        val order = (0 until groups.length).sortedBy { if (isVp9(groups[it])) 0 else 1 }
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

    private fun isHandled(support: Int): Boolean =
        (support and RendererCapabilities.FORMAT_SUPPORT_MASK) == RendererCapabilities.FORMAT_HANDLED

    private fun isVp9(group: TrackGroup): Boolean =
        (0 until group.length).any { group.getFormat(it).sampleMimeType == MimeTypes.VIDEO_VP9 }
}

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
