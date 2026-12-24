package com.jk.worldclimbingtv.playback

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.ParserException
import com.google.android.exoplayer2.source.MediaSource
import com.google.android.exoplayer2.source.MergingMediaSource
import com.google.android.exoplayer2.source.ProgressiveMediaSource
import com.google.android.exoplayer2.source.dash.DashMediaSource
import com.google.android.exoplayer2.source.dash.DefaultDashChunkSource
import com.google.android.exoplayer2.source.dash.manifest.DashManifestParser2
import com.google.android.exoplayer2.source.hls.HlsMediaSource
import com.google.android.exoplayer2.source.sabr.DefaultSabrChunkSource
import com.google.android.exoplayer2.source.sabr.SabrMediaSource
import com.google.android.exoplayer2.source.sabr.manifest.SabrManifestParser
import com.google.android.exoplayer2.source.sabr.parser.exceptions.SabrBackoffError
import com.google.android.exoplayer2.source.sabr.parser.exceptions.PoTokenError
import com.google.android.exoplayer2.source.sabr.parser.exceptions.SabrReloadPlayerError
import com.google.android.exoplayer2.upstream.DataSource
import com.google.android.exoplayer2.upstream.DefaultDataSourceFactory
import com.google.android.exoplayer2.ext.okhttp.OkHttpDataSourceFactory
import com.google.android.exoplayer2.upstream.DefaultLoadErrorHandlingPolicy
import com.google.android.exoplayer2.upstream.HttpDataSource
import com.google.android.exoplayer2.upstream.Loader
import com.google.android.exoplayer2.util.MimeTypes
import com.liskovsoft.googlecommon.common.helpers.DefaultHeaders
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemStoryboard
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import java.io.FileNotFoundException
import java.io.IOException
import java.net.Inet4Address
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request

/**
 * Turns a YouTube video id into an ExoPlayer [MediaSource] through SmartTube's engine, in the
 * same order SmartTube's VideoLoaderController uses with its default settings:
 * DASH formats → SABR → (live) HLS → (live) DASH manifest URL → plain URL list.
 * Live HLS is tried before the live DASH URL: SmartTube's own live-DASH parser lives in its app
 * layer, and ExoPlayer's stock HLS handles YouTube live streams well.
 *
 * Replays in 1080p also get YouTube's high-bitrate version as an extra video track where there is
 * one (see [HighBitrate]); SmartTube has the same, but for DASH formats only.
 */
object StreamResolver {

    sealed class Result {
        class Ready(
            val source: MediaSource,
            val live: Boolean,
            val title: String?,
            /** Which path the engine used: DASH, SABR, HLS, DASH (live) or Progressive. */
            val kind: String,
            /** Seek-preview sprite sheets (replays only; null when YouTube has none). */
            val storyboard: MediaItemStoryboard?,
            /** The source has the high-bitrate 1080p next to the usual qualities. */
            val highBitrate: Boolean,
        ) : Result()
        class NotStarted(val message: String) : Result()
        class Unplayable(val message: String) : Result()
    }

    private const val MAX_SEGMENTS_PER_LOAD = 1
    // A stuck connection is dropped and retried after 8 s instead of hanging for 15.
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val SABR_READ_TIMEOUT_MS = 4_000
    private const val HIGH_BITRATE_TIMEOUT_MS = 3_000L

