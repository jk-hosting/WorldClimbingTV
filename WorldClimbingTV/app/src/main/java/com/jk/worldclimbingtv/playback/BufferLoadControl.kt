package com.jk.worldclimbingtv.playback

import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.DefaultLoadControl
import com.google.android.exoplayer2.LoadControl
import com.google.android.exoplayer2.Renderer
import com.google.android.exoplayer2.source.TrackGroupArray
import com.google.android.exoplayer2.trackselection.TrackSelectionArray
import com.google.android.exoplayer2.upstream.Allocator
import com.google.android.exoplayer2.upstream.DefaultAllocator

/** How far ahead the player loads. The byte budget bounds memory on high-bitrate streams. */
enum class BufferSize(val label: String, val detail: String, val minMs: Int, val maxMs: Int, val budgetMb: Int) {
    Standard("Standard", "About 1 min ahead", 30_000, 60_000, 48),
    Large("Large", "About 2 min ahead", 60_000, 150_000, 96),
    Maximum("Maximum", "Up to 5 min ahead", 120_000, 300_000, 160);

    companion object {
        val Default = Large
        fun from(name: String?): BufferSize = values().firstOrNull { it.name == name } ?: Default
    }
}

/**
 * ExoPlayer's DefaultLoadControl with a buffer size that can change while a video plays (the
 * settings panel applies it at once). Every delegate shares one allocator, so media already
 * buffered stays when the size changes; a smaller size trims what is over the new budget.
 * The byte budget always wins over the durations and is capped at 40% of the app's heap, so a
 * big buffer can't run the app out of memory. 20 s already played are kept, so short seeks back
 * play straight from memory.
 */
class BufferLoadControl(initial: BufferSize) : LoadControl {

    private val allocator = DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE)
    private val heapCap = (Runtime.getRuntime().maxMemory() * 0.4).toLong()

    @Volatile
    var size: BufferSize = initial
        private set

    @Volatile
    private var delegate: DefaultLoadControl = create(initial)

    @Volatile
    private var lastSelection: Triple<Array<Renderer>, TrackGroupArray, TrackSelectionArray>? = null

    private fun create(s: BufferSize): DefaultLoadControl =
        DefaultLoadControl.Builder()
            .setAllocator(allocator)
            .setBufferDurationsMs(s.minMs, s.maxMs, START_MS, RESTART_MS)
            .setTargetBufferBytes(minOf(s.budgetMb * 1024L * 1024L, heapCap).toInt())
            .setPrioritizeTimeOverSizeThresholds(false)
            .setBackBuffer(BACK_BUFFER_MS, true)
            .createDefaultLoadControl()

    /** Main thread. The playback thread picks the new delegate up on its next loading decision. */
    fun setSize(s: BufferSize) {
        if (s == size) return
        val next = create(s)
        // The new delegate learns the current tracks (it sets the allocator's budget from them).
        lastSelection?.let { (renderers, groups, selections) -> next.onTracksSelected(renderers, groups, selections) }
        delegate = next
        size = s
    }

    override fun onPrepared() = delegate.onPrepared()

    override fun onTracksSelected(renderers: Array<Renderer>, trackGroups: TrackGroupArray, trackSelections: TrackSelectionArray) {
        lastSelection = Triple(renderers, trackGroups, trackSelections)
        delegate.onTracksSelected(renderers, trackGroups, trackSelections)
    }

    override fun onStopped() = delegate.onStopped()

    override fun onReleased() = delegate.onReleased()

    override fun getAllocator(): Allocator = allocator

    // Read once by the player when it is created: the same for every size.
    override fun getBackBufferDurationUs(): Long = BACK_BUFFER_MS * 1000L

    override fun retainBackBufferFromKeyframe(): Boolean = true

    override fun shouldContinueLoading(bufferedDurationUs: Long, playbackSpeed: Float): Boolean =
        delegate.shouldContinueLoading(bufferedDurationUs, playbackSpeed)

    override fun shouldStartPlayback(bufferedDurationUs: Long, playbackSpeed: Float, rebuffering: Boolean): Boolean =
        delegate.shouldStartPlayback(bufferedDurationUs, playbackSpeed, rebuffering)

    private companion object {
        // Start once 1.5 s is buffered (quicker start); after a stall, wait for 3 s.
        const val START_MS = 1_500
        const val RESTART_MS = 3_000
        const val BACK_BUFFER_MS = 20_000
    }
}
