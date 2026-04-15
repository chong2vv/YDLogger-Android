package com.ydlogger.core;

import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Core log writer backed by mmap C++ engine.
 * All writes are serialized on a dedicated HandlerThread (mirrors iOS NSThread approach).
 * Log format is identical to iOS YDMmapLogService for cross-platform consistency.
 */
public class YDLogWriter {

    private static final String TAG = "YDLogWriter";
    private static final String LOG_DIR_NAME = "YDLog";
    private static final String LOG_FILE_PREFIX = "YDLogger";

    private final HandlerThread mLogThread;
    private final Handler mHandler;
    private volatile YDLogLevel mLevel = YDLogLevel.DETAIL;
    private volatile boolean mOpened = false;
    private String mLogDir;
    private String mCurrentFilePath;
    private String mFileName;
    private Thread.UncaughtExceptionHandler mPreviousHandler;

    public YDLogWriter() {
        mLogThread = new HandlerThread("com.WYD.YDLogThread");
        mLogThread.start();
        mHandler = new Handler(mLogThread.getLooper());
    }

    public void setLevel(YDLogLevel level) {
        mLevel = level;
    }

    public YDLogLevel getLevel() {
        return mLevel;
    }

    public String getLogDir() {
        return mLogDir;
    }

    public String getCurrentFilePath() {
        return mCurrentFilePath;
    }

    public boolean isOpened() {
        return mOpened;
    }

