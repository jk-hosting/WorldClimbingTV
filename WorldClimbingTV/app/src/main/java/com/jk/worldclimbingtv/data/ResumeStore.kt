package com.jk.worldclimbingtv.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf

/**
 * Watch progress per YouTube video id, kept in SharedPreferences and mirrored in Compose state, so
 * cards, the Continue watching rail and the player all see updates immediately.
 */
class ResumeStore(context: Context) {

    data class Entry(val positionMs: Long, val durationMs: Long, val updatedAt: Long) {
        val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        val finished: Boolean get() = durationMs > 0 && positionMs >= durationMs - FINISHED_TAIL_MS
    }

    private val prefs = context.getSharedPreferences("resume", Context.MODE_PRIVATE)
    private val entries = mutableStateMapOf<String, Entry>()

    init {
        prefs.all.forEach { (id, value) ->
            val parts = (value as? String)?.split('|') ?: return@forEach
            if (parts.size == 3) {
                val e = runCatching { Entry(parts[0].toLong(), parts[1].toLong(), parts[2].toLong()) }.getOrNull()
                if (e != null) entries[id] = e
            }
        }
    }

    fun get(videoId: String): Entry? = entries[videoId]

    /** Where to start a replay: the saved position unless it is near the start or the end. */
    fun resumePosition(videoId: String): Long? {
        val e = entries[videoId] ?: return null
        return if (e.positionMs > MIN_RESUME_MS && !e.finished) e.positionMs else null
    }

    /** Progress for card bars: null when nothing worth showing. */
    fun fraction(videoId: String?): Float? {
        val e = videoId?.let { entries[it] } ?: return null
        return if (e.positionMs > MIN_RESUME_MS) e.fraction else null
    }

    fun save(videoId: String, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0 || positionMs < 0) return
        if (positionMs < MIN_RESUME_MS && entries[videoId] == null) return
        val e = Entry(positionMs.coerceAtMost(durationMs), durationMs, System.currentTimeMillis())
        entries[videoId] = e
        prefs.edit().putString(videoId, "${e.positionMs}|${e.durationMs}|${e.updatedAt}").apply()
    }

    fun isWatched(videoId: String?): Boolean = videoId?.let { entries[it]?.finished } == true

    /** Long-press "Mark as watched": keeps a known duration, else stores a minimal finished entry. */
    fun markWatched(videoId: String) {
        val duration = entries[videoId]?.durationMs?.takeIf { it > 0 } ?: 1L
        val e = Entry(duration, duration, System.currentTimeMillis())
        entries[videoId] = e
        prefs.edit().putString(videoId, "${e.positionMs}|${e.durationMs}|${e.updatedAt}").apply()
    }

    /** Long-press "Mark as unwatched": forgets progress entirely (also leaves Continue watching). */
    fun markUnwatched(videoId: String) {
        entries.remove(videoId)
        prefs.edit().remove(videoId).apply()
    }

    /** Partly watched videos, most recent first. */
    fun inProgress(limit: Int = 20): List<String> =
        entries.entries
            .filter { it.value.positionMs > MIN_RESUME_MS && !it.value.finished }
            .sortedByDescending { it.value.updatedAt }
            .take(limit)
            .map { it.key }

    companion object {
        private const val MIN_RESUME_MS = 30_000L
        private const val FINISHED_TAIL_MS = 90_000L
    }
}
