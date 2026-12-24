package com.jk.worldclimbingtv.ui.player

import android.graphics.Bitmap
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.google.android.exoplayer2.C
import com.jk.worldclimbingtv.R
import com.jk.worldclimbingtv.data.Broadcast
import com.jk.worldclimbingtv.data.Format
import com.jk.worldclimbingtv.playback.PlaybackController
import com.jk.worldclimbingtv.playback.TrackOption
import com.jk.worldclimbingtv.playback.codecName
import com.jk.worldclimbingtv.playback.languageName
import com.jk.worldclimbingtv.playback.speedLabel
import com.jk.worldclimbingtv.ui.components.HeroButton
import com.jk.worldclimbingtv.ui.components.ImageLoader
import com.jk.worldclimbingtv.ui.components.LiveDot
import com.jk.worldclimbingtv.ui.theme.Accent
import com.jk.worldclimbingtv.ui.theme.Muted
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemStoryboard
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

// ---- Seek bar -----------------------------------------------------------------------------------

/**
 * Focusable progress bar. Left/Right scrub (the parent accelerates held presses and seeks when they
 * stop); OK seeks at once while scrubbing, otherwise plays/pauses; Down goes to the buttons.
 * A storyboard frame and the target time float above the scrub point.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SeekBar(
    live: Boolean,
    position: Long,
    duration: Long,
    buffered: Long,
    scrubbing: Boolean,
    scrubPos: Long,
    storyboard: MediaItemStoryboard?,
    focusRequester: FocusRequester,
    onScrub: (direction: Int, repeat: Int) -> Unit,
    onSelect: () -> Unit,
    onDown: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val known = duration != C.TIME_UNSET && duration > 0
    val shown = if (scrubbing) scrubPos else position
    val fraction = if (known) (shown.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val playedFraction = if (known) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val bufferedFraction = if (known) (buffered.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (live && !known) "LIVE" else Format.clock(shown),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (scrubbing) Accent else Color.White,
            modifier = Modifier.width(64.dp),
        )
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .height(22.dp)
                .focusRequester(focusRequester)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key.nativeKeyCode) {
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> { onScrub(-1, e.nativeKeyEvent.repeatCount); true }
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> { onScrub(1, e.nativeKeyEvent.repeatCount); true }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> { onDown(); true }
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> true
                        AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER,
                        AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> { onSelect(); true }
                        else -> false
                    }
                }
                .focusable(),
            contentAlignment = Alignment.CenterStart,
        ) {
            val barHeight = if (focused) 5.dp else 3.dp
            val trackShape = RoundedCornerShape(3.dp)
            Box(Modifier.fillMaxWidth().height(barHeight).clip(trackShape).background(Color.White.copy(alpha = 0.18f)))
            Box(Modifier.fillMaxWidth(bufferedFraction).height(barHeight).clip(trackShape).background(Color.White.copy(alpha = 0.32f)))
            Box(Modifier.fillMaxWidth(playedFraction).height(barHeight).clip(trackShape).background(Accent.copy(alpha = if (scrubbing) 0.45f else 1f)))
            if (scrubbing) {
                Box(Modifier.fillMaxWidth(fraction).height(barHeight).clip(trackShape).background(Accent))
            }
            if (known) {
                val thumb = if (focused) 14.dp else 9.dp
                Box(
                    Modifier
                        .offset(x = maxWidth * fraction - thumb / 2)
                        .size(thumb)
                        .clip(CircleShape)
                        .background(if (focused) Color.White else Accent)
                )
            }
            if (live && !known) LiveDot(Modifier.align(Alignment.CenterEnd))

            if (scrubbing && known) {
                // Measured unbounded and placed above the bar: the bar's 22dp height must not
                // squash the preview (that clipping was the "strip" preview).
                val gapPx = with(LocalDensity.current) { 12.dp.roundToPx() }
                val barWidthPx = constraints.maxWidth
                val centerPx = (barWidthPx * fraction).roundToInt()
                Box(
                    Modifier.layout { measurable, _ ->
                        val p = measurable.measure(Constraints())
                        val x = (centerPx - p.width / 2).coerceIn(0, max(0, barWidthPx - p.width))
                        layout(0, 0) { p.place(x, -p.height - gapPx) }
                    }
                ) {
                    ScrubBubble(storyboard, scrubPos)
                }
            }
        }
        Text(
            if (known) Format.clock(duration) else "",
            style = MaterialTheme.typography.labelMedium,
            color = Muted,
            modifier = Modifier.padding(start = 12.dp).width(64.dp),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ScrubBubble(storyboard: MediaItemStoryboard?, positionMs: Long) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (storyboard != null) {
            val shape = RoundedCornerShape(8.dp)
            StoryboardThumb(
                storyboard,
                positionMs,
                Modifier
                    .width(208.dp)
                    .height(117.dp)
                    .clip(shape)
                    .border(BorderStroke(2.dp, Color.White), shape),
            )
            Spacer(Modifier.height(6.dp))
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.85f))
                .padding(horizontal = 10.dp, vertical = 3.dp)
        ) {
            Text(Format.clock(positionMs), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

/** One frame of YouTube's storyboard sprite sheets (same maths as SmartTube's seek previews). */
@Composable
fun StoryboardThumb(storyboard: MediaItemStoryboard, positionMs: Long, modifier: Modifier = Modifier) {
    val size = storyboard.groupSize
    val groupDuration = storyboard.groupDurationMS.toLong().coerceAtLeast(1L)
    val group = (positionMs / groupDuration).toInt()
    val url: String? = remember(group) { runCatching { storyboard.getGroupUrl(group) }.getOrNull() }
    var sheet by remember(url) { mutableStateOf(url?.let { ImageLoader.cached(listOf(it)) }) }
    LaunchedEffect(url) {
        if (sheet == null && url != null) sheet = ImageLoader.load(listOf(url))
    }
    val each = size.durationEachMS.coerceAtLeast(1)
    val tileIndex = ((positionMs % groupDuration) / each).toInt()
    val tile: Bitmap? = remember(sheet, tileIndex) {
        val bmp = sheet ?: return@remember null
        val cols = size.colCount.coerceAtLeast(1)
        val rows = size.rowCount.coerceAtLeast(1)
        val w = if (size.width > 0) size.width else bmp.width / cols
        val h = if (size.height > 0) size.height else bmp.height / rows
        val x = (tileIndex % cols) * w
        val y = (tileIndex / cols) * h
        if (w > 0 && h > 0 && x + w <= bmp.width && y + h <= bmp.height) Bitmap.createBitmap(bmp, x, y, w, h) else null
    }
    Box(modifier.background(Color.Black)) {
        tile?.let {
            Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

// ---- Transport ----------------------------------------------------------------------------------

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TransportButton(
    icon: Int,
    description: String,
    size: Dp,
    primary: Boolean = false,
    enabled: Boolean = true,
    active: Boolean = false,
    label: String? = null,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    var m: Modifier = Modifier.size(size)
    if (focusRequester != null) m = m.focusRequester(focusRequester)
    if (!enabled) m = m.alpha(0.35f)
    Surface(
        onClick = { if (enabled) onClick() },
        modifier = m,
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = when {
                primary -> Accent
                active -> Accent.copy(alpha = 0.35f)
                else -> Color.White.copy(alpha = 0.10f)
            },
            focusedContainerColor = when {
                primary -> Accent
                active -> Accent.copy(alpha = 0.55f)
                else -> Color.White.copy(alpha = 0.28f)
            },
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = CircleShape)
        ),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = if (primary) Color.Black else Color.White,
            modifier = Modifier.align(Alignment.Center).size(size * if (label != null) 0.62f else 0.5f),
        )
        if (label != null) {
            Text(
                label,
                modifier = Modifier.align(Alignment.Center).padding(top = 2.dp),
                color = Color.White,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

// ---- Settings panel -----------------------------------------------------------------------------

enum class PanelPage(val title: String) {
    Main("Settings"), Quality("Quality"), Audio("Audio language"), Captions("Captions"), Speed("Speed"),
    Buffer("Buffer")
}

/**
 * Right-hand side sheet: the summary list, then the choices for one setting. Picking a choice
 * or one Back press (from any level) closes the panel and the controls, back to the video.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsPanel(
    page: PanelPage,
    controller: PlaybackController,
    statsVisible: Boolean,
    onStatsChange: (Boolean) -> Unit,
    matchFrameRate: Boolean,
    onMatchFrameRateChange: (Boolean) -> Unit,
    onNavigate: (PanelPage?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val version = controller.tracksVersion
    val quality = remember(version, page) { controller.videoOptions() }
    val audio = remember(version, page) { controller.audioOptions() }
    val captions = remember(version, page) { controller.captionOptions() }
    val speeds = remember(controller.speed, page) { controller.speedOptions() }
    val buffers = remember(controller.bufferSize, page) { controller.bufferOptions() }
    val first = remember(page) { FocusRequester() }
    LaunchedEffect(page) {
        // Retry until the row is attached: the panel may still be composing.
        repeat(10) {
            withFrameNanos { }
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    Column(
        modifier
            .width(340.dp)
            .fillMaxHeight()
            // Focus stays in the panel while it is open: the seek bar and buttons behind it
            // can't be reached (no scrubbing by accident while picking an option).
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup()
            .background(Color(0xF2101010))
            .padding(horizontal = 16.dp, vertical = 28.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            page.title,
            modifier = Modifier.padding(start = 10.dp, bottom = 10.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        when (page) {
            PanelPage.Main -> {
                val qualityValue = quality.firstOrNull { it.selected }?.let { o -> if (o.label == "Auto") "Auto${o.detail?.let { " · $it" } ?: ""}" else o.label }
                PanelRow("Quality", qualityValue ?: "—", focusRequester = first) { onNavigate(PanelPage.Quality) }
                if (audio.isNotEmpty()) {
                    PanelRow("Audio language", audio.firstOrNull { it.selected }?.label ?: "Default") { onNavigate(PanelPage.Audio) }
                }
                PanelRow("Captions", if (captions.size <= 1) "None available" else captions.firstOrNull { it.selected }?.label ?: "Off") {
                    if (captions.size > 1) onNavigate(PanelPage.Captions)
                }
                PanelRow("Speed", speedLabel(controller.speed)) { onNavigate(PanelPage.Speed) }
                // Devices with hardware AV1 always use it: nothing to choose there.
                if (controller.av1Choice) {
                    PanelRow("AV1 (software)", if (controller.softwareAv1) "On" else "Off") {
                        controller.chooseSoftwareAv1(!controller.softwareAv1)
                    }
                }
                PanelRow("Buffer", controller.bufferSize.label) { onNavigate(PanelPage.Buffer) }
                PanelRow("Match frame rate", if (matchFrameRate) "On" else "Off") { onMatchFrameRateChange(!matchFrameRate) }
                PanelRow("Stats for nerds", if (statsVisible) "On" else "Off") { onStatsChange(!statsVisible) }
            }
            PanelPage.Quality -> OptionList(quality, first) { onNavigate(null) }
            PanelPage.Audio -> OptionList(audio, first) { onNavigate(null) }
            PanelPage.Captions -> OptionList(captions, first) { onNavigate(null) }
            PanelPage.Speed -> OptionList(speeds, first) { onNavigate(null) }
            PanelPage.Buffer -> OptionList(buffers, first) { onNavigate(null) }
        }
    }
}

@Composable
private fun OptionList(options: List<TrackOption>, first: FocusRequester, after: () -> Unit) {
    if (options.isEmpty()) {
        Text("Nothing to choose for this stream.", modifier = Modifier.padding(10.dp), color = Muted)
        return
    }
    val focusIndex = options.indexOfFirst { it.selected }.coerceAtLeast(0)
    options.forEachIndexed { i, o ->
        PanelRow(o.label, o.detail, checked = o.selected, focusRequester = if (i == focusIndex) first else null) {
            o.apply()
            after()
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PanelRow(
    label: String,
    value: String?,
    checked: Boolean? = null,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    var m: Modifier = Modifier.fillMaxWidth()
    if (focusRequester != null) m = m.focusRequester(focusRequester)
    Surface(
        onClick = onClick,
        modifier = m,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.White.copy(alpha = 0.12f),
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Accent), shape = shape)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (checked != null) {
                Box(Modifier.size(18.dp)) {
                    if (checked) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
            }
            Text(
                label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (value != null) {
                Text(value, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1)
            }
        }
    }
}

// ---- Panels -------------------------------------------------------------------------------------

/** End of a replay: the next round of the event plays after a 10 s countdown (Beam's Up Next). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EndPanel(
    modifier: Modifier,
    next: Broadcast?,
    onNext: () -> Unit,
    onReplay: () -> Unit,
    onExit: () -> Unit,
) {
    val first = remember { FocusRequester() }
    var countdown by remember(next) { mutableIntStateOf(10) }
    LaunchedEffect(next) {
        delay(50)
        runCatching { first.requestFocus() }
        if (next != null) {
            while (countdown > 0) {
                delay(1000)
                countdown--
            }
            onNext()
        }
    }
    Column(
        modifier
            .width(540.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xE6121212))
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (next != null) {
            Text("Up next in $countdown s", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Accent)
            Text(next.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(Format.dayTime(next.startsAt), style = MaterialTheme.typography.bodyMedium, color = Muted)
        } else {
            Text("That was the last round of this event.", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (next != null) {
                HeroButton("▶  Play now", primary = true, onClick = onNext, focusRequester = first)
                HeroButton("Watch again", primary = false, onClick = onReplay)
            } else {
                HeroButton("Watch again", primary = true, onClick = onReplay, focusRequester = first)
            }
            HeroButton("Back", primary = false, onClick = onExit)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun StatusPanel(
    modifier: Modifier,
    title: String,
    message: String,
    onRetry: (() -> Unit)?,
    onExit: () -> Unit,
    /** Colour of the bar along the panel's top edge. */
    accent: Color = Accent,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(title) { runCatching { first.requestFocus() } }
    Column(
        modifier
            .width(520.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xE6121212))
            .drawBehind { drawRect(accent, size = androidx.compose.ui.geometry.Size(size.width, 3.dp.toPx())) }
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Muted)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (onRetry != null) {
                HeroButton("Try again", primary = true, onClick = onRetry, focusRequester = first)
                HeroButton("Back", primary = false, onClick = onExit)
            } else {
                HeroButton("Back", primary = true, onClick = onExit, focusRequester = first)
            }
        }
    }
}