    /**
     * Start the logger. Creates log directory and opens the mmap file.
     * All heavy I/O (mkdir, file create, mmap) runs on the dedicated log thread
     * to avoid blocking the main thread.
     *
     * @param filesDir context.getFilesDir() path
     */
    public void start(String filesDir) {
        mLogDir = filesDir + File.separator + LOG_DIR_NAME;
        mFileName = LOG_FILE_PREFIX;

        mHandler.post(() -> {
            try {
                File dir = new File(mLogDir);
                if (!dir.exists()) {
                    dir.mkdirs();
                }

                mCurrentFilePath = generateFilePath(mFileName);

                File logFile = new File(mCurrentFilePath);
                if (!logFile.exists()) {
                    logFile.createNewFile();
                }

                int err = YDMmapBridge.nativeOpen(mCurrentFilePath, false);
                if (err == 0) {
                    mOpened = true;
                } else {
                    Log.e(TAG, "nativeOpen failed: " + err);
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to start logger", e);
            }
        });

        installCrashHandler();
    }

    public void postBackground(Runnable task) {
        mHandler.post(task);
    }

    public void close() {
        mHandler.post(() -> {
            if (mOpened) {
                YDMmapBridge.nativeSync();
                YDMmapBridge.nativeClose();
                mOpened = false;
            }
        });
    }

    public void sync() {
        mHandler.post(() -> {
            if (mOpened) {
                YDMmapBridge.nativeSync();
            }
        });
    }

    public void shutdown() {
        if (mOpened) {
            YDMmapBridge.nativeSync();
            YDMmapBridge.nativeClose();
            mOpened = false;
        }
        mLogThread.quitSafely();
        restoreCrashHandler();
    }

    // --- Log methods with iOS-compatible format ---

    public void logError(String message) {
        if (mLevel.getValue() < YDLogLevel.ERROR.getValue()) return;
        String line = String.format(Locale.US, "Erro %.3f %s\n", timestamp(), message);
        writeAsync(line);
    }

    public void logInfo(String message) {
        if (mLevel.getValue() < YDLogLevel.INFO.getValue()) return;
        String line = String.format(Locale.US, "Info %.3f %s\n", timestamp(), message);
        writeAsync(line);
    }

    public void logDetail(String method, String message) {
        if (mLevel.getValue() < YDLogLevel.DETAIL.getValue()) return;
        String line = String.format(Locale.US, "Deta %.3f [%s] %s:%s\n",
                timestamp(), threadInfo(), method, message);
        writeAsync(line);
    }

    public void logMonitorDetail(String message) {
        if (mLevel.getValue() < YDLogLevel.DETAIL.getValue()) return;
        String line = String.format(Locale.US, "Monitor %.3f [%s] :%s\n",
                timestamp(), threadInfo(), message);
        writeAsync(line);
    }

    public void logDebug(String message) {
        if (mLevel.getValue() < YDLogLevel.DEBUG.getValue()) return;
        String line = String.format(Locale.US, "Dbug %.3f %s\n", timestamp(), message);
        writeAsync(line);
    }

    public void logVerbose(String method, String file, int lineNum, String message) {
        if (mLevel.getValue() < YDLogLevel.VERBOSE.getValue()) return;
        String line = String.format(Locale.US, "Verb %.3f [%s] %s in %s:%d %s\n",
                timestamp(), threadInfo(), method, file, lineNum, message);
        writeAsync(line);
    }

    public void logHttpSuccess(String url, int code, String args, String response) {
        String line = String.format(Locale.US, "ReqA %.3f <%s %d>:%s_%s\n",
                timestamp(), url, code, args, response);
        writeAsync(line);
    }

    public void logHttpError(String url, int code, String args, String error) {
        String line = String.format(Locale.US, "ReqE %.3f <%s %d>:%s_%s\n",
                timestamp(), url, code, args, error);
        writeAsync(line);
    }

    public void logCrash(String crashInfo) {
        String line = String.format(Locale.US, "Cras %.3f %s\n", timestamp(), crashInfo);
        writeSync(line);
    }

    // --- Internal ---

    private void writeAsync(String line) {
        if (!mOpened) return;
        mHandler.post(() -> writeInternal(line));
    }

    private void writeSync(String line) {
        if (!mOpened) return;
        writeInternal(line);
    }

    private void writeInternal(String line) {
        byte[] data = line.getBytes(StandardCharsets.UTF_8);

        if (data.length > YDMmapBridge.nativeGetFileSizeMax()) {
            String errLine = String.format(Locale.US, "Erro %.3f string too long (%dKB), cannot write\n",
                    timestamp(), data.length / 1024);
            data = errLine.getBytes(StandardCharsets.UTF_8);
        }

        int totalSize = YDMmapBridge.nativeGetTotalSize();
        int fileSizeMax = YDMmapBridge.nativeGetFileSizeMax();

        if (totalSize + data.length > fileSizeMax) {
            int expandErr = YDMmapBridge.nativeIncreaseFileSize();
            if (expandErr != 0) {
                reopenNewFile();
                return;
            }
        }

        int err = YDMmapBridge.nativeWrite(data, data.length);
        if (err != 0) {
            Log.e(TAG, "write failed: " + err);
        }
    }

    private void reopenNewFile() {
        YDMmapBridge.nativeSync();
        YDMmapBridge.nativeClose();
        mOpened = false;

        mCurrentFilePath = generateFilePath(mFileName);
        File logFile = new File(mCurrentFilePath);
        try {
            logFile.createNewFile();
        } catch (Exception e) {
            Log.e(TAG, "Failed to create new log file", e);
            return;
        }

        int err = YDMmapBridge.nativeOpen(mCurrentFilePath, false);
        if (err == 0) {
            mOpened = true;
        } else {
            Log.e(TAG, "reopen failed: " + err);
        }
    }

    private String generateFilePath(String name) {
        return String.format(Locale.US, "%s/%s-%.0f-%d",
                mLogDir, name, timestamp(), System.nanoTime());
    }

    private double timestamp() {
        return System.currentTimeMillis() / 1000.0;
    }

    private String threadInfo() {
        Thread t = Thread.currentThread();
        if (t.getName() != null && !t.getName().isEmpty()) {
            return t.getName();
        }
        return String.valueOf(t.getId());
    }

    private void installCrashHandler() {
        mPreviousHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            StringBuilder sb = new StringBuilder();
            sb.append(throwable.toString()).append("\n");
            for (StackTraceElement el : throwable.getStackTrace()) {
                sb.append("    at ").append(el.toString()).append("\n");
            }
            logCrash(sb.toString());

            if (mOpened) {
                YDMmapBridge.nativeSync();
                YDMmapBridge.nativeClose();
                mOpened = false;
            }

            if (mPreviousHandler != null) {
                mPreviousHandler.uncaughtException(thread, throwable);
            }
        });
    }

    private void restoreCrashHandler() {
        if (mPreviousHandler != null) {
            Thread.setDefaultUncaughtExceptionHandler(mPreviousHandler);
            mPreviousHandler = null;
        }
    }
}
