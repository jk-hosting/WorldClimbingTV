// Ported from Beam's dav1d decoder (Media3) to the engine's ExoPlayer 2.10.6. libdav1dJNI.so is
// Beam's own build and binds to these class and method names, so package and natives stay as they are.
package com.example.beam.dav1d;

import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.view.Surface;
import androidx.annotation.Nullable;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.decoder.Decoder;
import com.google.android.exoplayer2.decoder.DecoderInputBuffer;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;

/**
 * Asynchronous dav1d decoder implementing ExoPlayer's [Decoder] contract directly (rather than
 * SimpleDecoder) so multi-frame lookahead (max_frame_delay > 1), AV1 superframes, EAGAIN drain
 * cycles, full EOS draining, and seamless non-reference frame skipping work cleanly.
 */
public final class Dav1dDecoder
        implements Decoder<DecoderInputBuffer, Dav1dOutputBuffer, Dav1dDecoderException> {

    private static final int NUM_INPUT_BUFFERS = 8;
    private static final int NUM_OUTPUT_BUFFERS_64 = 16;
    private static final int NUM_OUTPUT_BUFFERS_32 = 8;
    private static final int INITIAL_INPUT_BUFFER_SIZE = 256 * 1024;

    // Matches enum Dav1dDecodeFrameType in include/dav1d/dav1d.h.
    private static final int FRAME_TYPE_ALL = 0;
    private static final int FRAME_TYPE_REFERENCE = 1;

    // Leave 200 ms before seek target in full-decode mode so the landing frame is never skipped.
    private static final long PREROLL_MARGIN_US = 200_000L;

    // Overload fallback tuning: ignore startup/seek settle period, rescue heavy >45 fps streams
    // quickly, and only engage on 24/30 fps streams during sustained severe dropping (>=33%).
    private static final long SETTLE_MS = 1_500L;
    private static final long DROP_WINDOW_MS = 1_000L;
    private static final long NORMAL_RECOVERY_HOLD_MS = 10_000L;
    private static final long BACKOFF_RECOVERY_HOLD_MS = 30_000L;

    private final Object lock = new Object();
    private final ArrayDeque<DecoderInputBuffer> queuedInputBuffers = new ArrayDeque<>();
    private final ArrayDeque<Dav1dOutputBuffer> queuedOutputBuffers = new ArrayDeque<>();
    private final DecoderInputBuffer[] availableInputBuffers = new DecoderInputBuffer[NUM_INPUT_BUFFERS];
    private final Dav1dOutputBuffer[] availableOutputBuffers;

    private int availableInputBufferCount;
    private int availableOutputBufferCount;
    @Nullable private DecoderInputBuffer dequeuedInputBuffer;
    @Nullable private Dav1dDecoderException exception;

    private int flushGen;
    private boolean needsNativeFlush;
    private boolean released;
    private long outputStartTimeUs = C.TIME_UNSET;
    private int skippedOutputBufferCount;

    // Live decode_frame_type triggers (read on decodeThread before nativeSendData).
    private volatile boolean fastForwardActive;
    private volatile boolean overloadFallbackActive;
    private int currentNativeFrameType = FRAME_TYPE_ALL;

    // Playback-thread-only drop monitor state (no extra locking on hot render path).
    private final float streamFrameRate;
    private boolean highFpsDetected;
    private long settleUntilMs;
    private long windowStartMs;
    private int windowRendered;
    private int windowDropped;
    private int consecutiveHeavyWindows;
    private int consecutiveCleanWindows;
    private long fallbackEnteredMs;
    private int fallbackTriggerCount;

    private final long nativeHandle;
    private final Thread decodeThread;

    public Dav1dDecoder() throws Dav1dDecoderException {
        this(Format.NO_VALUE, false);
    }

    public Dav1dDecoder(float streamFrameRate, boolean fastForward) throws Dav1dDecoderException {
        if (!Dav1dLibrary.isAvailable()) {
            throw new Dav1dDecoderException("dav1d native library is not available");
        }
        this.streamFrameRate = streamFrameRate;
        this.highFpsDetected = streamFrameRate > 45f;
        this.fastForwardActive = fastForward;
        long nowMs = SystemClock.elapsedRealtime();
        this.settleUntilMs = nowMs + SETTLE_MS;
        this.windowStartMs = nowMs;

        int cores = Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors()));
        boolean is64Bit = Build.SUPPORTED_64_BIT_ABIS != null && Build.SUPPORTED_64_BIT_ABIS.length > 0;
        int maxFrameDelay = Math.min(cores, is64Bit ? 4 : 2);
        // On <=4-core devices (e.g. Shield 2015), skip Loop Restoration (keep Deblock + CDEF)
        // for ~5-12% faster decode with negligible visual impact at TV viewing distance.
        // Faster 6-8+ core devices retain all in-loop filters for full quality.
        boolean skipRestoration = cores <= 4;
        // Synthetic film grain synthesis stays off for 10-25% CPU savings on software decode.
        long handle = nativeOpen(cores, maxFrameDelay, /* applyGrain= */ false, skipRestoration);
        if (handle == 0L) {
            throw new Dav1dDecoderException("Failed to initialize dav1d decoder");
        }
        this.nativeHandle = handle;

        int numOutputBuffers = is64Bit ? NUM_OUTPUT_BUFFERS_64 : NUM_OUTPUT_BUFFERS_32;
        this.availableOutputBuffers = new Dav1dOutputBuffer[numOutputBuffers];

        for (int i = 0; i < NUM_INPUT_BUFFERS; i++) {
            DecoderInputBuffer buf =
                    new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT);
            buf.ensureSpaceForWrite(INITIAL_INPUT_BUFFER_SIZE);
            availableInputBuffers[i] = buf;
        }
        availableInputBufferCount = NUM_INPUT_BUFFERS;

        for (int i = 0; i < numOutputBuffers; i++) {
            availableOutputBuffers[i] = new Dav1dOutputBuffer(this::releaseOutputBuffer);
        }
        availableOutputBufferCount = numOutputBuffers;

        decodeThread = new Thread(this::runDecodeLoop, "Dav1dDecoder");
        decodeThread.start();
    }

    @Override
    public String getName() {
        String ver = Dav1dLibrary.getVersion();
        return ver != null ? ("libdav1d-" + ver) : "libdav1d";
    }

    /** Frames before this time (seek pre-roll) are decoded but not output. */
    public void setOutputStartTimeUs(long outputStartTimeUs) {
        synchronized (lock) {
            this.outputStartTimeUs = outputStartTimeUs;
        }
    }

    public void setFastForward(boolean active) {
        this.fastForwardActive = active;
    }

    /** Called on the playback thread when a frame is rendered. */
    public void onFrameRendered() {
        updateDropMonitor(/* dropped= */ false);
    }

    /** Called on the playback thread when a late frame is dropped. */
    public void onFrameDropped() {
        updateDropMonitor(/* dropped= */ true);
    }

    private void updateDropMonitor(boolean dropped) {
        long nowMs = SystemClock.elapsedRealtime();
        if (nowMs < settleUntilMs) {
            windowStartMs = nowMs;
            windowRendered = 0;
            windowDropped = 0;
            return;
        }
        if (dropped) {
            windowDropped++;
        } else {
            windowRendered++;
        }
        if (nowMs - windowStartMs < DROP_WINDOW_MS) {
            return;
        }

        int total = windowRendered + windowDropped;
        if (!highFpsDetected && total >= 45) {
            highFpsDetected = true;
        }

        if (!overloadFallbackActive) {
            if (highFpsDetected) {
                if (windowDropped >= 6) {
                    overloadFallbackActive = true;
                    fallbackEnteredMs = nowMs;
                    fallbackTriggerCount++;
                    consecutiveCleanWindows = 0;
                }
            } else {
                // 24/30 fps: only trigger on sustained severe dropping (>=33% for 2 consecutive seconds)
                // so a couple of stray drops never trigger lower-fps fallback.
                if (windowDropped >= 6 && windowDropped * 3 >= total) {
                    consecutiveHeavyWindows++;
                    if (consecutiveHeavyWindows >= 2) {
                        overloadFallbackActive = true;
                        fallbackEnteredMs = nowMs;
                        fallbackTriggerCount++;
                        consecutiveHeavyWindows = 0;
                        consecutiveCleanWindows = 0;
                    }
                } else {
                    consecutiveHeavyWindows = 0;
                }
            }
        } else if (!highFpsDetected) {
            // Normal-fps stream: recover to full frame rate after a clean hold period;
            // high-fps streams stay latched until seek/flush to avoid periodic stutter retries.
            long holdMs = (fallbackTriggerCount >= 2)
                    ? BACKOFF_RECOVERY_HOLD_MS
                    : NORMAL_RECOVERY_HOLD_MS;
            if (nowMs - fallbackEnteredMs >= holdMs && windowDropped == 0) {
                consecutiveCleanWindows++;
                if (consecutiveCleanWindows >= 2) {
                    overloadFallbackActive = false;
                    consecutiveCleanWindows = 0;
                    settleUntilMs = nowMs + SETTLE_MS;
                }
            } else {
                consecutiveCleanWindows = 0;
            }
        }

        windowStartMs = nowMs;
        windowRendered = 0;
        windowDropped = 0;
    }

    /** Must be called on the playback thread (same thread as [renderToSurface]). */
    public void detachSurface() {
        nativeDetachSurface(nativeHandle);
    }

    /** Must be called on the playback thread. */
    public void renderToSurface(Dav1dOutputBuffer outputBuffer, Surface surface)
            throws Dav1dDecoderException {
        long pic = outputBuffer.nativePictureHandle;
        if (pic == 0L) return;
        int res = nativeRenderToSurface(nativeHandle, pic, surface);
        if (res != 0) {
            throw new Dav1dDecoderException("dav1d surface render failed: " + res);
        }
    }

    @Nullable
    @Override
    public DecoderInputBuffer dequeueInputBuffer() throws Dav1dDecoderException {
        synchronized (lock) {
            maybeThrowException();
            if (dequeuedInputBuffer != null) {
                throw new IllegalStateException("Input buffer already dequeued");
            }
            if (availableInputBufferCount == 0) {
                return null;
            }
            dequeuedInputBuffer = availableInputBuffers[--availableInputBufferCount];
            return dequeuedInputBuffer;
        }
    }

    @Override
    public void queueInputBuffer(DecoderInputBuffer inputBuffer) throws Dav1dDecoderException {
        synchronized (lock) {
            maybeThrowException();
            if (inputBuffer != dequeuedInputBuffer) {
                throw new IllegalArgumentException("Unexpected input buffer");
            }
            queuedInputBuffers.addLast(inputBuffer);
            dequeuedInputBuffer = null;
            lock.notifyAll();
        }
    }

    @Nullable
    @Override
    public Dav1dOutputBuffer dequeueOutputBuffer() throws Dav1dDecoderException {
        synchronized (lock) {
            maybeThrowException();
            if (queuedOutputBuffers.isEmpty()) {
                return null;
            }
            return queuedOutputBuffers.removeFirst();
        }
    }

    @Override
    public void flush() {
        // Reset overload fallback on seek/discontinuity so each segment starts at full frame rate.
        long nowMs = SystemClock.elapsedRealtime();
        overloadFallbackActive = false;
        highFpsDetected = streamFrameRate > 45f;
        settleUntilMs = nowMs + SETTLE_MS;
        windowStartMs = nowMs;
        windowRendered = 0;
        windowDropped = 0;
        consecutiveHeavyWindows = 0;
        consecutiveCleanWindows = 0;
        fallbackTriggerCount = 0;

        synchronized (lock) {
            flushGen++;
            needsNativeFlush = true;
            skippedOutputBufferCount = 0;
            if (dequeuedInputBuffer != null) {
                releaseInputBufferInternal(dequeuedInputBuffer);
                dequeuedInputBuffer = null;
            }
            while (!queuedInputBuffers.isEmpty()) {
                releaseInputBufferInternal(queuedInputBuffers.removeFirst());
            }
            while (!queuedOutputBuffers.isEmpty()) {
                Dav1dOutputBuffer buf = queuedOutputBuffers.removeFirst();
                long pic = buf.nativePictureHandle;
                buf.nativePictureHandle = 0L;
                if (pic != 0L) nativeReleasePicture(pic);
                buf.clear();
                availableOutputBuffers[availableOutputBufferCount++] = buf;
            }
            lock.notifyAll();
        }
    }

    @Override
    public void release() {
        synchronized (lock) {
            released = true;
            lock.notifyAll();
        }
        try {
            decodeThread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        synchronized (lock) {
            while (!queuedOutputBuffers.isEmpty()) {
                Dav1dOutputBuffer buf = queuedOutputBuffers.removeFirst();
                long pic = buf.nativePictureHandle;
                buf.nativePictureHandle = 0L;
                if (pic != 0L) nativeReleasePicture(pic);
                buf.clear();
            }
        }
        nativeClose(nativeHandle);
    }

    private void releaseOutputBuffer(Dav1dOutputBuffer buf) {
        long pic;
        synchronized (lock) {
            pic = buf.nativePictureHandle;
            buf.nativePictureHandle = 0L;
            buf.clear();
            availableOutputBuffers[availableOutputBufferCount++] = buf;
            lock.notifyAll();
        }
        if (pic != 0L) {
            nativeReleasePicture(pic);
        }
    }

    private void releaseInputBufferInternal(DecoderInputBuffer inputBuffer) {
        inputBuffer.clear();
        availableInputBuffers[availableInputBufferCount++] = inputBuffer;
    }

    private void maybeThrowException() throws Dav1dDecoderException {
        if (exception != null) {
            throw exception;
        }
    }

    private void runDecodeLoop() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY);
        } catch (Throwable ignored) {
            // Best-effort thread priority boost.
        }
        long[] meta = new long[5];
        try {
            while (decodeStep(meta)) {
                // Keep decoding until released or fatal error.
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            synchronized (lock) {
                exception = new Dav1dDecoderException("Unexpected dav1d decode error", e);
                lock.notifyAll();
            }
        }
    }

    private boolean decodeStep(long[] meta) throws InterruptedException {
        DecoderInputBuffer inputBuffer;
        int gen;
        boolean doFlush;
        long startUs;

        synchronized (lock) {
            while (!released && !needsNativeFlush && queuedInputBuffers.isEmpty()) {
                lock.wait();
            }
            if (released) return false;
            doFlush = needsNativeFlush;
            needsNativeFlush = false;
            gen = flushGen;
            startUs = outputStartTimeUs;
            inputBuffer = (!doFlush && !queuedInputBuffers.isEmpty())
                    ? queuedInputBuffers.removeFirst()
                    : null;
        }

        if (doFlush) {
            nativeFlush(nativeHandle);
            return true;
        }
        if (inputBuffer == null) return true;

        boolean eos = inputBuffer.isEndOfStream();
        boolean decodeOnly = inputBuffer.isDecodeOnly();
        long timeUs = inputBuffer.timeUs;
        ByteBuffer data = inputBuffer.data;
        int pos = (data != null) ? data.position() : 0;
        int size = (data != null) ? data.remaining() : 0;

        if (eos) {
            // Drain every buffered frame from dav1d's multi-frame lookahead pipeline before EOS.
            if (!drainPictures(meta, gen)) {
                returnReleaseInput(inputBuffer);
                return false;
            }
            Dav1dOutputBuffer eosBuf = acquireOutputBuffer(gen);
            returnReleaseInput(inputBuffer);
            if (eosBuf == null) return !isReleased();
            eosBuf.clear();
            eosBuf.timeUs = timeUs;
            eosBuf.setFlags(C.BUFFER_FLAG_END_OF_STREAM);
            enqueueOutputBuffer(eosBuf, gen);
            return true;
        }

        if (data != null && size > 0) {
            // Skip non-reference frames during seek pre-roll (2x faster seeks, zero visual loss),
            // fast-forward (>1.5x), or sustained overload fallback. Seamless because non-reference
            // frames are never depended on by subsequent frames.
            boolean inSeekPreRoll = (startUs != C.TIME_UNSET)
                    && (timeUs < startUs - PREROLL_MARGIN_US);
            int desiredFrameType = (inSeekPreRoll || fastForwardActive || overloadFallbackActive)
                    ? FRAME_TYPE_REFERENCE
                    : FRAME_TYPE_ALL;
            if (desiredFrameType != currentNativeFrameType) {
                nativeSetDecodeFrameType(nativeHandle, desiredFrameType);
                currentNativeFrameType = desiredFrameType;
            }

            int sendRes = nativeSendData(nativeHandle, data, pos, size, timeUs, decodeOnly);
            returnReleaseInput(inputBuffer);
            while (sendRes == 1) {
                // EAGAIN: drain at least one decoded frame, then retry sending the pending packet.
                if (!drainPictures(meta, gen)) return !isReleased();
                if (isStale(gen)) return true;
                sendRes = nativeSendPending(nativeHandle);
            }
            if (sendRes < 0) {
                // Corrupted packet: ignore and continue rather than killing playback on a glitch.
                return true;
            }
            if (!drainPictures(meta, gen)) return !isReleased();
        } else {
            returnReleaseInput(inputBuffer);
        }
        return true;
    }

    private boolean drainPictures(long[] meta, int gen) throws InterruptedException {
        while (true) {
            if (isStale(gen)) return true;
            int res = nativeGetPicture(nativeHandle, meta);
            if (res == 1) {
                // EAGAIN: no more ready pictures right now.
                return true;
            }
            if (res < 0) {
                // Non-fatal decode error on a frame: skip it and continue.
                return true;
            }
            long picHandle = meta[0];
            long ptsUs = meta[1];
            int width = (int) meta[2];
            int height = (int) meta[3];
            boolean isDecodeOnly = meta[4] != 0L;

            if (isStale(gen)) {
                nativeReleasePicture(picHandle);
                return true;
            }

            if (isDecodeOnly || !isAtLeastOutputStartTimeUs(ptsUs)) {
                // Seek pre-roll frame: drop native picture immediately without queueing.
                nativeReleasePicture(picHandle);
                synchronized (lock) {
                    if (flushGen == gen) skippedOutputBufferCount++;
                }
                continue;
            }

            Dav1dOutputBuffer outBuf = acquireOutputBuffer(gen);
            if (outBuf == null) {
                nativeReleasePicture(picHandle);
                return false;
            }
            outBuf.clear();
            outBuf.timeUs = ptsUs;
            outBuf.width = width;
            outBuf.height = height;
            outBuf.nativePictureHandle = picHandle;
            if (!enqueueOutputBuffer(outBuf, gen)) {
                // Flush raced us — enqueueOutputBuffer already released the picture & buffer.
                return true;
            }
        }
    }

    private boolean isAtLeastOutputStartTimeUs(long timeUs) {
        synchronized (lock) {
            return outputStartTimeUs == C.TIME_UNSET || timeUs >= outputStartTimeUs;
        }
    }

    @Nullable
    private Dav1dOutputBuffer acquireOutputBuffer(int gen) throws InterruptedException {
        synchronized (lock) {
            while (!released && flushGen == gen && availableOutputBufferCount == 0) {
                lock.wait();
            }
            if (released || flushGen != gen) return null;
            return availableOutputBuffers[--availableOutputBufferCount];
        }
    }

    private boolean enqueueOutputBuffer(Dav1dOutputBuffer outBuf, int gen) {
        long stalePic = 0L;
        synchronized (lock) {
            if (released || flushGen != gen) {
                stalePic = outBuf.nativePictureHandle;
                outBuf.nativePictureHandle = 0L;
                outBuf.clear();
                availableOutputBuffers[availableOutputBufferCount++] = outBuf;
                lock.notifyAll();
            } else {
                outBuf.skippedOutputBufferCount = skippedOutputBufferCount;
                skippedOutputBufferCount = 0;
                queuedOutputBuffers.addLast(outBuf);
                lock.notifyAll();
                return true;
            }
        }
        if (stalePic != 0L) nativeReleasePicture(stalePic);
        return false;
    }

    private void returnReleaseInput(DecoderInputBuffer inputBuffer) {
        synchronized (lock) {
            releaseInputBufferInternal(inputBuffer);
            lock.notifyAll();
        }
    }

    private boolean isStale(int gen) {
        synchronized (lock) {
            return released || flushGen != gen;
        }
    }

    private boolean isReleased() {
        synchronized (lock) {
            return released;
        }
    }

    private static native long nativeOpen(
            int nThreads, int maxFrameDelay, boolean applyGrain, boolean skipRestoration);
    private static native void nativeClose(long handle);
    private static native void nativeFlush(long handle);
    private static native void nativeSetDecodeFrameType(long handle, int frameType);
    private static native int nativeSendPending(long handle);
    private static native int nativeSendData(
            long handle, ByteBuffer data, int offset, int size, long timeUs, boolean decodeOnly);
    private static native int nativeGetPicture(long handle, long[] outMeta);
    private static native void nativeReleasePicture(long picHandle);
    private static native void nativeDetachSurface(long handle);
    private static native int nativeRenderToSurface(long handle, long picHandle, Surface surface);
}
