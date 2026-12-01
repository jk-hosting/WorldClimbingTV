package com.jk.worldclimbingtv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.flow.collectLatest

/**
 * One frame clock for every looping decoration (loading shimmers, LIVE dots) instead of one
 * animation each: dozens of cards then cost a single frame callback. It only runs while
 * something on screen uses it. Read [timeMs] only inside draw / graphics-layer lambdas, so a
 * tick redraws those layers without recomposing anything.
 */
class SharedTicker {
    internal var users by mutableIntStateOf(0)
    val timeMs = mutableLongStateOf(0L)
}

val LocalTicker = staticCompositionLocalOf { SharedTicker() }

/** Provided once at the root (AppTheme). */
@Composable
fun ProvideSharedTicker(content: @Composable () -> Unit) {
    val ticker = remember { SharedTicker() }
    LaunchedEffect(ticker) {
        snapshotFlow { ticker.users > 0 }.collectLatest { active ->
            if (active) while (true) withFrameMillis { ticker.timeMs.longValue = it }
        }
    }
    CompositionLocalProvider(LocalTicker provides ticker, content = content)
}

/** The shared ticker, counted as in use while the caller is on screen. */
@Composable
fun rememberTicker(): SharedTicker {
    val ticker = LocalTicker.current
    DisposableEffect(ticker) {
        ticker.users++
        onDispose { ticker.users-- }
    }
    return ticker
}

/** 0..1 phase of a [periodMs] loop at the ticker's current time. */
fun SharedTicker.phase(periodMs: Long): Float = (timeMs.longValue % periodMs) / periodMs.toFloat()
