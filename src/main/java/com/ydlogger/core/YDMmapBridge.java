package com.ydlogger.core;

/**
 * JNI bridge to the yd-mmap-core C++ engine.
 * All native methods operate on a single global yd_logger instance.
 */
public class YDMmapBridge {

    private static boolean sLoaded = false;

    static {
        try {
            System.loadLibrary("ydlogger");
            sLoaded = true;
        } catch (UnsatisfiedLinkError e) {
            android.util.Log.e("YDMmapBridge", "Failed to load ydlogger native lib", e);
        }
    }

    public static boolean isLoaded() {
        return sLoaded;
    }

    public static native int nativeOpen(String filePath, boolean readOnly);

    public static native int nativeWrite(byte[] data, int length);

    public static native int nativeSync();

    public static native int nativeClose();

    public static native boolean nativeHasOpened();

    public static native int nativeGetTotalSize();

    public static native int nativeGetFileSizeMax();

    public static native int nativeIncreaseFileSize();
}
