package com.jk.worldclimbingtv.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import com.jk.worldclimbingtv.ui.theme.Accent
import com.jk.worldclimbingtv.ui.theme.Indigo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.jk.worldclimbingtv.data.Broadcast
import com.jk.worldclimbingtv.data.BroadcastState
import com.jk.worldclimbingtv.data.Event
import com.jk.worldclimbingtv.data.Format
import com.jk.worldclimbingtv.ui.components.Badge
import com.jk.worldclimbingtv.ui.components.Kicker
import com.jk.worldclimbingtv.ui.theme.Layout
import com.jk.worldclimbingtv.ui.theme.LiveRed
import com.jk.worldclimbingtv.ui.theme.Muted

/** What the hero shows: a broadcast or an event (the hero mirrors the focused card, as in Beam). */
sealed interface HeroItem {
    val key: String
    val event: Event

    data class Of(val broadcast: Broadcast) : HeroItem {
        override val key get() = broadcast.key
        override val event get() = broadcast.event
    }

    data class OfEvent(override val event: Event) : HeroItem {
        override val key get() = "event:${event.key}"
    }
}

val HeroItem.artVideoId: String?
    get() = when (this) {
        is HeroItem.Of -> broadcast.videoId ?: event.artworkVideoId
        is HeroItem.OfEvent -> event.artworkVideoId
    }

private data class Hold(val x: Float, val y: Float, val w: Float, val h: Float, val rotation: Float, val color: Color, val alpha: Float)

private val RouteBlue = Color(0xFF7EA6FF)

// One highlighted route of blue holds rising to the top right, plus faint holds of other routes.
private val Holds = listOf(
    Hold(0.60f, 0.84f, 30f, 22f, 15f, RouteBlue, 0.55f),
    Hold(0.66f, 0.62f, 24f, 18f, -20f, RouteBlue, 0.55f),
    Hold(0.73f, 0.70f, 20f, 15f, 30f, RouteBlue, 0.50f),
    Hold(0.77f, 0.45f, 32f, 22f, -10f, RouteBlue, 0.55f),
    Hold(0.84f, 0.32f, 22f, 17f, 25f, RouteBlue, 0.55f),
    Hold(0.89f, 0.16f, 28f, 20f, -25f, RouteBlue, 0.55f),
    Hold(0.70f, 0.30f, 18f, 14f, 10f, Color(0xFFF5A524), 0.22f),
    Hold(0.93f, 0.52f, 26f, 18f, -30f, Color(0xFF2DD4BF), 0.20f),
    Hold(0.82f, 0.74f, 20f, 15f, 20f, Color(0xFFFF5C7A), 0.20f),
    Hold(0.97f, 0.30f, 16f, 12f, 0f, Color(0xFFB388FF), 0.22f),
)

/**
 * Static home hero: a dark climbing wall (bolt-hole grid and holds, one blue route) under soft
 * glows, faded to black behind the text on the left and into the page below. The same for every
 * item, so the hero text always reads cleanly.
 */
@Composable
fun BoxScope.HeroAmbient(
    /** Main glow and the highlighted route (home: the featured event's discipline colour). */
    tint: Color = Accent,
) {
    // Clipped: the glows are drawn partly outside the area and must not spill onto the rails below.
    Canvas(Modifier.matchParentSize().clipToBounds()) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(0f to Color(0xFF0A0E1A), 1f to Color.Black))
        drawCircle(
            brush = Brush.radialGradient(
                listOf(tint.copy(alpha = 0.24f), Color.Transparent),
                center = Offset(w * 0.82f, -h * 0.10f),
                radius = w * 0.55f,
            ),
            radius = w * 0.55f,
            center = Offset(w * 0.82f, -h * 0.10f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Indigo.copy(alpha = 0.18f), Color.Transparent),
                center = Offset(w * 1.0f, h * 0.60f),
                radius = w * 0.38f,
            ),
            radius = w * 0.38f,
            center = Offset(w * 1.0f, h * 0.60f),
        )
        // Bolt-hole grid, fading out from a point on the right.
        val step = 28.dp.toPx()
        val dot = 1.8.dp.toPx()
        val cx = w * 0.78f
        val cy = h * 0.42f
        var x = (w * 0.38f / step).toInt() * step
        while (x <= w + step) {
            var y = 0f
            while (y <= h + step) {
                val dist = kotlin.math.hypot(x - cx, y - cy) / (w * 0.5f)
                val a = (1f - dist).coerceAtLeast(0f) * 0.16f
                if (a > 0.005f) drawCircle(Color.White.copy(alpha = a), dot, Offset(x, y))
                y += step
            }
            x += step
        }
        // Holds, each with its bolt.
        for (hold in Holds) {
            val center = Offset(w * hold.x, h * hold.y)
            val hw = hold.w.dp.toPx()
            val hh = hold.h.dp.toPx()
            rotate(hold.rotation, center) {
                drawRoundRect(
                    color = (if (hold.color == RouteBlue) tint else hold.color).copy(alpha = hold.alpha),
                    topLeft = Offset(center.x - hw / 2, center.y - hh / 2),
                    size = Size(hw, hh),
                    cornerRadius = CornerRadius(minOf(hw, hh) * 0.48f),
                )
                drawCircle(Color.Black.copy(alpha = hold.alpha * 0.8f), 2.2.dp.toPx(), center)
            }
        }
        // Text side and the page below stay dark.
        drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.92f), 0.58f to Color.Transparent))
        drawRect(Brush.verticalGradient(0.72f to Color.Transparent, 1f to Color.Black))
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HeroText(item: HeroItem?, actions: @Composable () -> Unit) {
    Column(
        Modifier.padding(horizontal = Layout.Side).width(Layout.HeroTextWidth),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (item != null) {
        when (item) {
            is HeroItem.Of -> {
                val b = item.broadcast
                when (b.state()) {
                    BroadcastState.LIVE -> Kicker("Live now", LiveRed)
                    BroadcastState.UPCOMING -> Kicker("Up next · ${Format.countdown(b.startsAt)}")
                    BroadcastState.REPLAY -> Kicker("Replay")
                    BroadcastState.NO_STREAM -> Kicker("Not streamed", Muted)
                    BroadcastState.EXTERNAL -> Kicker("Streams elsewhere", Muted)
                }
            }
            is HeroItem.OfEvent -> Kicker(item.event.league)
        }
        Text(
            item.event.name,
            style = MaterialTheme.typography.displaySmall.copy(fontSize = 32.sp, lineHeight = 38.sp),
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = when (item) {
            is HeroItem.Of -> listOf(item.broadcast.title, Format.dayTime(item.broadcast.startsAt), item.event.place)
            is HeroItem.OfEvent -> listOf(Format.range(item.event.startsAt, item.event.endsAt), item.event.place)
        }
        Text(
            meta.joinToString("  •  "),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val disciplines = when (item) {
                is HeroItem.Of -> item.broadcast.disciplines.ifEmpty { item.event.disciplines }
                is HeroItem.OfEvent -> item.event.disciplines
            }
            disciplines.forEach { Badge(Format.discipline(it)) }
            if (item.event.isParaclimbing) Badge("Paraclimbing")
            if (item is HeroItem.Of && item.broadcast.isEstimated && item.broadcast.state() == BroadcastState.UPCOMING) {
                Badge("Time estimated", Muted)
            }
        }
        Box(Modifier.padding(top = 6.dp)) { actions() }
        } // item != null
    }
}
