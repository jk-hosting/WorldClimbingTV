package com.jk.worldclimbingtv.playback

import android.content.Context
import android.media.MediaCodecList
import android.os.Build
import android.os.Handler
import com.example.beam.dav1d.Dav1dLibrary
import com.example.beam.dav1d.Dav1dVideoRenderer
import com.google.android.exoplayer2.DefaultRenderersFactory
import com.google.android.exoplayer2.Renderer
import com.google.android.exoplayer2.drm.DrmSessionManager
import com.google.android.exoplayer2.drm.FrameworkMediaCrypto
import com.google.android.exoplayer2.mediacodec.MediaCodecInfo
import com.google.android.exoplayer2.mediacodec.MediaCodecSelector
import com.google.android.exoplayer2.source.dash.manifest.DashManifest
import com.google.android.exoplayer2.source.sabr.manifest.SabrManifest
import com.google.android.exoplayer2.util.MimeTypes
import com.google.android.exoplayer2.video.VideoRendererEventListener
import com.google.android.exoplayer2.source.dash.manifest.AdaptationSet as DashSet
import com.google.android.exoplayer2.source.dash.manifest.Period as DashPeriod
import com.google.android.exoplayer2.source.sabr.manifest.AdaptationSet as SabrSet
import com.google.android.exoplayer2.source.sabr.manifest.Period as SabrPeriod

/** How this device can play AV1. */
enum class Av1Support {
    /** A hardware decoder: AV1 is always used, there is nothing to set. */
    Hardware,
    /** Only the bundled dav1d decoder (the 2015 SHIELD): off unless turned on in the player. */
    Software,
    None;

    companion object {
        val device: Av1Support by lazy {
            when {
                hardwareDecoders.isNotEmpty() -> Hardware
                Dav1dLibrary.isAvailable() -> Software
                else -> None
            }
        }

        /** Names of the hardware AV1 decoders that manage at least 1080p. */
        val hardwareDecoders: Set<String> by lazy {
            runCatching {
                MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
                    !info.isEncoder && isHardware(info) &&
                        info.supportedTypes.any { it.equals(MimeTypes.VIDEO_AV1, ignoreCase = true) } &&
                        info.getCapabilitiesForType(MimeTypes.VIDEO_AV1).videoCapabilities?.isSizeSupported(1920, 1080) == true
                }.map { it.name }.toSet()
            }.getOrDefault(emptySet())
        }

        private fun isHardware(info: android.media.MediaCodecInfo): Boolean =
            if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated
            else SOFTWARE_PREFIXES.none { info.name.startsWith(it, ignoreCase = true) }

        private val SOFTWARE_PREFIXES = listOf("OMX.google.", "c2.android.", "c2.google.", "OMX.ffmpeg.")
    }
}

/** AV1 on the hardware decoders only: Android's own software one (libgav1) is far too slow. */
object HardwareAv1CodecSelector : MediaCodecSelector {
    override fun getDecoderInfos(
        mimeType: String, requiresSecureDecoder: Boolean, requiresTunnelingDecoder: Boolean
    ): List<MediaCodecInfo> {
        val infos = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
        return if (mimeType == MimeTypes.VIDEO_AV1) infos.filter { it.name in Av1Support.hardwareDecoders } else infos
    }

    override fun getPassthroughDecoderInfo(): MediaCodecInfo? =
        MediaCodecSelector.DEFAULT.passthroughDecoderInfo
}

/** The stock renderers, plus dav1d for AV1 on devices without hardware for it. */
class AppRenderersFactory(context: Context, private val softwareAv1: () -> Boolean) : DefaultRenderersFactory(context) {

    init {
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_OFF)
        setMediaCodecSelector(HardwareAv1CodecSelector)
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        drmSessionManager: DrmSessionManager<FrameworkMediaCrypto>?,
        playClearSamplesWithoutKeys: Boolean,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        super.buildVideoRenderers(
            context, extensionRendererMode, mediaCodecSelector, drmSessionManager, playClearSamplesWithoutKeys,
            enableDecoderFallback, eventHandler, eventListener, allowedVideoJoiningTimeMs, out
        )
        if (Av1Support.device == Av1Support.Software) {
            out.add(
                Dav1dVideoRenderer(
                    allowedVideoJoiningTimeMs, eventHandler, eventListener,
                    MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY, softwareAv1
                )
            )
        }
    }
}

/**
 * The engine lists AV1 in the same group as H.264 (both are MP4). ExoPlayer hands a whole group to
 * one renderer and adapts within one codec, so AV1 gets a group of its own.
 */
fun SabrManifest.withAv1Apart(): SabrManifest = apply {
    @Suppress("UNCHECKED_CAST")
    val list = periods as MutableList<SabrPeriod>
    for (i in list.indices) {
        val p = list[i]
        var nextId = (p.adaptationSets.maxOfOrNull { it.id } ?: 0) + 1
        val sets = p.adaptationSets.flatMap { s ->
            val (av1, other) = s.representations.partition { it.format.sampleMimeType == MimeTypes.VIDEO_AV1 }
            if (av1.isEmpty() || other.isEmpty()) listOf(s)
            else listOf(SabrSet(s.id, s.type, other), SabrSet(nextId++, s.type, av1))
        }
        if (sets.size != p.adaptationSets.size) list[i] = SabrPeriod(p.id, p.startMs, sets)
    }
}

fun DashManifest.withAv1Apart(): DashManifest {
    var split = false
    val periods = (0 until periodCount).map { getPeriod(it) }.map { p ->
        var nextId = (p.adaptationSets.maxOfOrNull { it.id } ?: 0) + 1
        val sets = p.adaptationSets.flatMap { s ->
            val (av1, other) = s.representations.partition { it.format.sampleMimeType == MimeTypes.VIDEO_AV1 }
            if (av1.isEmpty() || other.isEmpty()) listOf(s)
            else {
                split = true
                listOf(
                    DashSet(s.id, s.type, other, s.accessibilityDescriptors, s.supplementalProperties),
                    DashSet(nextId++, s.type, av1, s.accessibilityDescriptors, s.supplementalProperties),
                )
            }
        }
        DashPeriod(p.id, p.startMs, sets, p.eventStreams)
    }
    if (!split) return this
    return DashManifest(
        availabilityStartTimeMs, durationMs, minBufferTimeMs, dynamic, minUpdatePeriodMs, timeShiftBufferDepthMs,
        suggestedPresentationDelayMs, publishTimeMs, programInformation, utcTiming, location, visitorCookie, periods
    )
}
