package com.jk.worldclimbingtv.ui.screens

import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.jk.worldclimbingtv.BuildConfig
import com.jk.worldclimbingtv.ui.components.Wordmark
import com.jk.worldclimbingtv.ui.theme.Accent
import com.jk.worldclimbingtv.ui.theme.Layout
import com.jk.worldclimbingtv.ui.theme.Muted
import com.jk.worldclimbingtv.ui.theme.Silver
import io.nayuki.qrcodegen.QrCode
import kotlinx.coroutines.launch

private const val SUPPORT_URL = "https://buymeacoffee.com/JKHosting"
private const val CALENDAR_SUPPORT_URL = "https://buymeacoffee.com/nicoswd"
private const val SOURCE_URL = "https://github.com/jk-hosting/WorldClimbingTV"

private data class Credit(val name: String, val detail: String, val license: String)

/** Everything the app is built on, with its licence (the full texts ship in the source repo). */
private val Credits = listOf(
    Credit("Competition calendar", "sportclimbing/ifsc-calendar and sportclimbing/web, by Nico (nicoswd)", "MIT License"),
    Credit("SmartTube engine", "SmartTube, MediaServiceCore and SharedModules, by Yuriy Liskov (yuliskov)", "MIT License"),
    Credit("ExoPlayer", "Google, in SmartTube's fork of the Amazon port", "Apache License 2.0"),
    Credit("Android Jetpack", "AndroidX, Jetpack Compose and Compose for TV, by Google", "Apache License 2.0"),
    Credit("Kotlin", "Kotlin standard library and kotlinx.coroutines, by JetBrains", "Apache License 2.0"),
    Credit("OkHttp, Okio, Retrofit", "Square", "Apache License 2.0"),
    Credit("Gson", "Google", "Apache License 2.0"),
    Credit("RxJava", "ReactiveX", "Apache License 2.0"),
    Credit("JsonPath, json-smart", "Jayway, netplex", "Apache License 2.0"),
    Credit("Apache Commons IO", "The Apache Software Foundation", "Apache License 2.0"),
    Credit("J2V8", "EclipseSource (source: github.com/eclipsesource/J2V8)", "Eclipse Public License 1.0"),
    Credit("Cronet", "The Chromium Authors", "BSD 3-Clause License"),
    Credit("Protocol Buffers", "Google", "BSD 3-Clause License"),
    Credit("dnsjava", "Brian Wellington and contributors", "BSD 3-Clause License"),
    Credit("Inter typeface", "Rasmus Andersson and the Inter project authors", "SIL Open Font License 1.1"),
    Credit("QR Code generator", "Project Nayuki", "MIT License"),
)

/**
 * Info: what the app is, that it is unofficial, where everything comes from (with licences) and
 * how to support it. Links are QR codes (TVs rarely have a browser). Up / Down scroll the text;
 * Back returns home.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun InfoScreen() {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val textFocus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { textFocus.requestFocus() } }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Layout.Side, vertical = Layout.BarInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Wordmark()
            Spacer(Modifier.width(24.dp))
            Text(
                "Info",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            Modifier.fillMaxSize().padding(start = Layout.Side, end = Layout.Side, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            // About, disclaimer and credits: one focusable column that Up / Down scroll.
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .border(
                        BorderStroke(2.dp, if (focused) Accent.copy(alpha = 0.5f) else Color.Transparent),
                        RoundedCornerShape(14.dp),
                    )
                    .focusRequester(textFocus)
                    .onFocusChanged { focused = it.isFocused }
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val step = when (e.key) {
                            Key.DirectionDown -> 220f
                            Key.DirectionUp -> -220f
                            else -> return@onPreviewKeyEvent false
                        }
                        scope.launch { scroll.animateScrollBy(step, tween(180)) }
                        true
                    }
                    .focusable()
                    .verticalScroll(scroll)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Section("World Climbing TV")
                Body("Version ${BuildConfig.VERSION_NAME}")
                Body(
                    "A free, open-source Android TV app for watching climbing competitions: live rounds " +
                        "and every replay, by season and discipline. No ads, no tracking, no accounts."
                )

                Section("Unofficial")
                Body(
                    "This app is not affiliated with, endorsed or sponsored by World Climbing (IFSC), " +
                        "YouTube or Google. Competition names, broadcasts and footage belong to their owners. " +
                        "Streams play from World Climbing's own YouTube channel."
                )

                Section("Built with")
                Credits.forEach { c ->
                    Column(Modifier.padding(top = 4.dp)) {
                        Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text(c.detail, style = MaterialTheme.typography.bodySmall, color = Silver)
                        Text(c.license, style = MaterialTheme.typography.labelSmall, color = Muted)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Body("Full licence texts are included with the source code.")
            }

            // Support and source: QR codes for the phone camera.
            Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SupportCard(
                    title = "Support this app",
                    caption = "buymeacoffee.com/JKHosting",
                    url = SUPPORT_URL,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SupportCard(
                        title = "The calendar",
                        caption = "buymeacoffee.com/nicoswd",
                        url = CALENDAR_SUPPORT_URL,
                        small = true,
                        modifier = Modifier.weight(1f),
                    )
                    SupportCard(
                        title = "Source code",
                        caption = "github.com/jk-hosting/WorldClimbingTV",
                        url = SOURCE_URL,
                        small = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Section(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 10.dp),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = Color.White,
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Silver)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SupportCard(title: String, caption: String, url: String, small: Boolean = false, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF121419))
            .padding(if (small) 12.dp else 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            title,
            style = if (small) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        Spacer(Modifier.height(if (small) 8.dp else 10.dp))
        QrImage(url, Modifier.size(if (small) 96.dp else 140.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            caption,
            style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            color = Accent,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (!small) {
            Text(
                "Scan with your phone camera",
                modifier = Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
            )
        }
    }
}

/** A QR code for [text]: black modules on white with the standard quiet zone. */
@Composable
private fun QrImage(text: String, modifier: Modifier = Modifier) {
    val qr = remember(text) { runCatching { QrCode.encodeText(text, QrCode.Ecc.MEDIUM) }.getOrNull() }
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(Color.White)) {
        if (qr != null) {
            Canvas(Modifier.fillMaxSize()) {
                val quiet = 2
                val cells = qr.size + quiet * 2
                val cell = size.minDimension / cells
                for (y in 0 until qr.size) {
                    for (x in 0 until qr.size) {
                        if (qr.getModule(x, y)) {
                            drawRect(
                                Color.Black,
                                topLeft = Offset((x + quiet) * cell, (y + quiet) * cell),
                                size = Size(cell + 0.5f, cell + 0.5f),
                            )
                        }
                    }
                }
            }
        }
    }
}
