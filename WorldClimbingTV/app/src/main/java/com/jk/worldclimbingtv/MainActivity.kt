package com.jk.worldclimbingtv

import android.graphics.Typeface
import android.os.Bundle
import android.view.KeyEvent
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.jk.worldclimbingtv.ui.screens.SplashScreen
import com.jk.worldclimbingtv.ui.theme.AppTheme

class MainActivity : ComponentActivity() {

    private var showingCrash = false
    /** While the launch splash shows, the remote does nothing but Back (home is behind it). */
    private var splashUp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val crash = CrashLog.file(this)
        if (crash.exists()) {
            showCrash(runCatching { crash.readText() }.getOrDefault("(unreadable)"))
            return
        }
        // Splash on a fresh start only; an activity restored by the system skips it.
        val freshStart = savedInstanceState == null
        if (!freshStart) Startup.warmUp()
        setContent {
            AppTheme {
                var splash by rememberSaveable { mutableStateOf(freshStart) }
                SideEffect { splashUp = splash }
                // No background here: the window is already black and every screen paints its own
                // (one full-screen layer less to draw each frame).
                Box(Modifier.fillMaxSize()) {
                    // Home composes behind the splash, so it is filled in when the splash fades.
                    AppNavigation()
                    AnimatedVisibility(
                        visible = splash,
                        enter = EnterTransition.None,
                        exit = fadeOut(tween(450)) + scaleOut(tween(450), targetScale = 1.04f),
                    ) {
                        SplashScreen(onDone = { splash = false })
                    }
                }
            }
        }
    }

    /** Plain Android views on purpose: this screen must work even when Compose is what broke. */
    private fun showCrash(report: String) {
        showingCrash = true
        val text = TextView(this).apply {
            text = "World Climbing TV stopped last time.\n" +
                "OK: clear this and start the app  ·  Back: close  ·  Up/Down: scroll\n\n$report"
            setTextColor(android.graphics.Color.WHITE)
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setPadding(64, 40, 64, 40)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            isFocusable = true
            addView(text)
        }
        setContentView(scroll)
        scroll.requestFocus()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (showingCrash && event.action == KeyEvent.ACTION_UP &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER)
        ) {
            CrashLog.file(this).delete()
            showingCrash = false
            recreate()
            return true
        }
        // Back goes straight to the screens' back handlers (BackHandler), on release. Compose would
        // first spend a Back press moving focus out of the focused element (FocusDirection.Exit):
        // in the player that moved focus to its root (the first press seemed to do nothing), and a
        // panel that keeps focus inside it made Compose swallow every press.
        if (splashUp && event.keyCode != KeyEvent.KEYCODE_BACK) return true
        if (!showingCrash && event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBackPressedDispatcher.onBackPressed()
            return true
        }
        return try {
            super.dispatchKeyEvent(event)
        } catch (e: IllegalStateException) {
            // Safety net: a Compose focus-search failure (a node detached mid-search) must cost one
            // key press, never the app. Anything else still crashes and gets reported.
            if (e.stackTrace.any { it.className.startsWith("androidx.compose.ui.focus") }) {
                android.util.Log.w("WorldClimbingTV", "Focus search failed; key ignored", e)
                true
            } else {
                throw e
            }
        }
    }
}
