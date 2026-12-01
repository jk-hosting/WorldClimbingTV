package com.jk.worldclimbingtv.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class CalendarState(
    val seasons: List<Season> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
) {
    val currentSeason: Season? get() = seasons.firstOrNull()
    fun season(year: Int): Season? = seasons.firstOrNull { it.year == year }
    fun event(season: Int, id: Int): Event? = season(season)?.events?.firstOrNull { it.id == id }
}

/**
 * Calendar data, all published by sportclimbing (nothing to run or pay for):
 *  - current season: the latest ifsc-calendar release (rebuilt upstream once a day);
 *  - finished seasons: sportclimbing/web's events_YYYY.json files;
 *  - 2020–2025 ship inside the APK, so they load instantly and survive upstream going away.
 * Every download is cached on disk; a failed refresh keeps showing the last good copy.
 */
class CalendarRepository(private val context: Context) {

    private val _state = MutableStateFlow(CalendarState())
    val state: StateFlow<CalendarState> = _state.asStateFlow()

    private val cacheDir = File(context.filesDir, "calendar").apply { mkdirs() }
    private val mutex = Mutex()

    suspend fun load(refresh: Boolean) = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (_state.value.seasons.isEmpty()) publish(readLocal(), loading = true, error = null)
            if (!refresh && _state.value.seasons.isNotEmpty() && !_state.value.loading) return@withContext

            var error: String? = null
            runCatching { download(CURRENT_URL, CURRENT_FILE) }.onFailure {
                error = if (com.jk.worldclimbingtv.Net.isOnline(context)) "Couldn't refresh · showing the saved calendar"
                else "Offline · showing the saved calendar"
            }
            runCatching {
                val years = JSONObject(httpGet(WEB_BASE + "seasons.json")).getJSONArray("seasons")
                val currentYear = currentFeedYear()
                for (i in 0 until years.length()) {
                    val year = years.getInt(i)
                    if (year in BUNDLED || year == currentYear) continue
                    val name = "events_$year.json"
                    val cached = File(cacheDir, name)
                    // Finished seasons barely change; recheck once a day at most.
                    if (!cached.exists() || System.currentTimeMillis() - cached.lastModified() > DAY_MS) {
                        runCatching { download(WEB_BASE + name, name) }
                    }
                }
            }
            publish(readLocal(), loading = false, error = error)
        }
    }

    private fun publish(seasons: List<Season>, loading: Boolean, error: String?) {
        _state.update { CalendarState(seasons = seasons, loading = loading, error = error) }
    }

    private fun currentFeedYear(): Int? = runCatching {
        CalendarParser.parse(File(cacheDir, CURRENT_FILE).readText()).maxOfOrNull { it.season }
    }.getOrNull()

    /** Bundled seasons, then cached web seasons, then the current feed (newest source wins). */
    private fun readLocal(): List<Season> {
        val byYear = sortedMapOf<Int, List<Event>>(compareByDescending { it })
        for (year in BUNDLED) {
            runCatching {
                val json = context.assets.open("seasons/events_$year.json").bufferedReader().use { it.readText() }
                byYear[year] = CalendarParser.parse(json)
            }
        }
        cacheDir.listFiles { f -> f.name.matches(Regex("events_\\d{4}\\.json")) }?.forEach { f ->
            val year = f.name.substring(7, 11).toInt()
            runCatching { CalendarParser.parse(f.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { byYear[year] = it }
        }
        File(cacheDir, CURRENT_FILE).takeIf { it.exists() }?.let { f ->
            runCatching { CalendarParser.parse(f.readText()) }.getOrNull()
                ?.filter { it.season > 0 }
                ?.groupBy { it.season }
                ?.forEach { (year, events) -> byYear[year] = events }
        }
        return byYear.map { (year, events) -> Season(year, events.sortedBy { it.startsAt }) }
            .filter { it.events.isNotEmpty() }
    }

    private fun download(url: String, fileName: String) {
        val body = httpGet(url)
        // Only replace the cache with something that parses.
        if (CalendarParser.parse(body).isEmpty()) error("Empty calendar")
        val tmp = File(cacheDir, "$fileName.tmp")
        tmp.writeText(body)
        tmp.renameTo(File(cacheDir, fileName))
    }

    companion object {
        const val CURRENT_URL =
            "https://github.com/sportclimbing/ifsc-calendar/releases/latest/download/IFSC-World-Cups-and-World-Championships.json"
        const val WEB_BASE = "https://raw.githubusercontent.com/sportclimbing/web/main/events/"
        private const val CURRENT_FILE = "current.json"
        private const val DAY_MS = 24L * 60 * 60 * 1000
        val BUNDLED = 2020..2025

        fun httpGet(url: String): String {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "WorldClimbingTV")
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("HTTP $code")
                return conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }
}
