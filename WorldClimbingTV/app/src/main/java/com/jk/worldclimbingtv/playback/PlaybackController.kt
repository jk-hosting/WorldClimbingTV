package com.jk.worldclimbingtv.playback

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.DefaultRenderersFactory
import com.google.android.exoplayer2.ExoPlaybackException
import com.google.android.exoplayer2.ExoPlayerFactory
import com.google.android.exoplayer2.Format
import com.google.android.exoplayer2.PlaybackParameters
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.RendererCapabilities
import com.google.android.exoplayer2.SimpleExoPlayer
import com.google.android.exoplayer2.SeekParameters
import com.google.android.exoplayer2.mediacodec.MediaCodecInfo
import com.google.android.exoplayer2.mediacodec.MediaCodecSelector
import com.google.android.exoplayer2.source.TrackGroupArray
import com.google.android.exoplayer2.source.sabr.manifest.SabrManifest
import com.google.android.exoplayer2.source.sabr.parser.exceptions.PoTokenError
import com.google.android.exoplayer2.source.sabr.parser.exceptions.SabrReloadPlayerError
import com.google.android.exoplayer2.trackselection.AdaptiveTrackSelection
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter
import com.google.android.exoplayer2.trackselection.TrackSelectionArray
import com.google.android.exoplayer2.upstream.HttpDataSource
import com.google.android.exoplayer2.util.MimeTypes
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemStoryboard
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import com.jk.worldclimbingtv.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** One choice in the player's settings panel. */
data class TrackOption(val label: String, val detail: String?, val selected: Boolean, val apply: () -> Unit)

/**
 * Owns the ExoPlayer instance for one player screen. Mirrors SmartTube's ErrorFixerController:
 * a fatal playback error, or a stall that never turns into one (SABR streams only get about a
 * minute without an attested poToken at the start of playback, so a seek or a resume can stop
 * receiving media without any error being thrown), refreshes what the problem points at (player
 * response, poToken or client, cached format info) and resumes at the same position, up to
 * [MAX_RELOADS] times in a row.
 */
class PlaybackController(private val context: Context, private val scope: CoroutineScope) {

    sealed class Status {
        data object Loading : Status()
        data object Playing : Status()
        data class Waiting(val message: String) : Status()
        data class Failed(val message: String, val kind: FailKind = FailKind.Error) : Status()
    }

    var status by mutableStateOf<Status>(Status.Loading)
        private set
    var isLive by mutableStateOf(false)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(true)
        private set
    var isEnded by mutableStateOf(false)
        private set
    var sourceKind by mutableStateOf<String?>(null)
        private set
    var storyboard by mutableStateOf<MediaItemStoryboard?>(null)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    /** Bumped whenever the available or selected tracks change, so menus recompute. */
    var tracksVersion by mutableIntStateOf(0)
        private set
    /** The current video has shown its first frame (the player hides its loading poster then). */
    var hasFirstFrame by mutableStateOf(false)
        private set

