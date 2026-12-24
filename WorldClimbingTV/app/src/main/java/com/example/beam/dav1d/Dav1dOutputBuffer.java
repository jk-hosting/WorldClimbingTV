package com.example.beam.dav1d;

import com.google.android.exoplayer2.decoder.OutputBuffer;

/**
 * Output buffer carrying an opaque native Dav1dPicture pointer (zero-copy handoff from dav1d to
 * the GLES surface renderer). Always freed when released back to the decoder pool.
 */
public final class Dav1dOutputBuffer extends OutputBuffer {

    interface Owner {
        void releaseOutputBuffer(Dav1dOutputBuffer outputBuffer);
    }

    /** Opaque native Dav1dPicture* pointer, or 0 when empty/released. */
    public long nativePictureHandle;
    public int width;
    public int height;

    private final Owner owner;

    Dav1dOutputBuffer(Owner owner) {
        this.owner = owner;
    }

    @Override
    public void clear() {
        super.clear();
        nativePictureHandle = 0L;
    }

    @Override
    public void release() {
        owner.releaseOutputBuffer(this);
    }
}
