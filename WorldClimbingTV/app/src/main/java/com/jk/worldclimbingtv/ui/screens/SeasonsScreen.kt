package com.jk.worldclimbingtv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.jk.worldclimbingtv.data.CalendarState
import com.jk.worldclimbingtv.data.Category
import com.jk.worldclimbingtv.data.Event
import com.jk.worldclimbingtv.data.EventStatus
import com.jk.worldclimbingtv.data.Format
import com.jk.worldclimbingtv.data.Series
import com.jk.worldclimbingtv.data.displayName
import com.jk.worldclimbingtv.data.isCancelled
import com.jk.worldclimbingtv.data.series
import com.jk.worldclimbingtv.data.status
import com.jk.worldclimbingtv.ui.components.AttachCount
import com.jk.worldclimbingtv.ui.components.EventWatchedMenu
import com.jk.worldclimbingtv.ui.components.NavPill
import com.jk.worldclimbingtv.ui.components.Pivot
import com.jk.worldclimbingtv.ui.components.PivotSpec
import com.jk.worldclimbingtv.ui.components.RailPivot
import com.jk.worldclimbingtv.ui.components.EventCard
import com.jk.worldclimbingtv.ui.components.PillRow
import com.jk.worldclimbingtv.ui.components.DisciplineColors
import com.jk.worldclimbingtv.ui.components.Wordmark
import com.jk.worldclimbingtv.ui.components.rememberEventProgress
import com.jk.worldclimbingtv.ui.components.trackAttach
import com.jk.worldclimbingtv.ui.theme.Layout
import com.jk.worldclimbingtv.ui.theme.Muted
import com.jk.worldclimbingtv.ui.theme.Accent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

/** Keeps a group's header in view above its first row when that row takes focus. */
private val SeasonGridPivot = PivotSpec(parentFraction = 0.12f)