    // Adaptive quality: steps up after 5 s of buffer (default 10) and spends 80% of the measured
    // bandwidth (default 75%); with the larger buffer that settles on a higher quality sooner.
    private val trackSelector = PreferVp9TrackSelector(
        AdaptiveTrackSelection.Factory(5_000, 25_000, 25_000, 0.8f)
    ).apply {
        setParameters(
            buildUponParameters()
                // Never pick a resolution above what the TV can show.
                .setViewportSizeToPhysicalDisplaySize(context, true)
                // Captions only when chosen in the player (no auto-selected "default" tracks).
                .setDisabledTextTrackSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED)
        )
    }

    private val prefs = context.getSharedPreferences("player", Context.MODE_PRIVATE)
    private val loadControl = BufferLoadControl(BufferSize.from(prefs.getString(PREF_BUFFER, null)))

    /** How far ahead the player loads (settings panel); applies at once and is remembered. */
    var bufferSize by mutableStateOf(loadControl.size)
        private set

    val player: SimpleExoPlayer = ExoPlayerFactory.newSimpleInstance(
        context,
        DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            .setMediaCodecSelector(NoAv1CodecSelector),
        trackSelector,
        loadControl,
        null,
        bandwidthMeter(context, prefs),
    )

    var videoId: String? = null
        private set
    private var loadJob: Job? = null
    private var reloads = 0
    private var watchdog: Job? = null
    /** Audio language picked when a stream's tracks arrive: English on every start, or what was
     *  chosen in the player for the current video (kept across automatic reloads). */
    private var wantedAudio = DEFAULT_AUDIO_LANGUAGE
    private var audioPending = false
    /** When the current stretch of buffering (with play requested) started; 0 when not stalled. */
    private var stallSinceMs = 0L

    init {
        player.addVideoListener(object : com.google.android.exoplayer2.video.VideoListener {
            override fun onRenderedFirstFrame() {
                hasFirstFrame = true
            }
        })
        player.addListener(object : Player.EventListener {
            override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
                isEnded = playbackState == Player.STATE_ENDED
                if (playbackState == Player.STATE_READY) {
                    status = Status.Playing
                    reloads = 0
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onTracksChanged(trackGroups: TrackGroupArray, trackSelections: TrackSelectionArray) {
                if (audioPending) applyWantedAudio()
                tracksVersion++
            }

            override fun onPlayerError(error: ExoPlaybackException) {
                recover(error)
            }
        })
        watchdog = scope.launch {
            while (true) {
                delay(WATCH_INTERVAL_MS)
                checkStall()
            }
        }
    }

    /** Buffering that goes on too long: SABR's unthrown error (poToken / reload) or a hung load. */
    private fun checkStall() {
        val stalled = videoId != null && loadJob?.isActive != true &&
            status !is Status.Failed && status !is Status.Waiting &&
            player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
        if (!stalled) {
            stallSinceMs = 0
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (stallSinceMs == 0L) {
            stallSinceMs = now
            return
        }
        val waited = now - stallSinceMs
        val sabrError = (player.currentManifest as? SabrManifest)?.unthrownError
        if ((sabrError != null && waited >= SABR_STALL_MS) || waited >= STALL_MS) recover(sabrError)
    }

    /**
     * Refreshes what [error] points at, then reloads the stream where it stopped:
     * SABR reload request → re-fetch the player response with its token; poToken error or HTTP 403
     * → fresh poToken, else the next client; anything else → drop the cached format info (otherwise
     * the reload reuses the same expired session).
     */
    private fun recover(error: Throwable?) {
        val id = videoId ?: return
        stallSinceMs = 0
        // SABR may never deliver the tail of the last segment: treat a failure at the very end as the end.
        val duration = player.duration
        if (!isLive && duration != C.TIME_UNSET && duration > 0 && duration - player.currentPosition < END_TOLERANCE_MS) {
            player.playWhenReady = false
            isEnded = true
            return
        }
        if (reloads >= MAX_RELOADS) {
            val cause = error.causes().lastOrNull()
            status = Status.Failed(
                cause?.message ?: error?.message ?: "The stream stopped loading.",
                if (!Net.isOnline(context) || Net.isConnectionError(error)) FailKind.Offline else FailKind.Error,
            )
            return
        }
        reloads++
        val service = YouTubeServiceManager.instance()
        val reload = error.causes().filterIsInstance<SabrReloadPlayerError>().firstOrNull()
        when {
            reload != null -> service.reloadPlayerResponse(id, reload.reloadPlaybackToken)
            error.causes().any {
                it is PoTokenError || (it is HttpDataSource.InvalidResponseCodeException && it.responseCode == 403)
            } -> service.switchNextClient()
            else -> service.invalidateFormatCache()
        }
        load(id, if (isLive) C.TIME_UNSET else player.currentPosition, showLoading = false)
    }

    private fun Throwable?.causes(): Sequence<Throwable> =
        generateSequence(this) { t -> t.cause?.takeIf { it !== t } }.take(8)

    /** Starts [id]; [startAtMs] resumes a replay where it was left. */
    fun play(id: String, startAtMs: Long = C.TIME_UNSET) {
        com.jk.worldclimbingtv.Startup.stopPrefetch()
        reloads = 0
        wantedAudio = DEFAULT_AUDIO_LANGUAGE
        isEnded = false
        hasFirstFrame = false
        storyboard = null
        load(id, startAtMs, showLoading = true)
    }

    /** From the error panel: fresh format info, same position. */
    fun retry() {
        val id = videoId ?: return
        YouTubeServiceManager.instance().invalidateFormatCache()
        play(id, if (isLive) C.TIME_UNSET else player.currentPosition)
    }

    private fun load(id: String, resumeAtMs: Long, showLoading: Boolean) {
        videoId = id
        loadJob?.cancel()
        if (showLoading) {
            status = Status.Loading
            player.stop(true)
        }
        if (!Net.isOnline(context)) {
            status = Status.Failed("The Shield isn't connected to the internet.", FailKind.Offline)
            return
        }
        loadJob = scope.launch {
            val result = try {
                withContext(Dispatchers.IO) { StreamResolver.resolve(context, id) }
            } catch (e: Throwable) {
                if (videoId == id) {
                    status = Status.Failed(
                        e.message ?: "Couldn't load the stream.",
                        if (Net.isConnectionError(e) || !Net.isOnline(context)) FailKind.Offline else FailKind.Error,
                    )
                }
                return@launch
            }
            if (videoId != id) return@launch
            when (result) {
                is StreamResolver.Result.Ready -> {
                    isLive = result.live
                    sourceKind = result.kind
                    storyboard = result.storyboard
                    audioPending = true
                    // Replays seek to the nearest keyframe: playback resumes from the segment start
                    // instead of decoding up to the exact frame (quicker after a seek or resume).
                    player.setSeekParameters(if (result.live) SeekParameters.DEFAULT else SeekParameters.CLOSEST_SYNC)
                    player.prepare(result.source, true, true)
                    if (resumeAtMs != C.TIME_UNSET && resumeAtMs > 0) player.seekTo(resumeAtMs)
                    player.playWhenReady = true
                }
                is StreamResolver.Result.NotStarted -> {
                    // Upcoming live stream: check again every 30 s, as SmartTube does.
                    status = Status.Waiting(result.message)
                    delay(30_000)
                    load(id, resumeAtMs, showLoading = false)
                }
                is StreamResolver.Result.Unplayable -> status = Status.Failed(
                    result.message,
                    when {
                        BOT_WORDS.any { result.message.contains(it, ignoreCase = true) } -> FailKind.BotCheck
                        REGION_WORDS.any { result.message.contains(it, ignoreCase = true) } -> FailKind.Region
                        result.message.startsWith("YouTube didn't answer") ->
                            if (Net.isOnline(context)) FailKind.Error else FailKind.Offline
                        else -> FailKind.Unavailable
                    },
                )
            }
        }
    }

    fun togglePlayPause() {
        if (isEnded) {
            player.seekTo(0)
            player.playWhenReady = true
        } else {
            player.playWhenReady = !player.playWhenReady
        }
    }

    fun seekTo(positionMs: Long) {
        if (!player.isCurrentWindowSeekable) return
        val duration = player.duration
        var target = positionMs.coerceAtLeast(0)
        if (duration != C.TIME_UNSET && target > duration) target = duration
        player.seekTo(target)
    }

    fun seekBy(deltaMs: Long) = seekTo(player.currentPosition + deltaMs)

    fun seekToLiveEdge() {
        player.seekToDefaultPosition()
    }

    fun setPlaybackSpeed(value: Float) {
        speed = value
        player.setPlaybackParameters(PlaybackParameters(value, 1f))
    }

    fun release() {
        loadJob?.cancel()
        watchdog?.cancel()
        // Next launch starts from this connection's measured speed instead of a guess.
        sharedMeter?.bitrateEstimate?.takeIf { it > 0 }?.let { prefs.edit().putLong(PREF_BITRATE, it).apply() }
        player.release()
    }

    // ---- Tracks ----------------------------------------------------------------------------------

    private fun renderer(type: Int): Int? {
        val info = trackSelector.currentMappedTrackInfo ?: return null
        return (0 until info.rendererCount).firstOrNull {
            info.getRendererType(it) == type && info.getTrackGroups(it).length > 0
        }
    }

    private fun supported(r: Int, g: Int, t: Int): Boolean =
        trackSelector.currentMappedTrackInfo?.getTrackSupport(r, g, t) == RendererCapabilities.FORMAT_HANDLED

    private fun selectedFormat(r: Int): Format? = player.currentTrackSelections.get(r)?.selectedFormat

    private fun selectedGroup(r: Int, groups: TrackGroupArray): Int {
        val group = player.currentTrackSelections.get(r)?.trackGroup ?: return -1
        return groups.indexOf(group)
    }

    private fun update(block: DefaultTrackSelector.ParametersBuilder.() -> Unit) {
        trackSelector.setParameters(trackSelector.buildUponParameters().apply(block))
        tracksVersion++
    }

    /** "Auto" plus one entry per resolution (the playing codec preferred). */
    fun videoOptions(): List<TrackOption> {
        val info = trackSelector.currentMappedTrackInfo ?: return emptyList()
        val r = renderer(C.TRACK_TYPE_VIDEO) ?: return emptyList()
        val groups = info.getTrackGroups(r)
        val override = trackSelector.parameters.getSelectionOverride(r, groups)
        val playingGroup = selectedGroup(r, groups)
        val byLabel = LinkedHashMap<String, Pair<Int, Int>>()
        val candidates = buildList {
            for (g in 0 until groups.length) for (t in 0 until groups[g].length) {
                if (supported(r, g, t)) add(Triple(g, t, groups[g].getFormat(t)))
            }
        }.sortedWith(compareByDescending<Triple<Int, Int, Format>> { it.third.height }
            .thenByDescending { it.third.frameRate }
            .thenBy { if (it.first == playingGroup) 0 else 1 })
        for ((g, t, f) in candidates) {
            if (f.height <= 0) continue
            val label = resolutionLabel(f)
            if (label !in byLabel) byLabel[label] = g to t
        }
        val current = selectedFormat(r)
        val auto = TrackOption(
            "Auto",
            current?.let { resolutionLabel(it) },
            override == null,
        ) { update { clearSelectionOverrides(r) } }
        return listOf(auto) + byLabel.map { (label, gt) ->
            val (g, t) = gt
            TrackOption(label, codecName(groups[g].getFormat(t)), override != null && override.groupIndex == g && override.containsTrack(t)) {
                update { setSelectionOverride(r, groups, DefaultTrackSelector.SelectionOverride(g, t)) }
            }
        }
    }

    /** One entry per audio language. */
    fun audioOptions(): List<TrackOption> {
        val info = trackSelector.currentMappedTrackInfo ?: return emptyList()
        val r = renderer(C.TRACK_TYPE_AUDIO) ?: return emptyList()
        val groups = info.getTrackGroups(r)
        val override = trackSelector.parameters.getSelectionOverride(r, groups)
        val activeGroup = override?.groupIndex ?: selectedGroup(r, groups)
        val currentMime = selectedFormat(r)?.sampleMimeType
        val byLanguage = LinkedHashMap<String, Int>()
        for (g in 0 until groups.length) {
            val tracks = (0 until groups[g].length).filter { supported(r, g, it) }
            if (tracks.isEmpty()) continue
            val f = groups[g].getFormat(tracks.first())
            val name = AudioLanguage.parse(f)?.displayName ?: languageName(f.language, f.label) ?: "Track ${g + 1}"
            val existing = byLanguage[name]
            // Same language in several codecs: keep the group matching the playing codec.
            if (existing == null || (f.sampleMimeType == currentMime && existing != activeGroup)) byLanguage[name] = g
        }
        if (byLanguage.size <= 1 && override == null) {
            return byLanguage.keys.map { TrackOption(it, null, true) {} }
        }
        return byLanguage.map { (name, g) ->
            val tracks = groups[g].withoutVoiceBoost((0 until groups[g].length).filter { supported(r, g, it) }).toIntArray()
            TrackOption(name, null, g == activeGroup) {
                wantedAudio = AudioLanguage.parse(groups[g].getFormat(tracks.first()))?.code ?: wantedAudio
                update { setSelectionOverride(r, groups, DefaultTrackSelector.SelectionOverride(g, *tracks)) }
            }
        }
    }

    /**
     * Streams with several audio languages (YouTube dubs, including auto-dubbed tracks): play
     * [wantedAudio], preferring its original track and the codec already playing. Streams without
     * that language keep the default choice.
     */
    private fun applyWantedAudio() {
        val info = trackSelector.currentMappedTrackInfo ?: return
        val r = renderer(C.TRACK_TYPE_AUDIO) ?: return
        audioPending = false
        val groups = info.getTrackGroups(r)
        val candidates = (0 until groups.length).mapNotNull { g ->
            val tracks = groups[g].withoutVoiceBoost((0 until groups[g].length).filter { supported(r, g, it) })
            if (tracks.isEmpty()) null else Triple(g, tracks.toIntArray(), groups[g].getFormat(tracks.first()))
        }
        if (candidates.size <= 1) return
        val currentMime = selectedFormat(r)?.sampleMimeType
        val pick = candidates
            .mapNotNull { c -> AudioLanguage.parse(c.third)?.takeIf { it.code == wantedAudio }?.let { c to it } }
            .minWithOrNull(compareBy(
                { it.second.rank },                                        // original, dubbed, auto-dubbed
                { if (it.first.third.sampleMimeType == currentMime) 0 else 1 },
            ))?.first ?: return
        if (selectedGroup(r, groups) == pick.first) return
        update { setSelectionOverride(r, groups, DefaultTrackSelector.SelectionOverride(pick.first, *pick.second)) }
    }

    /** "Off" plus every caption track. */
    fun captionOptions(): List<TrackOption> {
        val info = trackSelector.currentMappedTrackInfo ?: return emptyList()
        val r = renderer(C.TRACK_TYPE_TEXT) ?: return emptyList()
        val groups = info.getTrackGroups(r)
        val params = trackSelector.parameters
        val disabled = params.getRendererDisabled(r)
        val override = params.getSelectionOverride(r, groups)
        val playing = selectedGroup(r, groups)
        val active = if (disabled) -1 else override?.groupIndex ?: playing
        val off = TrackOption("Off", null, active < 0) {
            update { setRendererDisabled(r, true).clearSelectionOverrides(r) }
        }
        val options = (0 until groups.length).mapNotNull { g ->
            val t = (0 until groups[g].length).firstOrNull { supported(r, g, it) } ?: return@mapNotNull null
            val f = groups[g].getFormat(t)
            TrackOption(languageName(f.language, f.label) ?: "Captions ${g + 1}", null, g == active) {
                update { setRendererDisabled(r, false).setSelectionOverride(r, groups, DefaultTrackSelector.SelectionOverride(g, t)) }
            }
        }
        return listOf(off) + options
    }

    val captionsOn: Boolean
        get() {
            val r = renderer(C.TRACK_TYPE_TEXT) ?: return false
            return !trackSelector.parameters.getRendererDisabled(r) && selectedFormat(r) != null
        }

    /** Highest frame rate of the video renditions being played (for refresh-rate matching). */
    fun contentFrameRate(): Float? {
        val r = renderer(C.TRACK_TYPE_VIDEO) ?: return null
        val group = player.currentTrackSelections.get(r)?.trackGroup ?: return null
        return (0 until group.length).map { group.getFormat(it).frameRate }.filter { it > 0f }.maxOrNull()
    }

    fun bufferOptions(): List<TrackOption> = BufferSize.values().map { s ->
        TrackOption(s.label, s.detail, s == bufferSize) { setBuffer(s) }
    }

    fun setBuffer(s: BufferSize) {
        loadControl.setSize(s)
        bufferSize = s
        prefs.edit().putString(PREF_BUFFER, s.name).apply()
    }

    fun speedOptions(): List<TrackOption> = SPEEDS.map { s ->
        TrackOption(speedLabel(s), null, s == speed) { setPlaybackSpeed(s) }
    }

    private companion object {
        const val MAX_RELOADS = 4
        const val WATCH_INTERVAL_MS = 1_000L
        /** Buffering this long while SABR reports a poToken / reload problem counts as a stall. */
        const val SABR_STALL_MS = 2_500L
        /** Buffering this long counts as a stall whatever the cause. */
        const val STALL_MS = 14_000L
        const val END_TOLERANCE_MS = 3_000L
        const val DEFAULT_AUDIO_LANGUAGE = "en"
        const val PREF_BUFFER = "buffer"
        val REGION_WORDS = listOf("country", "region", "location")
        /** YouTube's "Sign in to confirm you're not a bot": it won't serve this network anonymously. */
        val BOT_WORDS = listOf("not a bot")
        const val PREF_BITRATE = "bitrate"
        /** First-ever start: assume a fast line (about 1080p60 VP9); the meter corrects it. */
        const val INITIAL_BITRATE = 12_000_000L

        /**
         * One bandwidth meter for the whole app: what it measured on one video carries over to
         * the next (a fresh one per video started every video at a guessed speed and low quality).
         */
        @Volatile
        private var sharedMeter: DefaultBandwidthMeter? = null

        fun bandwidthMeter(context: Context, prefs: android.content.SharedPreferences): DefaultBandwidthMeter =
            sharedMeter ?: DefaultBandwidthMeter.Builder(context.applicationContext)
                .setInitialBitrateEstimate(prefs.getLong(PREF_BITRATE, INITIAL_BITRATE).coerceIn(2_000_000L, 60_000_000L))
                .build()
                .also { sharedMeter = it }
        val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    }
}

fun speedLabel(s: Float): String = if (s == 1f) "Normal" else "${s.toString().removeSuffix(".0")}×"

fun resolutionLabel(f: Format): String {
    val fps = if (f.frameRate != Format.NO_VALUE.toFloat() && f.frameRate >= 49f) f.frameRate.toInt().toString() else ""
    return "${f.height}p$fps"
}

fun codecName(f: Format?): String? {
    val codecs = f?.codecs ?: return f?.sampleMimeType?.substringAfter('/')
    return when {
        codecs.startsWith("vp9") || codecs.startsWith("vp09") -> "VP9"
        codecs.startsWith("avc") -> "H.264"
        codecs.startsWith("av01") -> "AV1"
        codecs.startsWith("hev") || codecs.startsWith("hvc") -> "HEVC"
        codecs.startsWith("opus") -> "Opus"
        codecs.startsWith("mp4a") -> "AAC"
        codecs.startsWith("ec-3") -> "Dolby Digital+"
        codecs.startsWith("ac-3") -> "Dolby Digital"
        else -> codecs.substringBefore('.').uppercase(Locale.US)
    }
}

/** "English" from "en"/"en-US"; names that are already words (e.g. "English (auto-generated)") pass through. */
fun languageName(language: String?, label: String?): String? {
    val lang = language?.takeIf { it.isNotBlank() && it != "und" }
    if (lang != null) {
        if (lang.length <= 3 || (lang.length <= 8 && lang.contains('-'))) {
            val name = Locale.forLanguageTag(lang).getDisplayName(Locale.getDefault())
            if (name.isNotBlank() && name != lang) return name.replaceFirstChar { it.uppercase() }
        }
        return lang
    }
    return label?.takeIf { it.isNotBlank() }
}

/** The 2015 SHIELD (Tegra X1) has no AV1 hardware decoder; never let ExoPlayer pick AV1. */
object NoAv1CodecSelector : MediaCodecSelector {
    override fun getDecoderInfos(
        mimeType: String, requiresSecureDecoder: Boolean, requiresTunnelingDecoder: Boolean
    ): List<MediaCodecInfo> =
        if (mimeType == MimeTypes.VIDEO_AV1) emptyList()
        else MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)

    override fun getPassthroughDecoderInfo(): MediaCodecInfo? =
        MediaCodecSelector.DEFAULT.passthroughDecoderInfo
}

