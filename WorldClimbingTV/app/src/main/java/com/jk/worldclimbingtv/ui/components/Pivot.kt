package com.jk.worldclimbingtv.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * TV pivot scrolling for the standard Compose lazy lists (replaces tv-foundation's PivotOffsets,
 * whose alpha lazy lists crash in D-pad focus search on Compose 1.6). A focused item is scrolled so
 * its leading edge sits at [parentFraction] of the viewport, clamped at both list ends.
 */
@OptIn(ExperimentalFoundationApi::class)
class PivotSpec(private val parentFraction: Float, private val childFraction: Float = 0f) : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float> =
        tween(durationMillis = 220, easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f))

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val initialTarget = parentFraction * containerSize - childFraction * size
        val target = if (size <= containerSize && containerSize - initialTarget < size) containerSize - size else initialTarget
        return offset - target
    }
}

// Rails: the focused card holds ~48dp from the left edge (Beam). Pages: the focused rail snaps to
// the top of the rails area, so exactly one whole rail shows under the hero (no clipped neighbours).
val RailPivot = PivotSpec(parentFraction = 0.05f)
val PagePivot = PivotSpec(parentFraction = 0f)
val GridPivot = PivotSpec(parentFraction = 0.03f)

/** For pages that scroll themselves (rail focus -> animateScrollToItem): no automatic vertical
 *  bring-into-view, so a focused card can never drag the page to an in-between position. */
@OptIn(ExperimentalFoundationApi::class)
object NoAutoScroll : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Pivot(spec: BringIntoViewSpec, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}
