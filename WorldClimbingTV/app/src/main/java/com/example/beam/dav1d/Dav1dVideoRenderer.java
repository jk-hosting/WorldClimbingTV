package com.example.beam.dav1d;

import android.os.Handler;
import android.os.SystemClock;
import android.view.Surface;
import androidx.annotation.Nullable;
import com.google.android.exoplayer2.BaseRenderer;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlaybackException;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.FormatHolder;
import com.google.android.exoplayer2.decoder.DecoderCounters;
import com.google.android.exoplayer2.decoder.DecoderInputBuffer;
import com.google.android.exoplayer2.util.Assertions;
import com.google.android.exoplayer2.util.MimeTypes;
import com.google.android.exoplayer2.video.VideoRendererEventListener;
import com.google.android.exoplayer2.video.VideoRendererEventListener.EventDispatcher;

/**
 * Software AV1 video renderer backed by libdav1d + GPU EGL/GLES YUV->RGB rendering. The frame
 * timing and dropping rules are ExoPlayer 2.10.6's own software renderer's (LibvpxVideoRenderer,
 * Apache License 2.0), without DRM and with a surface as the only output.
 */
public final class Dav1dVideoRenderer extends BaseRenderer {

    /** Whether the renderer may be used now; asked at every track selection. */
    public interface Switch {
        boolean isOn();
    }

    /** Above 1080p a TV box can't keep up in software; VP9 plays those in hardware. */
    private static final int MAX_PIXELS = 1920 * 1088;

    private final long allowedJoiningTimeMs;
    private final int maxDroppedFramesToNotify;
    private final Switch enabledSwitch;
    private final EventDispatcher eventDispatcher;
    private final FormatHolder formatHolder = new FormatHolder();
    private final DecoderInputBuffer flagsOnlyBuffer = DecoderInputBuffer.newFlagsOnlyInstance();

    @Nullable private Format format;
    @Nullable private Dav1dDecoder decoder;
    @Nullable private DecoderInputBuffer inputBuffer;
    @Nullable private Dav1dOutputBuffer outputBuffer;
    @Nullable private Surface surface;

    private float operatingRate = 1f;
    private boolean renderedFirstFrame;
    private long startPositionUs = C.TIME_UNSET;
    private long initialPositionUs = C.TIME_UNSET;
    private long joiningDeadlineMs = C.TIME_UNSET;
    private boolean inputStreamEnded;
    private boolean outputStreamEnded;
    private int reportedWidth = Format.NO_VALUE;
    private int reportedHeight = Format.NO_VALUE;

    private long droppedFrameAccumulationStartTimeMs;
    private int droppedFrames;
    private int consecutiveDroppedFrameCount;
    private int buffersInCodecCount;
    private long lastRenderTimeUs;
    private DecoderCounters decoderCounters = new DecoderCounters();

    public Dav1dVideoRenderer(
            long allowedJoiningTimeMs,
            @Nullable Handler eventHandler,
            @Nullable VideoRendererEventListener eventListener,
            int maxDroppedFramesToNotify,
            Switch enabledSwitch) {
        super(C.TRACK_TYPE_VIDEO);
        this.allowedJoiningTimeMs = allowedJoiningTimeMs;
        this.maxDroppedFramesToNotify = maxDroppedFramesToNotify;
        this.enabledSwitch = enabledSwitch;
        this.eventDispatcher = new EventDispatcher(eventHandler, eventListener);
    }

    @Override
    public int supportsFormat(Format format) {
        if (!MimeTypes.VIDEO_AV1.equalsIgnoreCase(format.sampleMimeType)) {
            return FORMAT_UNSUPPORTED_TYPE;
        }
        if (!enabledSwitch.isOn() || !Dav1dLibrary.isAvailable()) {
            return FORMAT_UNSUPPORTED_SUBTYPE;
        }
        if (format.drmInitData != null) {
            return FORMAT_UNSUPPORTED_DRM;
        }
        boolean fits = format.width <= 0 || format.height <= 0
                || format.width * format.height <= MAX_PIXELS;
        return (fits ? FORMAT_HANDLED : FORMAT_EXCEEDS_CAPABILITIES) | ADAPTIVE_SEAMLESS;
    }