/**
 * An audio track's language as the engine tags it: "en (original)", "en‐US (dubbed-auto)",
 * "de‐DE (dubbed)" (with a Unicode hyphen, U+2010, before the region), or a plain code.
 */
data class AudioLanguage(val code: String, val region: String?, val kind: String?) {
    /** Original first, then human dubs, then auto-dubbed, then anything else. */
    val rank: Int
        get() = when (kind) {
            "original" -> 0
            null, "" -> 1
            "dubbed", "secondary" -> 2
            "descriptive" -> 4
            else -> 3 // dubbed-auto
        }

    /** "English (original)", "English (US) · auto-dubbed". */
    val displayName: String
        get() {
            val name = Locale(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }
                .replaceFirstChar { it.uppercase() }
            val place = region?.let { " (${it.uppercase(Locale.ROOT)})" }.orEmpty()
            val what = when (kind) {
                null, "" -> ""
                "original" -> " · original"
                "dubbed-auto" -> " · auto-dubbed"
                else -> " · $kind"
            }
            return name + place + what
        }

    companion object {
        fun parse(f: Format): AudioLanguage? = parse(f.language) ?: parse(f.label)

        fun parse(raw: String?): AudioLanguage? {
            val s = raw?.trim()?.lowercase(Locale.ROOT)?.replace('\u2010', '-')?.replace('_', '-')
                ?.takeIf { it.isNotEmpty() } ?: return null
            val kind = Regex("\\(([^)]*)\\)").find(s)?.groupValues?.get(1)?.trim()
            val tag = s.substringBefore(' ').substringBefore('.').split('-')
            var code = tag.firstOrNull().orEmpty()
            if (code.isEmpty() || code == "und" || code == "default" || !code.all { it in 'a'..'z' }) return null
            // 3-letter codes (eng, deu, zho) to their 2-letter form.
            if (code.length == 3) {
                code = Locale.getISOLanguages().firstOrNull {
                    runCatching { Locale(it).isO3Language == code }.getOrDefault(false)
                } ?: code
            }
            val region = tag.getOrNull(1)?.takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } }
            return AudioLanguage(code, region, kind)
        }
    }
}

/** Why playback failed, for the error panel. */
enum class FailKind { Offline, Region, BotCheck, Unavailable, Error }