    /**
     * Blocking: network. Call from a background dispatcher. [highBitrate] off leaves out the
     * high-bitrate version (it failed before).
     */
    fun resolve(context: Context, videoId: String, highBitrate: Boolean): Result {
        val info: MediaItemFormatInfo = YouTubeServiceManager.instance().mediaItemService.getFormatInfo(videoId)
            ?: return Result.Unplayable("YouTube didn't answer. Check the connection.")

        if (info.isUnplayable) {
            return Result.Unplayable(info.playabilityReason ?: "This video can't be played.")
        }

        val live = info.isLive
        // SmartTube: "Not enough info for full length live streams".
        val acceptAdaptive = !(live && info.startTimeMs == 0L)
        val title = info.title

        val (source: MediaSource, kind: String) = when {
            acceptAdaptive && info.containsDashFormats() -> dashFromFormats(context, info) to "DASH"
            acceptAdaptive && info.containsSabrFormats() -> sabrFromFormats(context, info) to "SABR"
            live && info.containsHlsUrl() -> hls(context, info.hlsManifestUrl) to "HLS"
            live && info.containsDashUrl() -> dashFromUrl(context, info.dashManifestUrl) to "DASH (live)"
            info.containsUrlFormats() && info.createUrlList().isNotEmpty() ->
                progressive(context, info.createUrlList().first()) to "Progressive"
            else -> return Result.NotStarted(
                info.playabilityReason ?: "This stream hasn't started yet."
            )
        }
        val high = if (highBitrate && !live && (kind == "DASH" || kind == "SABR") && isTopQuality1080p(info)) {
            highBitratePlaylist(videoId)?.let { highBitrateSource(context, it) }
        } else null
        val storyboard = if (live) null else runCatching { info.createStoryboard() }.getOrNull()
            ?.takeIf { it.groupDurationMS > 0 && it.groupSize != null }
        return Result.Ready(
            if (high != null) MergingMediaSource(source, high) else source,
            live, title, kind, storyboard, high != null,
        )
    }

    /** Only full HD videos have a high-bitrate version; above that the usual ones are better. */
    private fun isTopQuality1080p(info: MediaItemFormatInfo): Boolean =
        info.adaptiveFormats.orEmpty().maxOfOrNull { it.height } == 1080

    // The last answer ("" for none): an automatic reload of the same video doesn't ask again.
    @Volatile
    private var lastHighBitrate: Pair<String, String>? = null

    private val lookups = Executors.newCachedThreadPool { r -> Thread(r, "HighBitrate").apply { isDaemon = true } }

    /** Never holds playback up for long: no answer in time means the usual qualities only. */
    private fun highBitratePlaylist(videoId: String): String? {
        lastHighBitrate?.takeIf { it.first == videoId }?.let { return it.second.ifEmpty { null } }
        val lookup = lookups.submit<String> {
            val url = HighBitrateLookup.playlistUrl(videoId) ?: return@submit ""
            val request = Request.Builder().url(url).header("User-Agent", DefaultHeaders.APP_USER_AGENT).build()
            client.newCall(request).execute().use { r ->
                if (r.isSuccessful) HighBitrate.only(r.body()?.string().orEmpty()).orEmpty() else ""
            }
        }
        return try {
            lookup.get(HIGH_BITRATE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .also { lastHighBitrate = videoId to it }.ifEmpty { null }
        } catch (e: Exception) {
            lookup.cancel(true)
            null
        }
    }

    /** Chunkless: nothing is downloaded from it until it is picked. */
    private fun highBitrateSource(context: Context, playlist: String): MediaSource =
        HlsMediaSource.Factory(dataSourceFactory(context))
            .setAllowChunklessPreparation(true)
            .setLoadErrorHandlingPolicy(DashLoadErrorPolicy())
            .createMediaSource(
                Uri.parse("data:${MimeTypes.APPLICATION_M3U8};base64," + Base64.encodeToString(playlist.toByteArray(), Base64.NO_WRAP))
            )

    /**
     * Media requests go through one pooled OkHttp client (as SmartTube does on the SHIELD): a
     * connection to googlevideo is reused from segment to segment instead of a new TCP + TLS
     * handshake per request, which over the VPN cost time on every chunk and dragged down the
     * bandwidth estimate (and so the quality picked). IPv4 first: a broken IPv6 route can't stall
     * a connect. HTTP/1.1, as SmartTube (avoids HTTP/2 stream resets).
     */
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .protocols(listOf(Protocol.HTTP_1_1))
            .dns { host -> Dns.SYSTEM.lookup(host).sortedBy { if (it is Inet4Address) 0 else 1 } }
            .build()
    }