    @Override
    public void setOperatingRate(float operatingRate) {
        this.operatingRate = operatingRate;
        if (decoder != null) {
            decoder.setFastForward(operatingRate > 1.5f);
        }
    }

    @Override
    public void handleMessage(int messageType, @Nullable Object message)
            throws ExoPlaybackException {
        if (messageType == C.MSG_SET_SURFACE) {
            setSurface((Surface) message);
        } else {
            super.handleMessage(messageType, message);
        }
    }

    private void setSurface(@Nullable Surface newSurface) {
        if (surface != newSurface) {
            // The player waits for this message before the old surface goes: let go of it now.
            if (decoder != null) {
                decoder.detachSurface();
            }
            surface = newSurface;
            renderedFirstFrame = false;
            if (newSurface != null) {
                maybeRenotifyVideoSizeChanged();
                if (getState() == STATE_STARTED) {
                    setJoiningDeadlineMs();
                }
            } else {
                clearReportedVideoSize();
            }
        } else if (newSurface != null) {
            maybeRenotifyVideoSizeChanged();
            if (renderedFirstFrame) {
                eventDispatcher.renderedFirstFrame(newSurface);
            }
        }
    }

    // ---- Life cycle ----

    @Override
    protected void onEnabled(boolean joining) {
        decoderCounters = new DecoderCounters();
        eventDispatcher.enabled(decoderCounters);
    }

    @Override
    protected void onPositionReset(long positionUs, boolean joining) {
        inputStreamEnded = false;
        outputStreamEnded = false;
        renderedFirstFrame = false;
        startPositionUs = positionUs;
        initialPositionUs = C.TIME_UNSET;
        consecutiveDroppedFrameCount = 0;
        if (decoder != null) {
            flushDecoder();
            decoder.setOutputStartTimeUs(positionUs);
        }
        if (joining) {
            setJoiningDeadlineMs();
        } else {
            joiningDeadlineMs = C.TIME_UNSET;
        }
    }

    @Override
    protected void onStarted() {
        droppedFrames = 0;
        droppedFrameAccumulationStartTimeMs = SystemClock.elapsedRealtime();
        lastRenderTimeUs = SystemClock.elapsedRealtime() * 1000;
    }

    @Override
    protected void onStopped() {
        joiningDeadlineMs = C.TIME_UNSET;
        maybeNotifyDroppedFrames();
    }

    @Override
    protected void onDisabled() {
        format = null;
        clearReportedVideoSize();
        renderedFirstFrame = false;
        try {
            releaseDecoder();
        } finally {
            eventDispatcher.disabled(decoderCounters);
        }
    }

    private void flushDecoder() {
        buffersInCodecCount = 0;
        inputBuffer = null;
        releaseOutputBuffer();
        decoder.flush();
    }

    private void releaseDecoder() {
        inputBuffer = null;
        releaseOutputBuffer();
        buffersInCodecCount = 0;
        if (decoder != null) {
            // Frees the surface for the hardware decoder, should it take over.
            decoder.detachSurface();
            decoder.release();
            decoder = null;
            decoderCounters.decoderReleaseCount++;
        }
    }

    private void releaseOutputBuffer() {
        if (outputBuffer != null) {
            outputBuffer.release();
            outputBuffer = null;
        }
    }

    // ---- Playback ----

    @Override
    public boolean isEnded() {
        return outputStreamEnded;
    }

    @Override
    public boolean isReady() {
        if (format != null && (isSourceReady() || outputBuffer != null)
                && (renderedFirstFrame || surface == null)) {
            joiningDeadlineMs = C.TIME_UNSET;
            return true;
        }
        if (joiningDeadlineMs == C.TIME_UNSET) {
            return false;
        }
        if (SystemClock.elapsedRealtime() < joiningDeadlineMs) {
            return true;
        }
        joiningDeadlineMs = C.TIME_UNSET;
        return false;
    }

