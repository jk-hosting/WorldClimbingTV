package com.jk.worldclimbingtv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import com.jk.worldclimbingtv.ui.components.Pivot
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.jk.worldclimbingtv.data.Broadcast
import com.jk.worldclimbingtv.data.BroadcastState
import com.jk.worldclimbingtv.data.Event
import com.jk.worldclimbingtv.data.Format
import com.jk.worldclimbingtv.ui.components.BroadcastCard
import com.jk.worldclimbingtv.ui.components.NoAutoScroll
import com.jk.worldclimbingtv.ui.components.Rail
import com.jk.worldclimbingtv.ui.components.Wordmark
import com.jk.worldclimbingtv.ui.theme.Layout
import com.jk.worldclimbingtv.ui.theme.Muted
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Brush
import com.jk.worldclimbingtv.data.Thumbs
import com.jk.worldclimbingtv.ui.components.RemoteImage
import com.jk.worldclimbingtv.ui.components.WatchedMenu
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZoneId

private val EventHeaderHeight = 280.dp
private val EventBackdropHeight = 420.dp

/**
 * An event. A static header (event info over a fixed backdrop) and, below it, one rail per
 * competition day. Moving down slides the next day into the same slot; moving up brings the
 * previous one back.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EventScreen(
    event: Event?,
    onOpenBroadcast: (Broadcast) -> Unit,
) {
    if (event == null) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Text("Event not found.", color = Muted)
        }
        return
    }

    val zone = ZoneId.systemDefault()
    val days = remember(event) {
        event.broadcasts.groupBy { it.startsAt.atZone(zone).toLocalDate() }.toSortedMap().values.toList()
    }
    var lastKey by rememberSaveable { mutableStateOf<String?>(null) }

    // First landing: the top of the page, first card of the first day. Coming back from the
    // player lands on the card that was played.
    val initialKey = remember(event) { days.firstOrNull()?.firstOrNull()?.key }
    // Taken once when the screen opens: lastKey is written on every move but never read while
    // drawing, so moving between cards re-renders nothing.
    val targetKey = remember(event) { Snapshot.withoutReadObservation { lastKey } ?: initialKey }
    val targetDay = remember(event) { days.indexOfFirst { day -> day.any { it.key == targetKey } }.coerceAtLeast(0) }
    val requester = remember { FocusRequester() }
    val firstCard = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var focusedDay by remember { mutableIntStateOf(targetDay) }
    val artUrls = remember(event) { event.artworkUrls }
    var menuFor by remember { mutableStateOf<Broadcast?>(null) }

    // Back from a later day (already on its first card; the row handles that step) returns to the
    // first day. Back there falls through and leaves the event.
    BackHandler(enabled = focusedDay > 0) {
        focusedDay = 0
        scope.launch {
            runCatching { listState.scrollToItem(0) }
            repeat(2) { withFrameNanos { } }
            runCatching { firstCard.requestFocus() }
        }
    }

    LaunchedEffect(event) {
        // Compose the target's rail first; lazy lists only compose what is on screen.
        runCatching { listState.scrollToItem(targetDay) }
        delay(80)
        runCatching { requester.requestFocus() }
    }

    menuFor?.let { b -> WatchedMenu(b) { menuFor = null } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Static header background: the climbing wall plus one fixed backdrop for the whole event
        // (its final's thumbnail, else the next round that has one). The backdrop is taller than the
        // header and runs on behind the rows, fading out smoothly, so there is no hard edge.
        Box(Modifier.fillMaxWidth().height(EventHeaderHeight)) { HeroAmbient() }
        if (artUrls.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxWidth(0.68f)
                    .height(EventBackdropHeight)
            ) {
                RemoteImage(artUrls, Modifier.fillMaxSize(), shimmer = false, highQuality = true)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(
                            0f to Color.Black,
                            0.30f to Color.Black.copy(alpha = 0.72f),
                            0.65f to Color.Black.copy(alpha = 0.18f),
                            1f to Color.Transparent,
                        )
                    )
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.38f to Color.Transparent,
                            0.58f to Color.Black.copy(alpha = 0.45f),
                            0.78f to Color.Black.copy(alpha = 0.85f),
                            1f to Color.Black,
                        )
                    )
                )
            }
        }

        Column(Modifier.fillMaxSize()) {
            // Header and event info never scroll.
            Column(Modifier.fillMaxWidth().height(EventHeaderHeight)) {
                Wordmark(Modifier.padding(horizontal = Layout.Side, vertical = Layout.BarInset + 6.dp))
                HeroText(HeroItem.OfEvent(event)) {
                    val streams = event.broadcasts.count { it.isPlayable }
                    Text(
                        "$streams ${if (streams == 1) "stream" else "streams"} · ${Format.range(event.startsAt, event.endsAt)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                    )
                }
            }
            // Only the day rows move: the focused day always sits in the same slot right under the
            // header; the previous day leaves completely (the list clips at its top edge).
            Pivot(NoAutoScroll) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    // Lets the last day scroll up into the slot like the others.
                    contentPadding = PaddingValues(bottom = 300.dp),
                ) {
                    days.forEachIndexed { d, broadcasts ->
                        val title = Format.day(broadcasts.first().startsAt)
                        item(key = title) {
                            val startIndex = broadcasts.indexOfFirst { it.key == targetKey }.coerceAtLeast(0)
                            val railState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
                            Rail(
                                title, broadcasts, key = { it.key }, state = railState,
                                initialIndex = startIndex,
                                firstCard = if (d == 0) firstCard else null,
                                dimmed = focusedDay != d,
                                onFocused = {
                                    focusedDay = d
                                    scope.launch { runCatching { listState.animateScrollToItem(d) } }
                                },
                            ) { b ->
                                BroadcastCard(
                                    b,
                                    showEvent = false,
                                    modifier = if (b.key == targetKey) Modifier.focusRequester(requester) else Modifier,
                                    onFocus = { lastKey = b.key },
                                    onLongClick = if (b.isPlayable) ({ menuFor = b }) else null,
                                    onClick = { onOpenBroadcast(b) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
