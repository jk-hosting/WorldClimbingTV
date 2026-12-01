package com.jk.worldclimbingtv.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jk.worldclimbingtv.WctvApp
import com.jk.worldclimbingtv.data.Event
import com.jk.worldclimbingtv.data.EventStatus
import com.jk.worldclimbingtv.data.Flags
import com.jk.worldclimbingtv.data.Format
import com.jk.worldclimbingtv.data.status
import com.jk.worldclimbingtv.ui.theme.Accent
import com.jk.worldclimbingtv.ui.theme.LiveRed
import com.jk.worldclimbingtv.ui.theme.Muted
import com.jk.worldclimbingtv.ui.theme.Silver

val EventCardWidth = 200.dp
/** Room for the city plus two lines (country, dates + status) at a fixed height. */
val EventCardHeight = 128.dp

/** One colour per discipline; combinations blend them. Saturated enough to read on black, used
 *  as washes and accents so the cards stay in the dark UI. */
object DisciplineColors {
    val Boulder = Color(0xFFF5A524)
    val Lead = Color(0xFF2DD4BF)
    val Speed = Color(0xFFFF5C7A)
    val Para = Color(0xFFB388FF)

    data class Tag(val label: String, val color: Color)

    fun tags(e: Event): List<Tag> = tags(e.disciplines, e.isParaclimbing)

    /** A round: its own disciplines (falls back to the event's). */
    fun tags(b: com.jk.worldclimbingtv.data.Broadcast): List<Tag> =
        tags(b.disciplines.ifEmpty { b.event.disciplines }, b.event.isParaclimbing)

    private fun tags(disciplines: List<String>, para: Boolean): List<Tag> {
        if (para) return listOf(Tag("PARACLIMBING", Para))
        return buildList {
            if ("boulder" in disciplines) add(Tag("BOULDER", Boulder))
            if ("lead" in disciplines) add(Tag("LEAD", Lead))
            if ("speed" in disciplines) add(Tag("SPEED", Speed))
        }.ifEmpty { listOf(Tag("EVENT", Accent)) }
    }
}

/** Watched rounds of an event (distinct videos), read from the resume store (recomposes on change). */
data class EventProgress(val watched: Int, val total: Int) {
    val fraction: Float get() = if (total > 0) watched.toFloat() / total else 0f
    val complete: Boolean get() = total > 0 && watched == total
}

@Composable
fun rememberEventProgress(e: Event): EventProgress {
    val resume = WctvApp.instance.resume
    val ids = remember(e) { e.broadcasts.mapNotNull { it.videoId }.distinct() }
    return EventProgress(ids.count { resume.isWatched(it) }, ids.size)
}

/**
 * Event card (home rail and Seasons grid). Calm at rest: a dark card with the discipline stripe
 * and tags; the discipline colour wash fades in on focus. Fixed layout so every card lines up:
 * tags along the top; at the bottom, always in the same place, the city, then flag + country,
 * then the dates with the status at the end of that line (live, countdown, cancelled, not
 * streamed, or how much is watched). The watch-progress line sits in the bottom margin.
 * Cancelled and unstreamed events are dimmed.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EventCard(
    e: Event,
    modifier: Modifier = Modifier,
    /** Fixed width for rails; null fills the grid cell. */
    width: Dp? = null,
    onFocus: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val tags = remember(e) { DisciplineColors.tags(e) }
    val colors = tags.map { it.color }
    val status = remember(e) { e.status() }
    val progress = rememberEventProgress(e)
    val dim = status == EventStatus.Cancelled || status == EventStatus.NotStreamed || status == EventStatus.Elsewhere
    val city = e.location.substringBefore(',').trim()
    val country = e.countryName
        ?: e.location.substringAfter(',', "").trim().ifEmpty { null }
        ?: Flags.name(e.countryCode)
    val flag = remember(e) { Flags.emoji(e.countryCode) }
    val guard = rememberLongClickGuard()
    var focused by remember { mutableStateOf(false) }
    val wash by animateFloatAsState(if (focused) 1f else 0f, tween(220), label = "wash")

    Surface(
        onClick = guard.click(onClick),
        onLongClick = if (onLongClick != null) guard.longClick(onLongClick) else null,
        modifier = (if (width != null) modifier.width(width) else modifier.fillMaxWidth())
            .height(EventCardHeight)
            .then(guard.keyModifier())
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            },
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        shape = ClickableSurfaceDefaults.shape(shape = CardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0xFF121419),
            focusedContainerColor = Color(0xFF1A1D26),
        ),
        border = cardBorder(),
    ) {
        Box(Modifier.fillMaxSize()) {
            // A faint corner glow at rest; the full discipline wash on focus.
            Box(
                Modifier.fillMaxSize().drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            listOf(colors.first().copy(alpha = 0.07f), Color.Transparent),
                            center = Offset.Zero,
                            radius = size.width * 0.7f,
                        )
                    )
                    if (wash > 0f) {
                        drawRect(
                            Brush.linearGradient(
                                colors.map { it.copy(alpha = 0.24f * wash) } + Color.Transparent,
                                start = Offset.Zero,
                                end = Offset(size.width, size.height),
                            )
                        )
                    }
                }
            )
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(4.dp)
                    .background(Brush.verticalGradient(if (colors.size > 1) colors else listOf(colors[0], colors[0])))
            )
            val contentAlpha = if (dim) 0.55f else 1f
            Text(
                buildAnnotatedString {
                    tags.forEachIndexed { i, t ->
                        if (i > 0) withStyle(SpanStyle(color = Muted)) { append(" · ") }
                        withStyle(SpanStyle(color = t.color)) { append(t.label) }
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .graphicsLayer { alpha = contentAlpha }
                    .padding(start = 16.dp, end = 12.dp, top = 11.dp),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .graphicsLayer { alpha = contentAlpha }
                    .padding(start = 16.dp, end = 12.dp, bottom = 12.dp)
            ) {
                Text(
                    city,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Always present (blank when unknown) so the city sits at the same height on every card.
                Text(
                    listOfNotNull(flag, country).joinToString(" ").ifEmpty { " " },
                    style = MaterialTheme.typography.labelMedium,
                    color = Silver,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(Modifier.padding(top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        Format.range(e.startsAt, e.endsAt),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = Silver,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(6.dp))
                    StatusTag(status, progress)
                }
            }
            if (progress.watched > 0 && !dim) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(progress.fraction)
                        .height(3.dp)
                        .background(Accent)
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StatusTag(status: EventStatus?, progress: EventProgress) {
    when (status) {
        EventStatus.Live -> Row(verticalAlignment = Alignment.CenterVertically) {
            LiveDot()
            Spacer(Modifier.width(4.dp))
            Tag("LIVE", LiveRed)
        }
        EventStatus.Cancelled -> Tag("CANCELLED", Muted)
        EventStatus.OnNow -> Tag("ON NOW", Accent)
        is EventStatus.Upcoming -> Tag(
            when (status.days) {
                0L -> "TODAY"
                1L -> "TOMORROW"
                else -> "IN ${status.days} DAYS"
            },
            Accent,
        )
        EventStatus.Elsewhere -> Tag("OTHER SITE", Muted)
        EventStatus.NotStreamed -> Tag("NOT STREAMED", Muted)
        null -> when {
            progress.complete -> Tag("✓ WATCHED", Accent)
            progress.watched > 0 -> Tag("${progress.watched}/${progress.total} WATCHED", Muted)
            else -> Unit
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Tag(text: String, color: Color) {
    Text(text, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, maxLines = 1)
}
