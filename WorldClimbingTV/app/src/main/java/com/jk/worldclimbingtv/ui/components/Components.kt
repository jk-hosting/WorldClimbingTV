package com.jk.worldclimbingtv.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import kotlin.math.PI
import kotlin.math.cos
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.jk.worldclimbingtv.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.focusProperties
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.focusGroup
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.isUnspecified
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jk.worldclimbingtv.WctvApp
import com.jk.worldclimbingtv.Startup
import kotlinx.coroutines.delay
import com.jk.worldclimbingtv.data.Broadcast
import com.jk.worldclimbingtv.data.BroadcastState
import com.jk.worldclimbingtv.data.Event
import com.jk.worldclimbingtv.data.Format
import com.jk.worldclimbingtv.data.Thumbs
import com.jk.worldclimbingtv.ui.theme.Accent
import com.jk.worldclimbingtv.ui.theme.Layout
import com.jk.worldclimbingtv.ui.theme.LiveRed
import com.jk.worldclimbingtv.ui.theme.Muted

val CardShape = RoundedCornerShape(12.dp)
val CardWidth = 280.dp

/** Beam's focus style: 3dp accent stroke, no zoom. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun cardBorder() = ClickableSurfaceDefaults.border(
    focusedBorder = Border(BorderStroke(3.dp, Accent), shape = CardShape)
)

/** Header: "World Climbing" and a small accent "TV" tag (text only). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun Wordmark(modifier: Modifier = Modifier, scale: Float = 1f) {
    val title = MaterialTheme.typography.titleLarge
    val tag = MaterialTheme.typography.labelMedium
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            "World Climbing",
            style = title.scaled(scale),
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2 * scale).sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(8.dp * scale))
        Box(
            Modifier
                .clip(RoundedCornerShape(6.dp * scale))
                .background(Accent)
                .padding(horizontal = 6.dp * scale, vertical = 1.dp * scale)
        ) {
            Text(
                "TV",
                style = tag.scaled(scale),
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (0.5 * scale).sp,
                color = Color.Black,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NavPill(
    text: String,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    /** Colour of the selected text and the focus ring. */
    accent: Color = Accent,
    /** False when a [PillRow] draws the selection behind the pills (it slides between them). */
    ownHighlight: Boolean = true,
    onFocus: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val rest = Color.White.copy(alpha = 0.06f)
    val lit = Color.White.copy(alpha = 0.14f)
    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocus?.invoke() },
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = when {
                selected && !ownHighlight -> Color.Transparent
                selected -> lit
                else -> rest
            },
            focusedContainerColor = if (selected && !ownHighlight) Color.Transparent else lit,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, accent), shape = shape)
        ),
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A row of [NavPill]s whose selection is a tinted pill sliding from one to the next (and taking
 * the selected item's [accent] colour). Moving focus along the row selects, as before; Down/Up
 * into the row lands on the selected pill. Scrolls sideways when the pills don't fit.
 */
@Composable
fun <T> PillRow(
    items: List<T>,
    selected: T?,
    label: (T) -> String,
    key: (T) -> Any,
    onSelect: (T) -> Unit,
    focusRequester: FocusRequester,
    attached: AttachCount,
    modifier: Modifier = Modifier,
    accent: (T) -> Color = { Accent },
) {
    val density = LocalDensity.current
    val bounds = remember { mutableStateMapOf<Any, Pair<Float, Float>>() }
    var pillHeight by remember { mutableIntStateOf(0) }
    val target = selected?.let { bounds[key(it)] }
    val x = remember { Animatable(0f) }
    val w = remember { Animatable(0f) }
    LaunchedEffect(target) {
        val (tx, tw) = target ?: return@LaunchedEffect
        if (w.value == 0f) {
            x.snapTo(tx)
            w.snapTo(tw)
        } else {
            val spec = spring<Float>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
            launch { x.animateTo(tx, spec) }
            launch { w.animateTo(tw, spec) }
        }
    }
    val tint by animateColorAsState(
        (selected?.let(accent) ?: Accent).copy(alpha = 0.18f), tween(250), label = "pillTint",
    )
    Pivot(RailPivot) {
        Box(
            modifier
                .focusProperties { enter = { if (attached.attached) focusRequester else FocusRequester.Default } }
                .focusGroup()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Layout.Side)
        ) {
            if (target != null && w.value > 0f && pillHeight > 0) {
                Box(
                    Modifier
                        .offset { IntOffset(x.value.roundToInt(), 0) }
                        .size(with(density) { w.value.toDp() }, with(density) { pillHeight.toDp() })
                        .clip(RoundedCornerShape(50))
                        .background(tint)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items.forEach { item ->
                    val isSelected = item == selected
                    val k = key(item)
                    NavPill(
                        text = label(item),
                        selected = isSelected,
                        accent = accent(item),
                        ownHighlight = false,
                        modifier = Modifier
                            .onPlaced { c ->
                                val b = c.positionInParent().x to c.size.width.toFloat()
                                if (bounds[k] != b) bounds[k] = b
                                if (pillHeight != c.size.height) pillHeight = c.size.height
                            }
                            .then(if (isSelected) Modifier.focusRequester(focusRequester).trackAttach(attached) else Modifier),
                        onFocus = { onSelect(item) },
                        onClick = { onSelect(item) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HeroButton(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(12.dp)
    var m = modifier
    if (focusRequester != null) m = m.focusRequester(focusRequester)
    Surface(
        onClick = onClick,
        modifier = m,
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) Color.White else Color.White.copy(alpha = 0.14f),
            focusedContainerColor = if (primary) Color.White else Color.White.copy(alpha = 0.22f),
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape)
        ),
    ) {
        Text(
            text,
            modifier = if (compact) Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            else Modifier.padding(horizontal = if (primary) 20.dp else 16.dp, vertical = if (primary) 10.dp else 8.dp),
            style = if (compact) MaterialTheme.typography.labelLarge
            else if (primary) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (primary) Color.Black else Color.White,
        )
    }
}

/** Small rounded label: "LIVE", "1080p", "Boulder". */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun Badge(text: String, color: Color = Color.White, filled: Boolean = false, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (filled) color else Color.White.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (filled) Color.White else color,
        )
    }
}

@Composable
fun LiveDot(modifier: Modifier = Modifier) {
    val ticker = rememberTicker()
    Box(
        modifier
            .size(8.dp)
            .graphicsLayer { alpha = 0.3f + 0.7f * (0.5f + 0.5f * cos(2f * PI.toFloat() * ticker.phase(1_400L))) }
            .clip(CircleShape)
            .background(LiveRed)
    )
}

/** Status line under a card title: "LIVE", "in 2d 4h", "Sat 24 May · 18:00", "Not streamed". */
fun statusText(b: Broadcast, state: BroadcastState): String = when (state) {
    BroadcastState.LIVE -> "Live now"
    BroadcastState.UPCOMING -> if (b.videoId != null) "Starts ${Format.countdown(b.startsAt)}"
    else "${Format.dayTime(b.startsAt)} · link not posted yet"
    BroadcastState.REPLAY -> Format.dayTime(b.startsAt)
    BroadcastState.NO_STREAM -> "Not streamed"
    BroadcastState.EXTERNAL -> "Streams elsewhere"
}

/** A 16:9 broadcast card in Beam's rail style: thumbnail, scrim, two lines of label. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun BroadcastCard(
    b: Broadcast,
    modifier: Modifier = Modifier,
    width: Dp = CardWidth,
    showEvent: Boolean = true,
    onFocus: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val guard = rememberLongClickGuard()
    val state = b.state()
    // Resting on a card for a moment prepares its stream, so OK starts it almost at once.
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, b.videoId) {
        val id = b.videoId
        if (focused && id != null && (state == BroadcastState.REPLAY || state == BroadcastState.LIVE)) {
            delay(PREPARE_AFTER_MS)
            Startup.prefetch(id)
        }
    }
    val progress = b.videoId?.let { WctvApp.instance.resume.get(it) }
    val fraction = WctvApp.instance.resume.fraction(b.videoId)
    val status = when {
        state == BroadcastState.REPLAY && progress?.finished == true -> "Watched · ${Format.dayTime(b.startsAt)}"
        state == BroadcastState.REPLAY && fraction != null && progress != null ->
            "${Format.duration(progress.durationMs - progress.positionMs)} left"
        else -> statusText(b, state)
    }
    Column(modifier.width(width)) {
        Surface(
            onClick = guard.click(onClick),
            onLongClick = if (onLongClick != null) guard.longClick(onLongClick) else null,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .then(guard.keyModifier())
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocus()
                },
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            shape = ClickableSurfaceDefaults.shape(shape = CardShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
            border = cardBorder(),
        ) {
            Box(Modifier.fillMaxSize()) {
                if (b.videoId != null) {
                    RemoteImage(Thumbs.cardUrls(b.videoId), Modifier.fillMaxSize())
                } else {
                    PlaceholderArt(b, Modifier.fillMaxSize())
                }
                // Darker fade behind the title and status so they stand out on bright thumbnails.
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0.20f to Color.Transparent,
                            0.50f to Color.Black.copy(alpha = 0.55f),
                            0.75f to Color.Black.copy(alpha = 0.88f),
                            1f to Color.Black,
                        )
                    )
                )
                if (b.videoId != null) {
                    // Same family as the event cards: discipline stripe and tags over the thumbnail.
                    val tags = remember(b) { DisciplineColors.tags(b) }
                    val colors = tags.map { it.color }
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .width(4.dp)
                            .background(Brush.verticalGradient(if (colors.size > 1) colors else listOf(colors[0], colors[0])))
                    )
                    Text(
                        buildAnnotatedString {
                            tags.forEachIndexed { i, t ->
                                if (i > 0) withStyle(SpanStyle(color = Muted)) { append(" · ") }
                                withStyle(SpanStyle(color = t.color)) { append(t.label) }
                            }
                        },
                        // Top right: the World Climbing logo sits in the thumbnails' top-left corner.
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 8.dp, top = 8.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        maxLines = 1,
                    )
                }
                if (fraction != null && progress?.finished != true) {
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(fraction)
                            .height(4.dp)
                            .background(Accent)
                    )
                }
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 9.dp)) {
                    Text(
                        b.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state == BroadcastState.LIVE) {
                            LiveDot()
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            status,
                            style = MaterialTheme.typography.labelMedium,
                            color = when (state) {
                                BroadcastState.LIVE -> Color.White
                                BroadcastState.UPCOMING -> Accent
                                else -> Muted
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (showEvent) {
            Text(
                b.event.name,
                modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Art for a round without a video: the dark card in the round's discipline colours (same language
 * as the event cards), with its discipline tags. Title and "Not streamed" sit on top as usual.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlaceholderArt(b: Broadcast, modifier: Modifier = Modifier) {
    val tags = remember(b.key) { DisciplineColors.tags(b) }
    val colors = tags.map { it.color }
    Box(
        modifier
            .background(Color(0xFF14161D))
            .background(
                Brush.linearGradient(
                    colors.map { it.copy(alpha = 0.16f) } + Color.Transparent,
                    start = Offset.Zero,
                    end = Offset.Infinite,
                )
            )
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(4.dp)
                .background(Brush.verticalGradient(if (colors.size > 1) colors else listOf(colors[0], colors[0])))
        )
        Row(
            Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tags.forEachIndexed { i, t ->
                if (i > 0) Text("·", color = Muted, fontSize = 10.sp)
                Text(t.label, color = t.color.copy(alpha = 0.85f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            }
        }
    }
}

/**
 * Rail header + horizontally scrolling cards.
 *  - Remembers the card you left: coming back with Up/Down lands on it (a row you haven't visited
 *    lands on its first card, so entering a row never shifts its cards).
 *  - Back while moved along the row returns to its first card before anything else happens.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun <T> Rail(
    title: String,
    entries: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    /** Called when focus enters this rail (not on moves within it). */
    onFocused: (() -> Unit)? = null,
    /** Card to land on the first time the rail is entered. */
    initialIndex: Int = 0,
    /** Extra requester on the first card (screens use it for Back navigation). */
    firstCard: FocusRequester? = null,
    /** Another row has focus: this one dims so the eye goes to the focused row. */
    dimmed: Boolean = false,
    content: @Composable (T) -> Unit,
) {
    var hadFocus by remember { mutableStateOf(false) }
    val rowAlpha by animateFloatAsState(if (dimmed && !hadFocus) 0.45f else 1f, tween(250), label = "dim")
    // Written on every move along the row but only read in callbacks (focus entering the row,
    // Back), so moving along a row re-renders nothing.
    val lastIndex = rememberSaveable { mutableIntStateOf(initialIndex) }
    val awayFromStart by remember { derivedStateOf { lastIndex.intValue > 0 } }
    // One requester per card, made as cards appear (a plain map, never read while drawing).
    val requesters = remember { HashMap<Any, Pair<FocusRequester, AttachCount>>() }
    fun requester(k: Any) = requesters.getOrPut(k) { FocusRequester() to AttachCount() }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = hadFocus && awayFromStart) {
        lastIndex.intValue = 0
        scope.launch {
            runCatching { state.animateScrollToItem(0) }
            withFrameNanos { }
            entries.firstOrNull()?.let { runCatching { requester(key(it)).first.requestFocus() } }
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = rowAlpha }
            .onFocusChanged {
                if (it.hasFocus && !hadFocus) onFocused?.invoke()
                hadFocus = it.hasFocus
            }
            .padding(top = 20.dp, bottom = 6.dp)
    ) {
        Text(
            title,
            modifier = Modifier.padding(start = Layout.Side, bottom = 8.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Pivot(RailPivot) {
            LazyRow(
                state = state,
                modifier = Modifier
                    .focusProperties {
                        // Back to the card last used; only ever a requester whose card exists right
                        // now (see AttachCount).
                        enter = {
                            val i = lastIndex.intValue.coerceIn(0, (entries.size - 1).coerceAtLeast(0))
                            val r = entries.getOrNull(i)?.let { requesters[key(it)] }
                            if (r != null && r.second.attached) r.first else FocusRequester.Default
                        }
                    }
                    .focusGroup(),
                contentPadding = PaddingValues(horizontal = Layout.Side),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(entries, key = { _, item -> key(item) }) { i, item ->
                    val (req, attached) = requester(key(item))
                    var m: Modifier = Modifier
                        .focusRequester(req)
                        .trackAttach(attached)
                        .onFocusChanged { if (it.hasFocus) lastIndex.intValue = i }
                    if (i == 0 && firstCard != null) m = m.focusRequester(firstCard)
                    Box(m) { content(item) }
                }
            }
        }
    }
}

/** Indeterminate spinner (tv-material has none). */
@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val transition = rememberInfiniteTransition(label = "spin")
    val angle by transition.animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "angle"
    )
    Canvas(modifier.size(size).rotate(angle)) {
        val stroke = 4.dp.toPx()
        drawArc(
            color = Accent,
            startAngle = 0f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(this.size.width - stroke, this.size.height - stroke),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

/** Accent label above hero titles ("LIVE NOW", "REPLAY", league name). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun Kicker(text: String, color: Color = Accent) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        color = color,
    )
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

/** The same text style [factor] times larger (sizes left unspecified stay unspecified). */
private fun androidx.compose.ui.text.TextStyle.scaled(factor: Float): androidx.compose.ui.text.TextStyle =
    if (factor == 1f) this else copy(
        fontSize = if (!fontSize.isUnspecified) fontSize * factor else fontSize,
        lineHeight = if (!lineHeight.isUnspecified) lineHeight * factor else lineHeight,
    )

/** How long focus rests on a round card before its stream is prepared in the background. */
private const val PREPARE_AFTER_MS = 900L