/**
 * Seasons: year pills, then category pills (All / Boulder / Lead / Speed / Para; moving along
 * either row switches the grid), a line describing the focused event (or the selection), and the
 * season's events grouped by series under headers: World Climbing's series first, then each
 * Games. Boulder, Lead and Speed include combined events; Para shows paraclimbing only.
 *
 * Focus: the current season opens on its live or next upcoming event; coming back from an event
 * lands on it again. Up from the grid goes to the selected category, then the selected year.
 * Back in the grid returns to the top and the category row; Back there leaves the screen.
 * Long-press an event to mark all of its streams watched or unwatched.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SeasonsScreen(
    state: CalendarState,
    initialYear: Int?,
    onOpenEvent: (Event) -> Unit,
) {
    val seasons = state.seasons
    var selectedYear by rememberSaveable { mutableStateOf(initialYear ?: seasons.firstOrNull()?.year) }
    var category by rememberSaveable { mutableStateOf(Category.All) }
    var lastEventKey by rememberSaveable { mutableStateOf<String?>(null) }
    var focusedEvent by remember { mutableStateOf<Event?>(null) }
    var menuFor by remember { mutableStateOf<Event?>(null) }
    val season = seasons.firstOrNull { it.year == selectedYear } ?: seasons.firstOrNull()
    val isCurrentSeason = season != null && season.year == seasons.firstOrNull()?.year
    val now = remember { Instant.now() }

    val groups: List<Pair<Series, List<Event>>> = remember(season, category) {
        season?.events.orEmpty()
            .filter { category.matches(it) }
            .groupBy { it.series }
            .map { (series, list) -> series to list.sortedBy { it.startsAt } }
            .sortedWith(compareBy({ it.first.order }, { it.second.first().startsAt }))
    }
    val events = remember(groups) { groups.flatMap { it.second } }
    // Grid position of each event (every group's header takes a slot).
    val gridIndex = remember(groups) {
        var i = 0
        buildMap { groups.forEach { (_, list) -> i++; list.forEach { put(it.key, i++) } } }
    }
    // Where the current season starts: what's live, else the next event that hasn't finished.
    val startKey = remember(events, isCurrentSeason) {
        if (!isCurrentSeason) events.firstOrNull()?.key
        else (events.firstOrNull { it.status(now) == EventStatus.Live }
            ?: events.filter { !it.isCancelled && !it.endsAt.isBefore(now) }.minByOrNull { it.startsAt }
            ?: events.firstOrNull())?.key
    }
    // lastEventKey and focusedEvent change on every move. They are read only in callbacks and in
    // the small line under the filters, so moving around the grid re-renders nothing else.
    val entryKey = remember { Snapshot.withoutReadObservation { lastEventKey } }
    // One requester per card, made as cards appear (a plain map, never read while drawing).
    val cardRequesters = remember { HashMap<String, Pair<FocusRequester, AttachCount>>() }
    fun cardRequester(key: String) = cardRequesters.getOrPut(key) { FocusRequester() to AttachCount() }

    val yearRequester = remember { FocusRequester() }
    val categoryRequester = remember { FocusRequester() }
    val yearAttached = remember { AttachCount() }
    val categoryAttached = remember { AttachCount() }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var gridHasFocus by remember { mutableStateOf(false) }

    // Opening: back on the event you came from, else the current season's live / next event.
    LaunchedEffect(Unit) {
        delay(60)
        val key = entryKey?.takeIf { it in gridIndex } ?: startKey.takeIf { isCurrentSeason }
        val index = key?.let { gridIndex[it] }
        if (key != null && index != null) {
            runCatching { gridState.scrollToItem((index - 1).coerceAtLeast(0)) }
            repeat(2) { withFrameNanos { } }
            if (runCatching { cardRequester(key).first.requestFocus() }.isSuccess) return@LaunchedEffect
        }
        runCatching { yearRequester.requestFocus() }
    }

    // Another season or category starts at the top of its grid.
    var shown by rememberSaveable { mutableStateOf("${season?.year}/$category") }
    LaunchedEffect(season?.year, category) {
        val current = "${season?.year}/$category"
        if (current != shown) {
            shown = current
            runCatching { gridState.scrollToItem(0) }
        }
    }

    BackHandler(enabled = gridHasFocus) {
        scope.launch {
            runCatching { gridState.animateScrollToItem(0) }
            withFrameNanos { }
            runCatching { categoryRequester.requestFocus() }
        }
    }

    menuFor?.let { e -> EventWatchedMenu(e) { menuFor = null } }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Layout.Side, vertical = Layout.BarInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Wordmark()
            Spacer(Modifier.width(24.dp))
            Text(
                "Seasons",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Years, then categories: the selection slides from pill to pill.
        PillRow(
            items = seasons,
            selected = season,
            label = { it.year.toString() },
            key = { it.year },
            onSelect = { selectedYear = it.year },
            focusRequester = yearRequester,
            attached = yearAttached,
        )
        PillRow(
            items = Category.values().toList(),
            selected = category,
            label = { it.label },
            key = { it.name },
            onSelect = { category = it },
            focusRequester = categoryRequester,
            attached = categoryAttached,
            modifier = Modifier.padding(top = 10.dp),
            accent = { it.color },
        )

        // The focused event, else what the selection holds (only this line re-renders on moves).
        InfoLine(
            focused = { focusedEvent?.takeIf { gridHasFocus && it.key in gridIndex } },
            season = season,
            category = category,
            events = events,
        )

        if (season != null && events.isEmpty()) {
            Text(
                "No ${category.label.lowercase()} events in ${season.year}.",
                modifier = Modifier.padding(start = Layout.Side, top = 24.dp),
                style = MaterialTheme.typography.titleSmall,
                color = Muted,
            )
        }

        if (season != null && events.isNotEmpty()) {
            Pivot(SeasonGridPivot) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onFocusChanged { gridHasFocus = it.hasFocus }
                        .focusProperties {
                            // Back to the card last used in this grid, else the start card.
                            enter = {
                                val k = lastEventKey?.takeIf { it in gridIndex } ?: startKey
                                val r = k?.let { cardRequesters[it] }
                                if (r != null && r.second.attached) r.first else FocusRequester.Default
                            }
                        }
                        .focusGroup(),
                    contentPadding = PaddingValues(start = Layout.Side, end = Layout.Side, top = 4.dp, bottom = 300.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    groups.forEachIndexed { gi, (series, list) ->
                        item(key = "h:${series.name}", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                            SeriesHeader(series.name, list.size, first = gi == 0)
                        }
                        items(list.size, key = { list[it].key }, contentType = { "event" }) { i ->
                            val e = list[i]
                            val (req, attached) = cardRequester(e.key)
                            EventCard(
                                e,
                                modifier = Modifier.focusRequester(req).trackAttach(attached),
                                onFocus = {
                                    lastEventKey = e.key
                                    focusedEvent = e
                                },
                                onLongClick = if (e.broadcasts.any { it.isPlayable }) ({ menuFor = e }) else null,
                                onClick = { onOpenEvent(e) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Series name, event count and a hairline across the grid. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SeriesHeader(name: String, count: Int, first: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(top = if (first) 6.dp else 16.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.width(10.dp))
        Text("$count", style = MaterialTheme.typography.labelLarge, color = Muted)
        Spacer(Modifier.width(14.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Color.White.copy(alpha = 0.12f)))
    }
}

/** "World Climbing Series Bern 2026 · 22–24 May 2026 · 6 streams · 2 of 6 watched". */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FocusedEventLine(e: Event) {
    val progress = rememberEventProgress(e)
    val streams = progress.total
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)) { append(e.displayName) }
            withStyle(SpanStyle(color = Muted)) {
                append("  ·  ${Format.range(e.startsAt, e.endsAt)}")
                append("  ·  $streams ${if (streams == 1) "stream" else "streams"}")
                if (streams > 0) append("  ·  ${progress.watched} of $streams watched")
            }
        },
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Category pill colour: the discipline's own (as on the cards), blue for All. */
private val Category.color: Color
    get() = when (this) {
        Category.All -> Accent
        Category.Boulder -> DisciplineColors.Boulder
        Category.Lead -> DisciplineColors.Lead
        Category.Speed -> DisciplineColors.Speed
        Category.Para -> DisciplineColors.Para
    }

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun InfoLine(focused: () -> Event?, season: com.jk.worldclimbingtv.data.Season?, category: Category, events: List<Event>) {
    Box(Modifier.fillMaxWidth().height(30.dp).padding(start = Layout.Side, end = Layout.Side, top = 10.dp)) {
        val e = focused()
        if (e != null) {
            FocusedEventLine(e)
        } else if (season != null) {
            val streams = remember(events) { events.sumOf { ev -> ev.broadcasts.count { it.isPlayable } } }
            Text(
                "${if (category == Category.All) "All events" else category.label} · ${season.year} · " +
                    "${events.size} ${if (events.size == 1) "event" else "events"} · $streams streams",
                style = MaterialTheme.typography.bodyMedium,
                color = Muted,
                maxLines = 1,
            )
        }
    }
}
