package com.ydlogger;

import android.content.Context;

import com.ydlogger.core.YDLogLevel;
import com.ydlogger.core.YDLogService;
import com.ydlogger.core.YDLogWriter;

/**
 * Public API for YDLogger — mmap-based file logging system.
 * <p>
 * Usage:
 * <pre>
 *   YDLog.init(context);
 *   YDLog.setLevel(YDLogLevel.DETAIL);
 *   YDLog.i("user logged in");
 *   YDLog.e("something went wrong");
 * </pre>
 */
public final class YDLog {

    private static volatile YDLogWriter sWriter;
    private static volatile YDLogService sService;
    private static volatile boolean sInitialized = false;

    private YDLog() {
    }

    /**
     * Initialize the logger. Call once in Application.onCreate().
     */
    public static void init(Context context) {
        if (sInitialized) return;
        synchronized (YDLog.class) {
            if (sInitialized) return;

            try {
                sWriter = new YDLogWriter();
                String filesDir = context.getFilesDir().getAbsolutePath();
                sWriter.start(filesDir);

                sService = new YDLogService(sWriter.getLogDir());
                sWriter.postBackground(sService::autoClearLogFiles);

                sInitialized = true;
            } catch (Throwable t) {
                android.util.Log.e("YDLog", "init failed", t);
            }
        }
    }

    public static void setLevel(YDLogLevel level) {
        if (sWriter != null) {
            sWriter.setLevel(level);
        }
    }

    public static YDLogLevel getLevel() {
        return sWriter != null ? sWriter.getLevel() : YDLogLevel.DETAIL;
    }

    // --- Convenience log methods ---

    /** Error level — tag: Erro */
    public static void e(String message) {
        if (sWriter != null) sWriter.logError(message);
    }

    /** Info level — tag: Info */
    public static void i(String message) {
        if (sWriter != null) sWriter.logInfo(message);
    }

    /** Detail level with caller info — tag: Deta */
    public static void d(String message) {
        if (sWriter != null) {
            StackTraceElement caller = getCaller();
            String method = caller != null ? caller.getMethodName() : "";
            sWriter.logDetail(method, message);
        }
    }

    /** Debug level — tag: Dbug */
    public static void debug(String message) {
        if (sWriter != null) sWriter.logDebug(message);
    }

    /** Verbose level with full caller info — tag: Verb */
    public static void v(String message) {
        if (sWriter != null) {
            StackTraceElement caller = getCaller();
            if (caller != null) {
                sWriter.logVerbose(caller.getMethodName(), caller.getFileName(),
                        caller.getLineNumber(), message);
            } else {
                sWriter.logVerbose("", "", 0, message);
            }
        }
    }

    /** Monitor detail — tag: Monitor */
    public static void monitor(String message) {
        if (sWriter != null) sWriter.logMonitorDetail(message);
    }

    /** HTTP success log — tag: ReqA */
    public static void logHttp(String url, int code, String args, String response) {
        if (sWriter != null) sWriter.logHttpSuccess(url, code, args, response);
    }

    /** HTTP error log — tag: ReqE */
    public static void logHttpError(String url, int code, String args, String error) {
        if (sWriter != null) sWriter.logHttpError(url, code, args, error);
    }

    /** Force sync data to disk. */
    public static void sync() {
        if (sWriter != null) sWriter.sync();
    }

    /**
     * Shutdown the logger. Call in Application terminate or process exit.
     */
    public static void close() {
        if (sWriter != null) sWriter.shutdown();
    }

    // --- Service access (for UI / file management) ---

    public static YDLogService getService() {
        return sService;
    }

    public static YDLogWriter getWriter() {
        return sWriter;
    }

    public static boolean isInitialized() {
        return sInitialized;
    }

    // --- Internal ---

    private static StackTraceElement getCaller() {
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        // [0]=getStackTrace, [1]=getCaller, [2]=YDLog.x(), [3]=actual caller
        if (stack.length > 3) {
            return stack[3];
        }
        return null;
    }
}