/** Beam-style live stats panel, refreshed by the player's 500 ms ticker ([tick]). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun StatsOverlay(controller: PlaybackController, tick: Int, modifier: Modifier = Modifier) {
    val p = controller.player
    val lines = remember(tick) {
        val v = p.videoFormat
        val a = p.audioFormat
        val counters = p.videoDecoderCounters
        val bufferS = ((p.bufferedPosition - p.currentPosition).coerceAtLeast(0) / 1000)
        buildList {
            add("Source:  ${controller.sourceKind ?: "—"}${if (controller.highBitratePlaying) " + high bitrate" else ""}  ·  ${controller.videoId ?: ""}")
            if (v != null) {
                val fps = if (v.frameRate > 0) String.format("%.0f fps", v.frameRate) else ""
                val mbps = if (v.bitrate > 0) String.format("%.1f Mbps", v.bitrate / 1_000_000f) else ""
                add("Video:   ${v.width}×${v.height}  ${codecName(v) ?: ""}  $fps  $mbps".trimEnd())
            }
            controller.videoDecoder?.let { add("Decoder: $it") }
            if (a != null) {
                val khz = if (a.sampleRate > 0) String.format("%.1f kHz", a.sampleRate / 1000f) else ""
                val kbps = if (a.bitrate > 0) "${a.bitrate / 1000} kbps" else ""
                add("Audio:   ${codecName(a) ?: ""}  $khz  $kbps  ${languageName(a.language, a.label) ?: ""}".trimEnd())
            }
            add("Buffer:  ${bufferS}s  ·  dropped frames: ${counters?.droppedBufferCount ?: 0}  ·  speed ${speedLabel(controller.speed)}")
        }
    }
    Column(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        lines.forEach {
            Text(it, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1)
        }
    }
}
