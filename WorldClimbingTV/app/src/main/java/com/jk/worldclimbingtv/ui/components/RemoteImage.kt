package com.jk.worldclimbingtv.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal thumbnail loader (YouTube thumbnails only). The engine pins OkHttp 3.12, which rules out
 * Coil 2, so this uses HttpURLConnection (disk-cached by HttpResponseCache, installed in WctvApp)
 * plus an in-memory LRU. Each request is a list of URLs tried in order (maxres → hq fallback).
 */
object ImageLoader {
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val failed = HashSet<String>()
    private val gate = Semaphore(4)

    /** Full-colour decodes (backdrops) are cached apart from the lighter card decodes. */
    private fun key(url: String, hq: Boolean) = if (hq) "$url#hq" else url

    fun cached(urls: List<String>, hq: Boolean = false): Bitmap? = urls.firstNotNullOfOrNull { memory.get(key(it, hq)) }

    suspend fun load(urls: List<String>, hq: Boolean = false): Bitmap? {
        cached(urls, hq)?.let { return it }
        return gate.withPermit {
            withContext(Dispatchers.IO) {
                for (url in urls) {
                    memory.get(key(url, hq))?.let { return@withContext it }
                    if (synchronized(failed) { url in failed }) continue
                    val bmp = runCatching { fetch(url, hq) }.getOrNull()
                    if (bmp != null) {
                        memory.put(key(url, hq), bmp)
                        return@withContext bmp
                    }
                    synchronized(failed) { failed.add(url) }
                }
                null
            }
        }
    }

    private fun fetch(url: String, hq: Boolean): Bitmap? {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.useCaches = true
        try {
            // YouTube answers a missing maxresdefault with 404 + a grey placeholder: treat as a miss.
            if (conn.responseCode != 200) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            // Backdrops in full colour (16-bit colour bands across large dark gradients).
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = if (hq) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            val bmp = if (url.endsWith("/hqdefault.jpg") || url.endsWith("/sddefault.jpg")) cropLetterbox(decoded) else decoded
            // Upload to the GPU now, off the UI thread, instead of on the frame the image first shows.
            bmp.prepareToDraw()
            return bmp
        } finally {
            conn.disconnect()
        }
    }

    /**
     * hqdefault / sddefault are 4:3 with black bars above and below a 16:9 frame: keep only the
     * frame, so a backdrop never shows the bars (cards crop the same region anyway).
     */
    private fun cropLetterbox(bmp: Bitmap): Bitmap {
        val frameH = bmp.width * 9 / 16
        if (bmp.height <= frameH || bmp.height * 4 != bmp.width * 3) return bmp
        return runCatching {
            Bitmap.createBitmap(bmp, 0, (bmp.height - frameH) / 2, bmp.width, frameH)
        }.getOrDefault(bmp)
    }
}

@Composable
fun RemoteImage(
    urls: List<String>,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    /** Sheen while loading (thumbnails); off for backdrops. */
    shimmer: Boolean = true,
    /** Backdrops: full-colour decode and smoother scaling. */
    highQuality: Boolean = false,
) {
    var bitmap by remember(urls) { mutableStateOf(ImageLoader.cached(urls, highQuality)) }
    var loading by remember(urls) { mutableStateOf(bitmap == null && urls.isNotEmpty()) }
    val alpha by animateFloatAsState(if (bitmap != null) 1f else 0f, tween(250), label = "fade")
    LaunchedEffect(urls) {
        if (bitmap == null && urls.isNotEmpty()) bitmap = ImageLoader.load(urls, highQuality)
        loading = false
    }
    Box(modifier) {
        // A soft sheen sweeping across while the image loads (none once it is in, or if it failed).
        if (loading && shimmer) Shimmer(Modifier.fillMaxSize())
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = contentScale,
                filterQuality = if (highQuality) FilterQuality.High else FilterQuality.Low,
                modifier = Modifier.fillMaxSize().alpha(alpha),
            )
        }
    }
}

/** Loading placeholder: a faint diagonal sheen moving across a dark tile. */
@Composable
fun Shimmer(modifier: Modifier = Modifier) {
    val ticker = rememberTicker()
    Box(
        modifier.drawBehind {
            drawRect(Color.White.copy(alpha = 0.04f))
            val t = ticker.phase(1_400L) * 3f - 1f
            val w = size.width
            drawRect(
                Brush.linearGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.07f), Color.Transparent),
                    start = Offset(w * t - w * 0.5f, 0f),
                    end = Offset(w * t, size.height),
                )
            )
        }
    )
}