    @Override
    public void render(long positionUs, long elapsedRealtimeUs) throws ExoPlaybackException {
        if (outputStreamEnded) {
            return;
        }
        if (format == null) {
            flagsOnlyBuffer.clear();
            int result = readSource(formatHolder, flagsOnlyBuffer, true);
            if (result == C.RESULT_FORMAT_READ) {
                onInputFormatChanged(formatHolder.format);
            } else if (result == C.RESULT_BUFFER_READ) {
                // End of stream before any format.
                Assertions.checkState(flagsOnlyBuffer.isEndOfStream());
                inputStreamEnded = true;
                outputStreamEnded = true;
                return;
            } else {
                return;
            }
        }
        try {
            maybeInitDecoder();
            while (drainOutputBuffer(positionUs)) {}
            while (feedInputBuffer()) {}
        } catch (Dav1dDecoderException e) {
            throw ExoPlaybackException.createForRenderer(e, getIndex());
        }
        decoderCounters.ensureUpdated();
    }

    private void onInputFormatChanged(Format newFormat) {
        // Same decoder: dav1d reads size and depth changes from the stream itself.
        format = newFormat;
        eventDispatcher.inputFormatChanged(newFormat);
    }

    private void maybeInitDecoder() throws Dav1dDecoderException {
        if (decoder != null) {
            return;
        }
        long startMs = SystemClock.elapsedRealtime();
        decoder = new Dav1dDecoder(format.frameRate, operatingRate > 1.5f);
        decoder.setOutputStartTimeUs(startPositionUs);
        long endMs = SystemClock.elapsedRealtime();
        eventDispatcher.decoderInitialized(decoder.getName(), endMs, endMs - startMs);
        decoderCounters.decoderInitCount++;
    }

    private boolean feedInputBuffer() throws Dav1dDecoderException, ExoPlaybackException {
        if (inputStreamEnded) {
            return false;
        }
        if (inputBuffer == null) {
            inputBuffer = decoder.dequeueInputBuffer();
            if (inputBuffer == null) {
                return false;
            }
        }
        int result = readSource(formatHolder, inputBuffer, false);
        if (result == C.RESULT_NOTHING_READ) {
            return false;
        }
        if (result == C.RESULT_FORMAT_READ) {
            onInputFormatChanged(formatHolder.format);
            return true;
        }
        if (inputBuffer.isEndOfStream()) {
            inputStreamEnded = true;
            decoder.queueInputBuffer(inputBuffer);
            inputBuffer = null;
            return false;
        }
        inputBuffer.flip();
        decoder.queueInputBuffer(inputBuffer);
        buffersInCodecCount++;
        decoderCounters.inputBufferCount++;
        inputBuffer = null;
        return true;
    }

    /** Returns whether there may be more output to drain. */
    private boolean drainOutputBuffer(long positionUs)
            throws Dav1dDecoderException, ExoPlaybackException {
        if (outputBuffer == null) {
            outputBuffer = decoder.dequeueOutputBuffer();
            if (outputBuffer == null) {
                return false;
            }
            decoderCounters.skippedOutputBufferCount += outputBuffer.skippedOutputBufferCount;
            buffersInCodecCount -= outputBuffer.skippedOutputBufferCount;
        }
        if (outputBuffer.isEndOfStream()) {
            releaseOutputBuffer();
            outputStreamEnded = true;
            return false;
        }
        if (!processOutputBuffer(positionUs)) {
            return false;
        }
        buffersInCodecCount--;
        outputBuffer = null;
        return true;
    }

