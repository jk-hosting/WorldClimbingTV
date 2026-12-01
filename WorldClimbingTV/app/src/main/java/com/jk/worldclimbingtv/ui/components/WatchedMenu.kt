package com.jk.worldclimbingtv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jk.worldclimbingtv.WctvApp
import com.jk.worldclimbingtv.data.Broadcast
import com.jk.worldclimbingtv.ui.theme.Accent
import com.jk.worldclimbingtv.ui.theme.Muted
import kotlinx.coroutines.delay

/** Long-press menu on a round card: mark as watched / unwatched. Dark sheet in the app's style. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun WatchedMenu(b: Broadcast, onDismiss: () -> Unit) {
    val id = b.videoId ?: return
    val resume = WctvApp.instance.resume
    val watched = resume.isWatched(id)
    val inProgress = resume.fraction(id) != null && !watched
    val first = remember { FocusRequester() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(Unit) {
            delay(50)
            runCatching { first.requestFocus() }
        }
        Column(
            Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xF2121418))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                b.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                b.event.name,
                modifier = Modifier.padding(bottom = 10.dp),
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (watched || inProgress) {
                MenuRow("Mark as unwatched", Modifier.focusRequester(first)) {
                    resume.markUnwatched(id)
                    onDismiss()
                }
            }
            if (!watched) {
                MenuRow("Mark as watched", if (watched || inProgress) Modifier else Modifier.focusRequester(first)) {
                    resume.markWatched(id)
                    onDismiss()
                }
            }
            MenuRow("Cancel", Modifier) { onDismiss() }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MenuRow(label: String, modifier: Modifier, onClick: () -> Unit) {
    // Guarded: the release of the long press that opened this menu must not pick the first row.
    val guard = rememberLongClickGuard()
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = guard.click(onClick),
        modifier = modifier.fillMaxWidth().then(guard.keyModifier()),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.05f),
            focusedContainerColor = Color.White.copy(alpha = 0.14f),
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Accent), shape = shape)),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
        )
    }
}

/** Long-press menu on an event card: mark every stream of the event as watched / unwatched. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EventWatchedMenu(e: com.jk.worldclimbingtv.data.Event, onDismiss: () -> Unit) {
    val ids = remember(e) { e.broadcasts.mapNotNull { it.videoId }.distinct() }
    if (ids.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val resume = WctvApp.instance.resume
    val allWatched = ids.all { resume.isWatched(it) }
    val anyProgress = ids.any { resume.isWatched(it) || resume.fraction(it) != null }
    val first = remember { FocusRequester() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(Unit) {
            delay(50)
            runCatching { first.requestFocus() }
        }
        Column(
            Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xF2121418))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                e.location.substringBefore(',').trim(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${ids.size} ${if (ids.size == 1) "stream" else "streams"} · ${com.jk.worldclimbingtv.data.Format.range(e.startsAt, e.endsAt)}",
                modifier = Modifier.padding(bottom = 10.dp),
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
                maxLines = 1,
            )
            if (!allWatched) {
                MenuRow("Mark all as watched", Modifier.focusRequester(first)) {
                    ids.forEach { resume.markWatched(it) }
                    onDismiss()
                }
            }
            if (anyProgress) {
                MenuRow("Mark all as unwatched", if (allWatched) Modifier.focusRequester(first) else Modifier) {
                    ids.forEach { resume.markUnwatched(it) }
                    onDismiss()
                }
            }
            MenuRow("Cancel", Modifier) { onDismiss() }
        }
    }
}
