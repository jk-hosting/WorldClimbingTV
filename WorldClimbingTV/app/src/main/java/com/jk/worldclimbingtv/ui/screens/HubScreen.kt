package com.jk.worldclimbingtv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import com.jk.worldclimbingtv.ui.components.Pivot
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.jk.worldclimbingtv.WctvApp
import com.jk.worldclimbingtv.data.Broadcast
import com.jk.worldclimbingtv.data.Format
import com.jk.worldclimbingtv.data.BroadcastState
import com.jk.worldclimbingtv.data.CalendarState
import com.jk.worldclimbingtv.data.Event
import com.jk.worldclimbingtv.ui.components.BroadcastCard
import com.jk.worldclimbingtv.ui.components.EventCard
import com.jk.worldclimbingtv.ui.components.HeroButton
import com.jk.worldclimbingtv.ui.components.NavPill
import com.jk.worldclimbingtv.ui.components.NoAutoScroll
import com.jk.worldclimbingtv.ui.components.Rail
import com.jk.worldclimbingtv.ui.components.Spinner
import com.jk.worldclimbingtv.ui.components.WatchedMenu
import com.jk.worldclimbingtv.ui.components.Wordmark
import com.jk.worldclimbingtv.ui.theme.Layout
import com.jk.worldclimbingtv.ui.theme.Muted
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.onFocusChanged
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.jk.worldclimbingtv.ui.components.Badge
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.jk.worldclimbingtv.ui.components.DisciplineColors
import com.jk.worldclimbingtv.ui.components.EventCardWidth
import com.jk.worldclimbingtv.ui.components.EventWatchedMenu
import com.jk.worldclimbingtv.ui.components.LiveDot
import com.jk.worldclimbingtv.ui.theme.Accent
import com.jk.worldclimbingtv.ui.components.Kicker
import com.jk.worldclimbingtv.ui.theme.LiveRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

private data class HubContent(
    val featured: HeroItem?,
    val rails: List<HubRail>,
    val emptyNote: String?,
    /** A stream that is live now (for the top bar's LIVE pill). */
    val live: Broadcast?,
)

private sealed interface HubRail {
    val title: String

    data class Broadcasts(override val title: String, val items: List<Broadcast>) : HubRail
    data class Events(override val title: String, val items: List<Event>) : HubRail
}

private fun buildHub(state: CalendarState, now: Instant, inProgress: List<String>): HubContent {
    val seasons = state.seasons
    val all = seasons.flatMap { s -> s.events.flatMap { it.broadcasts } }
    val byVideo = HashMap<String, Broadcast>()
    all.forEach { b -> b.videoId?.let { byVideo.putIfAbsent(it, b) } }
    val continueWatching = inProgress.mapNotNull { byVideo[it] }
    val live = all.filter { it.state(now) == BroadcastState.LIVE }.sortedBy { it.startsAt }
    val upNext = all.filter { it.state(now) == BroadcastState.UPCOMING }.sortedBy { it.startsAt }.take(20)
    val replays = all.filter { it.state(now) == BroadcastState.REPLAY }.sortedByDescending { it.startsAt }

    // Discipline rails come from the newest season that has replays.
    val season = seasons.firstOrNull { s -> s.events.any { e -> e.broadcasts.any { it.state(now) == BroadcastState.REPLAY } } }
    val seasonReplays = replays.filter { it.event.season == season?.year }

    val rails = buildList {
        if (live.isNotEmpty()) add(HubRail.Broadcasts("Live now", live))
        if (continueWatching.isNotEmpty()) add(HubRail.Broadcasts("Continue watching", continueWatching))
        if (upNext.isNotEmpty()) add(HubRail.Broadcasts("Up next", upNext))
        seasons.firstOrNull()?.let { s ->
            add(HubRail.Events("${s.year} events", s.events.sortedByDescending { it.startsAt }))
        }
        if (season != null) {
            for (d in listOf("boulder", "lead", "speed")) {
                val items = seasonReplays.filter { !it.event.isParaclimbing && d in it.disciplines }
                if (items.isNotEmpty()) add(HubRail.Broadcasts("${d.replaceFirstChar { it.uppercase() }} · ${season.year}", items))
            }
            val para = seasonReplays.filter { it.event.isParaclimbing }
            if (para.isNotEmpty()) add(HubRail.Broadcasts("Paraclimbing · ${season.year}", para))
        }
    }

    val featured = (live.firstOrNull() ?: continueWatching.firstOrNull() ?: upNext.firstOrNull { it.videoId != null }
        ?: upNext.firstOrNull() ?: replays.firstOrNull())?.let { HeroItem.Of(it) }

    val emptyNote = if (live.isEmpty() && upNext.isEmpty() && seasons.isNotEmpty()) {
        "No upcoming events are published yet. The ${seasons.first().year + 1} calendar appears here automatically."
    } else null

    return HubContent(featured, rails, emptyNote, live.firstOrNull { it.isPlayable } ?: live.firstOrNull())
}