    /** Renders, skips or drops {@link #outputBuffer}; false when it isn't due yet. */
    private boolean processOutputBuffer(long positionUs)
            throws Dav1dDecoderException, ExoPlaybackException {
        if (initialPositionUs == C.TIME_UNSET) {
            initialPositionUs = positionUs;
        }
        long earlyUs = outputBuffer.timeUs - positionUs;
        if (surface == null) {
            // Skip frames in sync with playback, to be at the right one when a surface comes.
            if (isBufferLate(earlyUs)) {
                decoderCounters.skippedOutputBufferCount++;
                outputBuffer.release();
                return true;
            }
            return false;
        }
        long sinceLastRenderUs = SystemClock.elapsedRealtime() * 1000 - lastRenderTimeUs;
        boolean isStarted = getState() == STATE_STARTED;
        if (!renderedFirstFrame
                || (isStarted && isBufferLate(earlyUs) && sinceLastRenderUs > 100_000)) {
            renderOutputBuffer();
            return true;
        }
        if (!isStarted || positionUs == initialPositionUs) {
            return false;
        }
        if (isBufferVeryLate(earlyUs) && maybeDropBuffersToKeyframe(positionUs)) {
            return false;
        }
        if (isBufferLate(earlyUs)) {
            updateDroppedBufferCounters(1);
            outputBuffer.release();
            decoder.onFrameDropped();
            return true;
        }
        if (earlyUs < 30_000) {
            renderOutputBuffer();
            return true;
        }
        return false;
    }

    private void renderOutputBuffer() throws Dav1dDecoderException {
        lastRenderTimeUs = SystemClock.elapsedRealtime() * 1000;
        if (reportedWidth != outputBuffer.width || reportedHeight != outputBuffer.height) {
            reportedWidth = outputBuffer.width;
            reportedHeight = outputBuffer.height;
            eventDispatcher.videoSizeChanged(reportedWidth, reportedHeight, 0, 1);
        }
        decoder.renderToSurface(outputBuffer, surface);
        outputBuffer.release();
        decoder.onFrameRendered();
        consecutiveDroppedFrameCount = 0;
        decoderCounters.renderedOutputBufferCount++;
        if (!renderedFirstFrame) {
            renderedFirstFrame = true;
            eventDispatcher.renderedFirstFrame(surface);
        }
    }

    /** Far behind: jumps to the next keyframe already loaded, if there is one before now. */
    private boolean maybeDropBuffersToKeyframe(long positionUs) throws ExoPlaybackException {
        int droppedSourceBufferCount = skipSource(positionUs);
        if (droppedSourceBufferCount == 0) {
            return false;
        }
        decoderCounters.droppedToKeyframeCount++;
        updateDroppedBufferCounters(buffersInCodecCount + droppedSourceBufferCount);
        flushDecoder();
        return true;
    }

    private void updateDroppedBufferCounters(int count) {
        decoderCounters.droppedBufferCount += count;
        droppedFrames += count;
        consecutiveDroppedFrameCount += count;
        decoderCounters.maxConsecutiveDroppedBufferCount =
                Math.max(consecutiveDroppedFrameCount, decoderCounters.maxConsecutiveDroppedBufferCount);
        if (maxDroppedFramesToNotify > 0 && droppedFrames >= maxDroppedFramesToNotify) {
            maybeNotifyDroppedFrames();
        }
    }

    private void setJoiningDeadlineMs() {
        joiningDeadlineMs = allowedJoiningTimeMs > 0
                ? SystemClock.elapsedRealtime() + allowedJoiningTimeMs : C.TIME_UNSET;
    }

    private void clearReportedVideoSize() {
        reportedWidth = Format.NO_VALUE;
        reportedHeight = Format.NO_VALUE;
    }

    private void maybeRenotifyVideoSizeChanged() {
        if (reportedWidth != Format.NO_VALUE || reportedHeight != Format.NO_VALUE) {
            eventDispatcher.videoSizeChanged(reportedWidth, reportedHeight, 0, 1);
        }
    }

    private void maybeNotifyDroppedFrames() {
        if (droppedFrames > 0) {
            long now = SystemClock.elapsedRealtime();
            eventDispatcher.droppedFrames(droppedFrames, now - droppedFrameAccumulationStartTimeMs);
            droppedFrames = 0;
            droppedFrameAccumulationStartTimeMs = now;
        }
    }

    /** Should have been shown more than 30 ms ago. */
    private static boolean isBufferLate(long earlyUs) {
        return earlyUs < -30_000;
    }

    /** Should have been shown more than 500 ms ago. */
    private static boolean isBufferVeryLate(long earlyUs) {
        return earlyUs < -500_000;
    }
}
