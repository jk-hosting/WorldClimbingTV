package com.jk.worldclimbingtv.ui.screens

import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.jk.worldclimbingtv.R
import com.jk.worldclimbingtv.Startup
import com.jk.worldclimbingtv.WctvApp
import com.jk.worldclimbingtv.ui.components.Wordmark
import com.jk.worldclimbingtv.ui.theme.Accent
import com.jk.worldclimbingtv.ui.theme.Indigo
import com.jk.worldclimbingtv.ui.theme.Muted
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val MIN_SHOW_MS = 1_800L
private const val MAX_SHOW_MS = 6_000L
private const val ENGINE_DELAY_MS = 450L

/**
 * Launch screen, shown on every fresh start of the app (not when it comes back from the
 * background). While it shows, the calendar loads and the YouTube engine resolves the video home
 * features first, so home opens filled in and the first video starts quickly. At least
 * [MIN_SHOW_MS], at most [MAX_SHOW_MS]; the work carries on in the background after that.
 *
 * The system's launch window is plain black, so the hand-over is seamless: the wordmark, the
 * progress line and the status fade in on black.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SplashScreen(onDone: () -> Unit) {
    var status by remember { mutableStateOf("Loading events") }

    LaunchedEffect(Unit) {
        val start = SystemClock.elapsedRealtime()
        fun left() = MAX_SHOW_MS - (SystemClock.elapsedRealtime() - start)
        val repo = WctvApp.instance.calendar
        // The local copy (bundled seasons + last download) comes first and is quick.
        withTimeoutOrNull(left()) { repo.state.first { it.seasons.isNotEmpty() || !it.loading } }
        status = "Preparing streams"
        // Let the intro animation get going before the engine's heavy start-up work competes for
        // the CPU (player script download, JavaScript n-signature solver).
        val elapsed = SystemClock.elapsedRealtime() - start
        if (elapsed < ENGINE_DELAY_MS) delay(ENGINE_DELAY_MS - elapsed)
        val id = Startup.firstVideoId(repo.state.value)
        if (id != null) withTimeoutOrNull(left()) { Startup.prime(id).await() } else Startup.warmUp()
        status = "Ready"
        val shown = SystemClock.elapsedRealtime() - start
        if (shown < MIN_SHOW_MS) delay(MIN_SHOW_MS - shown)
        onDone()
    }

    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val loop = rememberInfiniteTransition(label = "splash")
    val sweep by loop.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1_300, easing = LinearEasing)), label = "sweep",
    )
    val glow by loop.animateFloat(
        0.75f, 1f, infiniteRepeatable(tween(1_800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow",
    )

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        // Soft glows over a climbing-wall bolt grid fading out from the centre. The grid is static:
        // drawn once into a bitmap, so each frame only redraws the pulsing glow.
        Spacer(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = appear.value }
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val c = Offset(w / 2f, h / 2f)
                    val grid = ImageBitmap(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
                    val gridCanvas = androidx.compose.ui.graphics.Canvas(grid)
                    val paint = Paint().apply { isAntiAlias = true }
                    val step = 28.dp.toPx()
                    val dot = 1.6.dp.toPx()
                    var x = c.x % step
                    while (x < w) {
                        var y = c.y % step
                        while (y < h) {
                            val d = kotlin.math.hypot(x - c.x, y - c.y) / (w * 0.38f)
                            val a = (1f - d).coerceAtLeast(0f) * 0.13f
                            if (a > 0.004f) {
                                paint.color = Color.White.copy(alpha = a)
                                gridCanvas.drawCircle(Offset(x, y), dot, paint)
                            }
                            y += step
                        }
                        x += step
                    }
                    val corner = Offset(w * 0.92f, h * 1.05f)
                    val indigo = Brush.radialGradient(
                        listOf(Indigo.copy(alpha = 0.14f), Color.Transparent), center = corner, radius = w * 0.4f,
                    )
                    onDrawBehind {
                        drawCircle(
                            Brush.radialGradient(listOf(Accent.copy(alpha = 0.16f * glow), Color.Transparent), center = c, radius = w * 0.42f),
                            radius = w * 0.42f, center = c,
                        )
                        drawCircle(indigo, radius = w * 0.4f, center = corner)
                        drawImage(grid)
                    }
                }
        )

        // The wordmark, large and exactly centred.
        Wordmark(
            Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    alpha = appear.value
                    translationY = (1f - appear.value) * 12.dp.toPx()
                },
            scale = 2.1f,
        )

        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = maxHeight / 2 + 48.dp)
                .graphicsLayer {
                    alpha = appear.value
                    translationY = (1f - appear.value) * 18.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Indeterminate progress: an accent segment sweeping along a faint track.
            Canvas(Modifier.width(200.dp).height(3.dp)) {
                val w = size.width
                val h = size.height
                val r = CornerRadius(h / 2f)
                drawRoundRect(Color.White.copy(alpha = 0.10f), cornerRadius = r)
                val seg = w * 0.36f
                val start = (sweep * (w + seg) - seg).coerceAtLeast(0f)
                val end = (sweep * (w + seg)).coerceAtMost(w)
                if (end > start) {
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Accent, Indigo), startX = start, endX = end),
                        topLeft = Offset(start, 0f),
                        size = Size(end - start, h),
                        cornerRadius = r,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Crossfade(targetState = status, label = "status") { s ->
                Text(s, style = MaterialTheme.typography.labelMedium, color = Muted)
            }
        }
    }
}
