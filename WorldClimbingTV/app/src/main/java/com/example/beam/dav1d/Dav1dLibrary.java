// Ported from Beam's dav1d decoder (Media3) to the engine's ExoPlayer 2.10.6. libdav1dJNI.so is
// Beam's own build and binds to these class and method names, so package and natives stay as they are.
package com.example.beam.dav1d;

import androidx.annotation.Nullable;

/** Native library loader for Beam's dav1d software AV1 decoder. */
public final class Dav1dLibrary {

    private static final boolean AVAILABLE;
    @Nullable private static final String VERSION;

    static {
        boolean loaded = false;
        String ver = null;
        try {
            System.loadLibrary("dav1dJNI");
            ver = nativeGetVersion();
            loaded = true;
        } catch (UnsatisfiedLinkError ignored) {
            // Library unavailable on this ABI/build.
        }
        AVAILABLE = loaded;
        VERSION = ver;
    }

    private Dav1dLibrary() {}

    public static boolean isAvailable() {
        return AVAILABLE;
    }

    @Nullable
    public static String getVersion() {
        return VERSION;
    }

    private static native String nativeGetVersion();
}
