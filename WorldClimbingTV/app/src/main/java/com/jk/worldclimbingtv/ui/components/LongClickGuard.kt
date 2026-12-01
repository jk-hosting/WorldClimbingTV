package com.jk.worldclimbingtv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/**
 * Same guard as Beam's cards. TV Surfaces click on key-up, so without it a long press would also
 * click on release, and a press that started on another element (or opened a dialog) could click
 * here. A click only counts after this element saw the matching key-down; a long press disarms it.
 */
class LongClickGuard internal constructor() {
    // Read only at event time, never in composition: a plain var, not state.
    private var armed = false

    /** Chain anywhere on the element's modifier: the preview phase runs before Surface's handler. */
    fun keyModifier(): Modifier = Modifier.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 &&
            (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
        ) armed = true
        false
    }

    fun click(action: () -> Unit): () -> Unit = {
        if (armed) action()
        armed = false
    }

    fun longClick(action: () -> Unit): () -> Unit = {
        armed = false
        action()
    }
}

@Composable
fun rememberLongClickGuard(): LongClickGuard = remember { LongClickGuard() }
