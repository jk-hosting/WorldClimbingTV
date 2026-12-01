package com.jk.worldclimbingtv

import com.jk.worldclimbingtv.data.BroadcastState
import com.jk.worldclimbingtv.data.CalendarState
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import java.time.Instant

/** Gets the YouTube engine ready before the first video is opened. */
object Startup {

    // App-wide: the work carries on in the background if the splash stops waiting for it.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var priming: Deferred<Unit>? = null

    /**
     * Resolves the stream of the video most likely to be opened first. That loads everything the
     * first playback needs (YouTube's app data, client data, player script and its n-signature
     * solver, poToken) and leaves that video's stream info cached, so it starts at once.
     */
    fun prime(videoId: String): Deferred<Unit> =
        priming?.takeIf { it.isActive } ?: scope.async {
            runCatching { YouTubeServiceManager.instance().mediaItemService.getFormatInfo(videoId) }
            Unit
        }.also { priming = it }

    private var prefetching: Deferred<Unit>? = null
    @Volatile
    private var wanted: String? = null

    /**
     * Prepares the stream of the card focus rests on (the engine keeps the last one ready), so
     * pressing OK starts it at once. One at a time: while one runs, only the latest wanted video
     * is remembered and prepared next. [stopPrefetch] when playback starts.
     */
    fun prefetch(videoId: String) {
        wanted = videoId
        if (priming?.isActive == true || prefetching?.isActive == true) return
        prefetching = scope.async {
            var id: String? = videoId
            while (id != null) {
                val current: String = id
                runCatching { YouTubeServiceManager.instance().mediaItemService.getFormatInfo(current) }
                val next = wanted
                id = if (next != null && next != current) next else null
            }
        }
    }

    fun stopPrefetch() {
        wanted = null
    }

    /** Without the splash (activity restored): the same preparation, without a video. */
    fun warmUp() {
        runCatching { YouTubeServiceManager.instance().warmUpCacheIfNeeded() }
    }

    /** What home features first: continue watching, else a live round, else the latest replay. */
    fun firstVideoId(state: CalendarState): String? {
        WctvApp.instance.resume.inProgress(1).firstOrNull()?.let { return it }
        val now = Instant.now()
        val withVideo = state.seasons.asSequence()
            .flatMap { it.events.asSequence() }
            .flatMap { it.broadcasts.asSequence() }
            .filter { it.videoId != null }
        withVideo.firstOrNull { it.state(now) == BroadcastState.LIVE }?.let { return it.videoId }
        return withVideo.filter { it.state(now) == BroadcastState.REPLAY }.maxByOrNull { it.startsAt }?.videoId
    }
}
