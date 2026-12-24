package com.jk.worldclimbingtv.ui.player

import android.app.Activity
import android.content.Context
import android.graphics.Color as AndroidColor
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.ui.AspectRatioFrameLayout
import com.google.android.exoplayer2.ui.PlayerView
import com.jk.worldclimbingtv.R
import com.jk.worldclimbingtv.WctvApp
import com.jk.worldclimbingtv.data.Broadcast
import com.jk.worldclimbingtv.data.Event
import com.jk.worldclimbingtv.data.Format
import com.jk.worldclimbingtv.playback.PlaybackController
import com.jk.worldclimbingtv.playback.codecName
import com.jk.worldclimbingtv.playback.qualityLabel
import com.jk.worldclimbingtv.playback.speedLabel
import com.jk.worldclimbingtv.ui.components.Badge
import com.jk.worldclimbingtv.ui.components.HeroButton
import com.jk.worldclimbingtv.ui.components.Spinner
import com.jk.worldclimbingtv.ui.components.RemoteImage
import com.jk.worldclimbingtv.data.Thumbs
import com.jk.worldclimbingtv.playback.FailKind
import com.jk.worldclimbingtv.playback.YouTubeSignIn
import com.google.android.exoplayer2.text.CaptionStyleCompat
import androidx.core.content.res.ResourcesCompat
import com.jk.worldclimbingtv.ui.theme.Accent
import com.jk.worldclimbingtv.ui.theme.Layout
import com.jk.worldclimbingtv.ui.theme.LiveRed
import com.jk.worldclimbingtv.ui.theme.Muted
import androidx.compose.runtime.withFrameNanos
import com.jk.worldclimbingtv.playback.matchingDisplayMode
import kotlinx.coroutines.delay

private const val SEEK_BACK_MS = 10_000L
private const val SEEK_FORWARD_MS = 30_000L
private const val AUTO_HIDE_MS = 5_000L
private const val SCRUB_COMMIT_MS = 650L
private const val SAVE_EVERY_MS = 10_000L
private const val PAUSED_SCREEN_ON_MS = 10 * 60_000L
private const val START_OVER_OFFER_MS = 6_000L