    /** SABR reads time out sooner (as SmartTube); same connection pool. */
    private val sabrClient: OkHttpClient by lazy {
        client.newBuilder().readTimeout(SABR_READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS).build()
    }

    private fun httpFactory(readTimeoutMs: Int): HttpDataSource.Factory =
        OkHttpDataSourceFactory(if (readTimeoutMs == SABR_READ_TIMEOUT_MS) sabrClient else client, DefaultHeaders.APP_USER_AGENT)

    private fun dataSourceFactory(context: Context, readTimeoutMs: Int = READ_TIMEOUT_MS): DataSource.Factory =
        DefaultDataSourceFactory(context, httpFactory(readTimeoutMs))

    private fun dashFromFormats(context: Context, info: MediaItemFormatInfo): MediaSource =
        DashMediaSource.Factory(DefaultDashChunkSource.Factory(dataSourceFactory(context), MAX_SEGMENTS_PER_LOAD), null)
            .setLoadErrorHandlingPolicy(DashLoadErrorPolicy())
            .createMediaSource(DashManifestParser2().parse(info).withAv1Apart())

    private fun sabrFromFormats(context: Context, info: MediaItemFormatInfo): MediaSource =
        SabrMediaSource.Factory(
            DefaultSabrChunkSource.Factory(dataSourceFactory(context, SABR_READ_TIMEOUT_MS), MAX_SEGMENTS_PER_LOAD),
            null
        )
            .setLoadErrorHandlingPolicy(SabrLoadErrorPolicy())
            .createMediaSource(SabrManifestParser().parse(info).withAv1Apart())

    private fun hls(context: Context, url: String): MediaSource =
        HlsMediaSource.Factory(dataSourceFactory(context)).createMediaSource(Uri.parse(url))

    private fun dashFromUrl(context: Context, url: String): MediaSource {
        val dsf = dataSourceFactory(context)
        return DashMediaSource.Factory(DefaultDashChunkSource.Factory(dsf, MAX_SEGMENTS_PER_LOAD), dsf)
            .setLoadErrorHandlingPolicy(DashLoadErrorPolicy())
            .createMediaSource(Uri.parse(url))
    }

    private fun progressive(context: Context, url: String): MediaSource =
        ProgressiveMediaSource.Factory(dataSourceFactory(context)).createMediaSource(Uri.parse(url))
}

/** Port of SmartTube's DashDefaultLoadErrorHandlingPolicy. */
open class DashLoadErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getBlacklistDurationMsFor(
        dataType: Int, loadDurationMs: Long, exception: IOException, errorCount: Int
    ): Long {
        if (exception is HttpDataSource.InvalidResponseCodeException) {
            val code = exception.responseCode
            return if (code == 404 || code == 410) DEFAULT_TRACK_BLACKLIST_MS else C.TIME_UNSET
        }
        return C.TIME_UNSET
    }

    override fun getRetryDelayMsFor(
        dataType: Int, loadDurationMs: Long, exception: IOException, errorCount: Int
    ): Long =
        if (exception is ParserException || exception is FileNotFoundException ||
            exception is Loader.UnexpectedLoaderException
        ) C.TIME_UNSET
        else minOf((errorCount - 1) * 1000L, 5000L)
}

/** Port of SmartTube's SabrDefaultLoadErrorHandlingPolicy: reload-type errors are fatal so the
 *  player fetches a fresh player response (see PlaybackController's error handling). */
class SabrLoadErrorPolicy : DashLoadErrorPolicy() {
    override fun getRetryDelayMsFor(
        dataType: Int, loadDurationMs: Long, exception: IOException, errorCount: Int
    ): Long {
        if (exception.message?.contains("Wait 5 sec") == true) return 5_000
        val cause = exception.cause
        if (cause is SabrReloadPlayerError || cause is SabrBackoffError || cause is PoTokenError) {
            return C.TIME_UNSET
        }
        return super.getRetryDelayMsFor(dataType, loadDurationMs, exception, errorCount)
    }
}
