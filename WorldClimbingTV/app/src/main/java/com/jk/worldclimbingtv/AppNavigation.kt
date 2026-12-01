package com.jk.worldclimbingtv

import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.jk.worldclimbingtv.data.Broadcast
import com.jk.worldclimbingtv.data.BroadcastState
import com.jk.worldclimbingtv.data.Event
import com.jk.worldclimbingtv.ui.player.PlayerScreen
import com.jk.worldclimbingtv.ui.screens.EventScreen
import com.jk.worldclimbingtv.ui.screens.HubScreen
import com.jk.worldclimbingtv.ui.screens.SeasonsScreen
import kotlinx.coroutines.launch
import java.net.URI

@Composable
fun AppNavigation() {
    val nav = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = WctvApp.instance.calendar
    val state by repo.state.collectAsState()

    LaunchedEffect(Unit) { repo.load(refresh = false) }

    fun openEvent(e: Event) = nav.navigate("event/${e.season}/${e.id}")

    fun openBroadcast(b: Broadcast) {
        val id = b.videoId
        if (id != null) {
            nav.navigate("player/${b.event.season}/${b.event.id}/$id?title=${Uri.encode(b.title)}")
            return
        }
        val message = when (b.state()) {
            BroadcastState.EXTERNAL -> {
                val host = runCatching { URI(b.externalUrl).host }.getOrNull()?.removePrefix("www.")
                "This round streamed on ${host ?: "another site"}, which can't play here."
            }
            BroadcastState.UPCOMING -> "The stream link isn't posted yet. It usually appears a few days before."
            else -> "This round wasn't streamed."
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    // Screens fade in rising slightly; going back reverses it.
    NavHost(
        navController = nav,
        startDestination = "hub",
        enterTransition = { fadeIn(tween(280)) + slideInVertically(tween(280)) { it / 28 } },
        exitTransition = { fadeOut(tween(200)) },
        popEnterTransition = { fadeIn(tween(280)) },
        popExitTransition = { fadeOut(tween(220)) + slideOutVertically(tween(220)) { it / 28 } },
    ) {
        composable("hub") {
            HubScreen(
                state = state,
                onRefresh = { scope.launch { repo.load(refresh = true) } },
                onSeasons = { nav.navigate("seasons") },
                onInfo = { nav.navigate("info") },
                onOpenEvent = ::openEvent,
                onOpenBroadcast = ::openBroadcast,
            )
        }
        composable("seasons") {
            SeasonsScreen(state = state, initialYear = null, onOpenEvent = ::openEvent)
        }
        composable("info") { com.jk.worldclimbingtv.ui.screens.InfoScreen() }
        composable(
            "event/{season}/{id}",
            arguments = listOf(
                navArgument("season") { type = NavType.IntType },
                navArgument("id") { type = NavType.IntType },
            ),
        ) { entry ->
            val season = entry.arguments?.getInt("season") ?: 0
            val id = entry.arguments?.getInt("id") ?: 0
            EventScreen(event = state.event(season, id), onOpenBroadcast = ::openBroadcast)
        }
        composable(
            "player/{season}/{eventId}/{videoId}?title={title}",
            arguments = listOf(
                navArgument("season") { type = NavType.IntType },
                navArgument("eventId") { type = NavType.IntType },
                navArgument("videoId") { type = NavType.StringType },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            val args = entry.arguments
            PlayerScreen(
                event = state.event(args?.getInt("season") ?: 0, args?.getInt("eventId") ?: 0),
                startVideoId = args?.getString("videoId").orEmpty(),
                fallbackTitle = args?.getString("title").orEmpty(),
                onExit = { nav.popBackStack() },
            )
        }
    }
}