/**
 * Full-screen player.
 *  - OK: play/pause. Up/Down: show the controls. Left/Right: scrub (hold to speed up; the seek
 *    happens when you let go, with a storyboard preview while you move).
 *  - Controls row: previous round, -10 s, play/pause, +30 s, next round, captions, settings.
 *  - Settings: quality, audio language, captions, speed, stats for nerds.
 *  - Back closes the panel (and the controls with it), then the controls, then the player.
 *  - Replays resume where you left off; at the end the next round of the event plays after 10 s.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlayerScreen(
    event: Event?,
    startVideoId: String,
    fallbackTitle: String,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember { PlaybackController(context.applicationContext, scope) }
    val resume = WctvApp.instance.resume
    val view = LocalView.current
    val prefs = remember { context.getSharedPreferences("player", Context.MODE_PRIVATE) }

    val playlist = remember(event) { event?.broadcasts?.filter { it.isPlayable }.orEmpty() }
    var currentId by remember { mutableStateOf(startVideoId) }
    val current: Broadcast? = playlist.firstOrNull { it.videoId == currentId }
    val index = playlist.indexOfFirst { it.videoId == currentId }
    val previous = playlist.getOrNull(index - 1)
    val next = if (index >= 0) playlist.getOrNull(index + 1) else null
    val title = current?.title ?: fallbackTitle
    val subtitle = current?.let { "${it.event.name}  •  ${Format.dayTime(it.startsAt)}" }.orEmpty()

    var controlsVisible by remember { mutableStateOf(true) }
    var rootFocused by remember { mutableStateOf(false) }
    var lastInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(C.TIME_UNSET) }
    var buffered by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPos by remember { mutableLongStateOf(0L) }
    var lastScrubInput by remember { mutableLongStateOf(0L) }
    var page by remember { mutableStateOf<PanelPage?>(null) }
    var statsVisible by remember { mutableStateOf(prefs.getBoolean("stats", false)) }
    var matchFrameRate by remember { mutableStateOf(prefs.getBoolean("match_frame_rate", true)) }
    var resumedFrom by remember { mutableStateOf<Long?>(null) }
    // A resumed round offers "Start over" for a few seconds.
    var offerStartOver by remember { mutableStateOf(false) }
    val startOverRequester = remember { FocusRequester() }
    var statsTick by remember { mutableIntStateOf(0) }
    var swallowOkUp by remember { mutableStateOf(false) }

    val rootRequester = remember { FocusRequester() }
    val playRequester = remember { FocusRequester() }
    val seekRequester = remember { FocusRequester() }
    val settingsRequester = remember { FocusRequester() }

    fun touch() {
        lastInteraction = System.currentTimeMillis()
    }

    fun saveProgress() {
        val id = controller.videoId ?: return
        if (controller.isLive) return
        val d = controller.player.duration
        if (d != C.TIME_UNSET && d > 0) resume.save(id, controller.player.currentPosition, d)
    }

    // Focus to move once the (possibly just-shown) controls are composed.
    var pendingFocus by remember { mutableStateOf<FocusRequester?>(null) }

    fun showControls(focus: FocusRequester?) {
        controlsVisible = true
        touch()
        if (focus != null) pendingFocus = focus
    }

    LaunchedEffect(pendingFocus) {
        val target = pendingFocus ?: return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        runCatching { target.requestFocus() }
        pendingFocus = null
    }

    fun hideControls() {
        controlsVisible = false
        page = null
        runCatching { rootRequester.requestFocus() }
    }

    fun switchTo(b: Broadcast?) {
        val id = b?.videoId ?: return
        saveProgress()
        currentId = id
        touch()
    }

    // Start (and restart on previous/next) with resume.
    LaunchedEffect(currentId) {
        val startAt = resume.resumePosition(currentId)
        resumedFrom = startAt
        offerStartOver = startAt != null
        scrubbing = false
        controller.play(currentId, startAt ?: C.TIME_UNSET)
    }

    // Refresh rate follows the video's frame rate (50 fps broadcasts at 50 Hz: no judder); the TV's
    // own mode comes back when the player closes. The TV may blank for a moment while it switches.
    val window = (context as? Activity)?.window
    LaunchedEffect(matchFrameRate, controller.tracksVersion) {
        val w = window ?: return@LaunchedEffect
        val modeId = if (matchFrameRate) {
            val fps = controller.contentFrameRate() ?: return@LaunchedEffect
            view.display?.let { matchingDisplayMode(it, fps) }?.modeId ?: return@LaunchedEffect
        } else 0
        val attrs = w.attributes
        if (attrs.preferredDisplayModeId != modeId) {
            attrs.preferredDisplayModeId = modeId
            w.attributes = attrs
        }
    }

    // The screen stays on while playing; after 10 minutes paused the Shield's screensaver may
    // take over (protects the TV panel, as other video apps do).
    LaunchedEffect(controller.isPlaying) {
        if (controller.isPlaying) {
            view.keepScreenOn = true
        } else {
            delay(PAUSED_SCREEN_ON_MS)
            view.keepScreenOn = false
        }
    }

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose {
            window?.let { w ->
                val attrs = w.attributes
                if (attrs.preferredDisplayModeId != 0) {
                    attrs.preferredDisplayModeId = 0
                    w.attributes = attrs
                }
            }
            saveProgress()
            view.keepScreenOn = false
            controller.release()
        }
    }

    // Position ticker + periodic progress save.
    LaunchedEffect(Unit) {
        runCatching { rootRequester.requestFocus() }
        var lastSave = 0L
        while (true) {
            val p = controller.player
            position = p.currentPosition
            duration = p.duration
            buffered = p.bufferedPosition
            statsTick++
            val now = System.currentTimeMillis()
            if (controller.isPlaying && now - lastSave > SAVE_EVERY_MS) {
                saveProgress()
                lastSave = now
            }
            delay(500)
        }
    }

    // A status panel's buttons disappear when loading restarts: hand focus back to the player.
    LaunchedEffect(controller.status) {
        val s = controller.status
        if (s is PlaybackController.Status.Loading || s is PlaybackController.Status.Playing) {
            runCatching { rootRequester.requestFocus() }
        }
    }

    // Scrub commits once input stops.
    LaunchedEffect(scrubbing, lastScrubInput) {
        if (scrubbing) {
            delay(SCRUB_COMMIT_MS)
            if (System.currentTimeMillis() - lastScrubInput >= SCRUB_COMMIT_MS) {
                controller.seekTo(scrubPos)
                scrubbing = false
            }
        }
    }

    // Auto-hide while playing (never while scrubbing or in the settings panel).
    LaunchedEffect(controlsVisible, lastInteraction, controller.isPlaying, page, scrubbing) {
        if (controlsVisible && controller.isPlaying && page == null && !scrubbing) {
            delay(AUTO_HIDE_MS)
            if (System.currentTimeMillis() - lastInteraction >= AUTO_HIDE_MS) hideControls()
        }
    }

    val seekable = !controller.isLive || (duration != C.TIME_UNSET && duration > 0 && controller.player.isCurrentWindowSeekable)

    // The skip buttons and media keys add up quick presses into one seek (one stream request
    // instead of one per press), with the same preview as scrubbing.
    fun scrubBy(deltaMs: Long) {
        if (!seekable || duration == C.TIME_UNSET || duration <= 0) {
            controller.seekBy(deltaMs)
            return
        }
        if (!scrubbing) {
            scrubbing = true
            scrubPos = controller.player.currentPosition
        }
        scrubPos = (scrubPos + deltaMs).coerceIn(0L, duration)
        lastScrubInput = System.currentTimeMillis()
        touch()
    }

    // Short buffering (a quick seek inside the buffer) shows no spinner; longer waits do.
    var showBuffering by remember { mutableStateOf(false) }
    LaunchedEffect(controller.isBuffering, scrubbing) {
        if (controller.isBuffering && !scrubbing) {
            delay(400)
            showBuffering = true
        } else {
            showBuffering = false
        }
    }

    fun scrub(direction: Int, repeat: Int) {
        if (!seekable || duration == C.TIME_UNSET || duration <= 0) {
            controller.seekBy(if (direction > 0) SEEK_FORWARD_MS else -SEEK_BACK_MS)
            return
        }
        if (!scrubbing) {
            scrubbing = true
            scrubPos = controller.player.currentPosition
        }
        val step = when {
            repeat > 30 -> 120_000L
            repeat > 15 -> 60_000L
            repeat > 5 -> 30_000L
            else -> 10_000L
        }
        scrubPos = (scrubPos + direction * step).coerceIn(0L, duration)
        lastScrubInput = System.currentTimeMillis()
        touch()
    }

    val ended = controller.isEnded && !controller.isLive
    val playing = controller.status is PlaybackController.Status.Playing

    // Resumed: once it plays, the controls open on "Start over" for a few seconds.
    LaunchedEffect(offerStartOver, playing) {
        if (offerStartOver && playing) {
            showControls(startOverRequester)
            delay(START_OVER_OFFER_MS)
            offerStartOver = false
        }
    }

    BackHandler(enabled = controlsVisible && playing && page == null) { hideControls() }
    // One Back from the settings/captions panel (any level) goes straight back to the video.
    BackHandler(enabled = page != null) { hideControls() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { e ->
                val code = e.key.nativeKeyCode
                val isOk = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER || code == AndroidKeyEvent.KEYCODE_ENTER ||
                    code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
                if (e.type == KeyEventType.KeyUp) {
                    // The OK that revealed the controls must not also "click" the play button
                    // focus has just moved to (TV Surfaces click on key-up).
                    if (isOk && swallowOkUp) {
                        swallowOkUp = false
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (isOk && swallowOkUp) return@onPreviewKeyEvent true // held OK: ignore repeats
                touch()
                when (e.key.nativeKeyCode) {
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { controller.togglePlayPause(); showControls(null); true }
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> { controller.player.playWhenReady = true; showControls(null); true }
                    AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> { controller.player.playWhenReady = false; showControls(null); true }
                    AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { showControls(null); scrubBy(SEEK_FORWARD_MS); true }
                    AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> { showControls(null); scrubBy(-SEEK_BACK_MS); true }
                    AndroidKeyEvent.KEYCODE_MEDIA_NEXT -> { switchTo(next); true }
                    AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS -> { switchTo(previous); true }
                    else -> {
                        if (!rootFocused || !playing) return@onPreviewKeyEvent false
                        when (e.key.nativeKeyCode) {
                            AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER,
                            AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                // First press only reveals the controls (video keeps playing);
                                // OK on the play button then pauses.
                                if (controlsVisible) controller.togglePlayPause()
                                showControls(playRequester)
                                swallowOkUp = true
                                true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                showControls(seekRequester)
                                scrub(if (e.key.nativeKeyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1, e.nativeKeyEvent.repeatCount)
                                true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                showControls(playRequester)
                                true
                            }
                            else -> false
                        }
                    }
                }
            }
            .focusRequester(rootRequester)
            .onFocusChanged { rootFocused = it.isFocused }
            .focusable()
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShutterBackgroundColor(AndroidColor.BLACK)
                    setKeepContentOnPlayerReset(true)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    player = controller.player
                    isFocusable = false
                    isFocusableInTouchMode = false
                    // Captions for the sofa: white Inter on a soft dark box, the stream's own
                    // styling and sizes ignored.
                    subtitleView?.apply {
                        setApplyEmbeddedStyles(false)
                        setApplyEmbeddedFontSizes(false)
                        setStyle(
                            CaptionStyleCompat(
                                AndroidColor.WHITE,
                                AndroidColor.argb(170, 0, 0, 0),
                                AndroidColor.TRANSPARENT,
                                CaptionStyleCompat.EDGE_TYPE_NONE,
                                AndroidColor.BLACK,
                                runCatching { ResourcesCompat.getFont(ctx, R.font.inter_semi_bold) }.getOrNull(),
                            )
                        )
                        setFractionalTextSize(0.048f)
                    }
                }
            },
            update = { v ->
                v.subtitleView?.setBottomPaddingFraction(if (controlsVisible && playing) 0.36f else 0.08f)
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (statsVisible && playing) {
            StatsOverlay(controller, statsTick, Modifier.align(Alignment.TopStart).padding(24.dp))
        }

        // While the stream loads: the round's thumbnail, dimmed, with its title (no black screen);
        // it fades out on the first video frame.
        val status0 = controller.status
        AnimatedVisibility(
            visible = !controller.hasFirstFrame &&
                status0 !is PlaybackController.Status.Failed && status0 !is PlaybackController.Status.Waiting,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(450)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                RemoteImage(Thumbs.cardUrls(currentId), Modifier.fillMaxSize())
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.92f))
                    )
                )
                Column(Modifier.align(Alignment.BottomStart).padding(start = Layout.Side, end = Layout.Side, bottom = 48.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotEmpty()) {
                        Text(
                            subtitle,
                            modifier = Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        when (val status = controller.status) {
            PlaybackController.Status.Loading -> Spinner(Modifier.align(Alignment.Center), 56.dp)
            is PlaybackController.Status.Waiting -> StatusPanel(
                Modifier.align(Alignment.Center), "Not live yet", status.message + "\nChecking again every 30 seconds.",
                onRetry = null, onExit = onExit,
            )
            is PlaybackController.Status.Failed -> {
                val (heading, detail) = when (status.kind) {
                    FailKind.Offline -> "No connection" to
                        "The Shield can't reach the internet. Check the network or VPN, then try again."
                    FailKind.Region -> "Not available in your region" to status.message
                    FailKind.BotCheck -> "YouTube wants a sign-in" to (
                        if (YouTubeSignIn.isSignedIn) {
                            "YouTube still says this network looks like a bot, even signed in. " +
                                "Switch to a different VPN server, then try again."
                        } else {
                            "YouTube won't play to this network without an account (\"${status.message}\"). " +
                                "Sign in to YouTube on the Info screen, or switch to a different VPN server, then try again."
                        }
                    )
                    FailKind.Unavailable -> "Stream unavailable" to status.message
                    FailKind.Error -> "Can't play this stream" to status.message
                }
                // Region blocks and removed / private videos won't change with a retry.
                val canRetry = status.kind == FailKind.Offline || status.kind == FailKind.Error ||
                    status.kind == FailKind.BotCheck
                StatusPanel(
                    Modifier.align(Alignment.Center), heading, detail,
                    onRetry = if (canRetry) ({ controller.retry() }) else null,
                    onExit = onExit,
                    accent = if (status.kind == FailKind.Offline) Muted else LiveRed,
                )
            }
            PlaybackController.Status.Playing ->
                if (showBuffering) Spinner(Modifier.align(Alignment.Center), 48.dp)
        }

        if (ended && page == null) {
            EndPanel(
                modifier = Modifier.align(Alignment.Center),
                next = next,
                onNext = { switchTo(next) },
                onReplay = { controller.togglePlayPause() },
                onExit = onExit,
            )
        }

        AnimatedVisibility(
            visible = controlsVisible && playing && !ended,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.92f))
                    )
                )
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = Layout.Side, end = Layout.Side, bottom = 18.dp)
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        modifier = Modifier.padding(top = 1.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (controller.isLive) Badge("LIVE", LiveRed, filled = true)
                        controller.player.videoFormat?.let { f ->
                            if (f.height > 0) Badge(qualityLabel(f, controller.highBitratePlaying), Accent)
                            codecName(f)?.let { Badge(it) }
                        }
                        if (controller.captionsOn) Badge("CC")
                        if (controller.speed != 1f) Badge(speedLabel(controller.speed))
                        resumedFrom?.let { Badge("Resumed at ${Format.clock(it)}", Muted) }
                    }
                    Spacer(Modifier.height(12.dp))
                    SeekBar(
                        live = controller.isLive,
                        position = position,
                        duration = duration,
                        buffered = buffered,
                        scrubbing = scrubbing,
                        scrubPos = scrubPos,
                        storyboard = controller.storyboard,
                        focusRequester = seekRequester,
                        onScrub = { dir, repeat -> scrub(dir, repeat) },
                        onSelect = {
                            if (scrubbing) {
                                controller.seekTo(scrubPos)
                                scrubbing = false
                            } else controller.togglePlayPause()
                            touch()
                        },
                        onDown = { runCatching { playRequester.requestFocus() } },
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.onPreviewKeyEvent { e ->
                            // Up from any button goes back to the seek bar.
                            if (e.type == KeyEventType.KeyDown && e.key.nativeKeyCode == AndroidKeyEvent.KEYCODE_DPAD_UP) {
                                runCatching { seekRequester.requestFocus() }.isSuccess
                            } else false
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (offerStartOver) {
                            HeroButton(
                                "Start over",
                                primary = false,
                                compact = true,
                                focusRequester = startOverRequester,
                                onClick = {
                                    offerStartOver = false
                                    resumedFrom = null
                                    controller.seekTo(0)
                                    showControls(playRequester)
                                },
                            )
                        }
                        TransportButton(R.drawable.ic_replay10, "Back 10 seconds", 38.dp, label = "10") {
                            scrubBy(-SEEK_BACK_MS)
                        }
                        TransportButton(
                            if (controller.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                            if (controller.isPlaying) "Pause" else "Play",
                            48.dp,
                            primary = true,
                            focusRequester = playRequester,
                        ) {
                            touch(); controller.togglePlayPause()
                        }
                        TransportButton(R.drawable.ic_forward30, "Forward 30 seconds", 38.dp, label = "30") {
                            scrubBy(SEEK_FORWARD_MS)
                        }
                        if (controller.isLive) {
                            Spacer(Modifier.width(4.dp))
                            HeroButton("Go live", primary = false, onClick = { touch(); controller.seekToLiveEdge() })
                        }
                        Spacer(Modifier.weight(1f))
                        TransportButton(R.drawable.ic_cc, "Captions", 34.dp, active = controller.captionsOn) {
                            touch(); page = PanelPage.Captions
                        }
                        TransportButton(R.drawable.ic_settings, "Settings", 34.dp, focusRequester = settingsRequester) {
                            touch(); page = PanelPage.Main
                        }
                    }
                }
            }
        }

        page?.let { p ->
            SettingsPanel(
                page = p,
                controller = controller,
                statsVisible = statsVisible,
                matchFrameRate = matchFrameRate,
                onMatchFrameRateChange = {
                    matchFrameRate = it
                    prefs.edit().putBoolean("match_frame_rate", it).apply()
                },
                onStatsChange = {
                    statsVisible = it
                    prefs.edit().putBoolean("stats", it).apply()
                },
                onNavigate = {
                    // A choice made: back to the video. Otherwise the next level of the panel.
                    if (it == null) hideControls() else page = it
                },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}