private val HubAmbientHeight = 250.dp

/**
 * Home.
 *  - Top bar: "World Climbing TV" always stays; Seasons and Refresh only show with the hero.
 *  - Hero (featured broadcast, compact, Watch/Event buttons): collapses with a shrink-and-fade when
 *    focus moves into the rails, and comes back on Up from the first rail or on Back.
 *  - Rails: the focused rail always snaps into the same slot at the top of the rails area; the
 *    previous one leaves completely.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HubScreen(
    state: CalendarState,
    onRefresh: () -> Unit,
    onSeasons: () -> Unit,
    onInfo: () -> Unit,
    onOpenEvent: (Event) -> Unit,
    onOpenBroadcast: (Broadcast) -> Unit,
) {
    // Re-evaluate live/upcoming states every minute.
    val now by produceState(Instant.now()) {
        while (true) {
            delay(60_000)
            value = Instant.now()
        }
    }
    val resume = WctvApp.instance.resume
    val inProgress = resume.inProgress()
    val content = remember(state.seasons, now, inProgress) { buildHub(state, now, inProgress) }

    var lastFocusedKey by rememberSaveable { mutableStateOf<String?>(null) }
    // The card to come back to, taken once when the screen opens. lastFocusedKey itself is written
    // on every move but never read while drawing, so moving around re-renders nothing.
    val restoreKey = remember { Snapshot.withoutReadObservation { lastFocusedKey } }
    var heroVisible by rememberSaveable { mutableStateOf(true) }
    var focusedRail by remember { mutableStateOf(-1) }
    var menuFor by remember { mutableStateOf<Broadcast?>(null) }
    var pendingFocus by remember { mutableStateOf<FocusRequester?>(null) }
    val heroButton = remember { FocusRequester() }
    val seasonsPill = remember { FocusRequester() }
    val restoreRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val railStart = if (content.emptyNote != null) 1 else 0

    fun showHero() {
        heroVisible = true
        focusedRail = -1
        scope.launch { runCatching { listState.scrollToItem(0) } }
        pendingFocus = heroButton
    }

    // Focus moves once the (possibly just re-shown) hero is composed.
    LaunchedEffect(pendingFocus) {
        val target = pendingFocus ?: return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        if (runCatching { target.requestFocus() }.isFailure) runCatching { seasonsPill.requestFocus() }
        pendingFocus = null
    }

    LaunchedEffect(content.rails.isNotEmpty()) {
        if (content.rails.isEmpty()) return@LaunchedEffect
        delay(60)
        val restored = restoreKey != null && !heroVisible && runCatching { restoreRequester.requestFocus() }.isSuccess
        if (!restored) showHero()
    }

    // Back from a rail (already on its first card; the rail handles that step) brings the hero
    // back. Back on the hero falls through and closes the app.
    BackHandler(enabled = focusedRail >= 0 && state.seasons.isNotEmpty()) { showHero() }

    fun focusModifier(key: String): Modifier =
        if (key == restoreKey) Modifier.focusRequester(restoreRequester) else Modifier

    menuFor?.let { b -> WatchedMenu(b) { menuFor = null } }
    var eventMenuFor by remember { mutableStateOf<Event?>(null) }
    eventMenuFor?.let { e -> EventWatchedMenu(e) { eventMenuFor = null } }

    // The hero's glow and route take the featured event's discipline colour.
    val heroTint by animateColorAsState(
        (content.featured as? HeroItem.Of)?.broadcast?.let { DisciplineColors.tags(it).first().color } ?: Accent,
        tween(600),
        label = "heroTint",
    )

    // Rails offset below the hero: snaps into place the first time, then slides.
    var heroHeightPx by remember { mutableIntStateOf(0) }
    val railsOffset = remember { Animatable(0f) }
    var offsetSettled by remember { mutableStateOf(false) }
    LaunchedEffect(heroVisible, heroHeightPx) {
        val target = if (heroVisible) heroHeightPx.toFloat() else 0f
        if (!offsetSettled) {
            if (heroVisible && heroHeightPx == 0) return@LaunchedEffect // not measured yet
            railsOffset.snapTo(target)
            offsetSettled = true
        } else {
            railsOffset.animateTo(target, tween(320))
        }
    }

    // The climbing-wall background keeps its size (no squashing) and fades out with the hero.
    val ambientAlpha by animateFloatAsState(
        targetValue = if (heroVisible || state.seasons.isEmpty()) 1f else 0f,
        animationSpec = tween(320),
        label = "ambient",
    )

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxWidth().height(HubAmbientHeight).graphicsLayer { alpha = ambientAlpha }) {
            HeroAmbient(tint = heroTint)
        }
        Column(Modifier.fillMaxSize()) {
            HubTopBar(
                loading = state.loading,
                live = content.live,
                onLive = { content.live?.let(onOpenBroadcast) },
                // Refresh failed but the saved calendar is shown: say so quietly.
                note = state.error.takeIf { state.seasons.isNotEmpty() },
                showActions = heroVisible || state.seasons.isEmpty(),
                onSeasons = onSeasons,
                onInfo = onInfo,
                onRefresh = onRefresh,
                seasonsRequester = seasonsPill,
            )
            if (state.seasons.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (state.loading) Spinner() else Text(
                        state.error ?: "No calendar data.",
                        color = Muted,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            } else {
              // The hero sits over the top of this area and fades in place; the rails slide down to
              // make room for it and back up when it goes. The slide only moves the list (a
              // placement offset): nothing is re-measured while it animates.
              Box(Modifier.fillMaxWidth().weight(1f)) {
                Pivot(NoAutoScroll) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .offset { IntOffset(0, railsOffset.value.roundToInt()) }
                            .onPreviewKeyEvent { e ->
                                // Up from the first rail brings the hero (and its buttons) back.
                                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp && focusedRail == 0) {
                                    showHero()
                                    true
                                } else false
                            },
                        // Lets the last rail scroll up into the top slot like the others.
                        contentPadding = PaddingValues(bottom = 320.dp),
                    ) {
                        content.emptyNote?.let { note ->
                            item(key = "note") {
                                Text(
                                    note,
                                    modifier = Modifier.padding(start = Layout.Side, top = 6.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Muted,
                                )
                            }
                        }
                        content.rails.forEachIndexed { i, rail ->
                            item(key = "rail:${rail.title}") {
                                val onFocused = {
                                    focusedRail = i
                                    heroVisible = false
                                    scope.launch { runCatching { listState.animateScrollToItem(railStart + i) } }
                                    Unit
                                }
                                when (rail) {
                                    is HubRail.Broadcasts -> Rail(
                                        rail.title, rail.items, key = { it.key },
                                        onFocused = onFocused,
                                        dimmed = focusedRail >= 0 && focusedRail != i,
                                    ) { b ->
                                        BroadcastCard(
                                            b,
                                            modifier = focusModifier("${rail.title}|${b.key}"),
                                            onFocus = { lastFocusedKey = "${rail.title}|${b.key}" },
                                            onLongClick = if (b.isPlayable) ({ menuFor = b }) else null,
                                            onClick = { onOpenBroadcast(b) },
                                        )
                                    }
                                    is HubRail.Events -> Rail(
                                        rail.title, rail.items, key = { it.key },
                                        onFocused = onFocused,
                                        dimmed = focusedRail >= 0 && focusedRail != i,
                                    ) { e ->
                                        EventCard(
                                            e,
                                            width = EventCardWidth,
                                            modifier = focusModifier("${rail.title}|${e.key}"),
                                            onFocus = { lastFocusedKey = "${rail.title}|${e.key}" },
                                            onLongClick = if (e.broadcasts.any { it.isPlayable }) ({ eventMenuFor = e }) else null,
                                            onClick = { onOpenEvent(e) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // Called by full name: inside this Box (within the Column) Kotlin would otherwise pick
                // the Column-scoped overload, which isn't allowed here.
                androidx.compose.animation.AnimatedVisibility(
                    visible = heroVisible,
                    enter = fadeIn(tween(320)) + slideInVertically(tween(320)) { -it / 10 },
                    exit = fadeOut(tween(200)) + slideOutVertically(tween(320)) { -it / 10 },
                ) {
                    CompactHero(
                        item = content.featured,
                        modifier = Modifier
                            .onSizeChanged { heroHeightPx = it.height }
                            .onFocusChanged { if (it.hasFocus) focusedRail = -1 },
                    ) {
                        HeroActions(content.featured, resume, heroButton, onOpenBroadcast, onOpenEvent)
                    }
                }
              }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HubTopBar(
    loading: Boolean,
    live: Broadcast?,
    onLive: () -> Unit,
    note: String?,
    showActions: Boolean,
    onSeasons: () -> Unit,
    onInfo: () -> Unit,
    onRefresh: () -> Unit,
    seasonsRequester: FocusRequester? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(horizontal = Layout.Side),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Wordmark()
        Spacer(Modifier.width(16.dp))
        // Something is live: a pulsing pill that opens it.
        AnimatedVisibility(visible = live != null, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
            LivePill(onClick = onLive)
        }
        AnimatedVisibility(visible = showActions, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
            NavPill(
                "Seasons",
                modifier = if (seasonsRequester != null) Modifier.focusRequester(seasonsRequester) else Modifier,
                onClick = onSeasons,
            )
        }
        Spacer(Modifier.weight(1f))
        if (note != null) {
            Text(note, style = MaterialTheme.typography.labelMedium, color = Muted, maxLines = 1)
        }
        AnimatedVisibility(visible = showActions, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NavPill("Info", onClick = onInfo)
                NavPill(if (loading) "Refreshing…" else "Refresh", onClick = onRefresh)
            }
        }
    }
}

/** The home hero, compact: kicker, one-line title, details with discipline tags, small buttons. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CompactHero(item: HeroItem?, modifier: Modifier = Modifier, actions: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(start = Layout.Side, end = Layout.Side, top = 2.dp, bottom = 18.dp)) {
        if (item is HeroItem.Of) {
            val b = item.broadcast
            when (b.state()) {
                BroadcastState.LIVE -> Kicker("Live now", LiveRed)
                BroadcastState.UPCOMING -> Kicker("Up next · ${Format.countdown(b.startsAt)}")
                BroadcastState.REPLAY -> Kicker("Replay")
                BroadcastState.NO_STREAM -> Kicker("Not streamed", Muted)
                BroadcastState.EXTERNAL -> Kicker("Streams elsewhere", Muted)
            }
            Text(
                item.event.name,
                modifier = Modifier.padding(top = 4.dp).width(760.dp),
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, lineHeight = 32.sp),
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOf(b.title, Format.dayTime(b.startsAt), item.event.place).joinToString("  •  "),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                b.disciplines.ifEmpty { item.event.disciplines }.forEach {
                    Spacer(Modifier.width(8.dp))
                    Badge(Format.discipline(it))
                }
                if (item.event.isParaclimbing) {
                    Spacer(Modifier.width(8.dp))
                    Badge("Paraclimbing")
                }
            }
            Box(Modifier.padding(top = 14.dp)) { actions() }
        }
    }
}

@Composable
private fun HeroActions(
    item: HeroItem?,
    resume: com.jk.worldclimbingtv.data.ResumeStore,
    heroButton: FocusRequester,
    onOpenBroadcast: (Broadcast) -> Unit,
    onOpenEvent: (Event) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (item is HeroItem.Of && item.broadcast.isPlayable) {
            val saved = item.broadcast.videoId?.let { resume.resumePosition(it) }
            val entry = item.broadcast.videoId?.let { resume.get(it) }
            val label = when {
                item.broadcast.state() == BroadcastState.LIVE -> "▶  Watch live"
                item.broadcast.state() == BroadcastState.UPCOMING -> "▶  Watch when live"
                saved != null && entry != null ->
                    "▶  Resume · ${Format.duration(entry.durationMs - entry.positionMs)} left"
                else -> "▶  Watch"
            }
            HeroButton(label, primary = true, compact = true, onClick = { onOpenBroadcast(item.broadcast) }, focusRequester = heroButton)
            HeroButton("Event", primary = false, compact = true, onClick = { onOpenEvent(item.event) })
        } else if (item != null) {
            HeroButton("Open event", primary = true, compact = true, onClick = { onOpenEvent(item.event) }, focusRequester = heroButton)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LivePill(onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = onClick,
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = LiveRed.copy(alpha = 0.16f),
            focusedContainerColor = LiveRed.copy(alpha = 0.28f),
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, LiveRed), shape = shape)),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LiveDot()
            Spacer(Modifier.width(8.dp))
            Text("LIVE", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = LiveRed)
        }
    }
}
