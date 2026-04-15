package com.ydlogger.core;

import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * File management and log parsing service.
 * Mirrors iOS YDLogService: file listing, auto-cleanup, and tag-based log parsing.
 */
public class YDLogService {

    private static final String TAG = "YDLogService";
    private static final String LOG_FILE_PREFIX = "YDLogger";
    private static final int DEFAULT_CLEAR_DAYS = 10;

    public static final String KEY_ALL_LINES = "YDLogAllLines";
    public static final String KEY_CRASH = "YDLogCrash";
    public static final String KEY_FUNC = "YDLogFunc";
    public static final String KEY_FUNC_ERR = "YDLogFuncErr";
    public static final String KEY_REQ_ERR = "YDLogReqErr";
    public static final String KEY_REQUEST = "YDLogRequest";
    public static final String KEY_ERROR = "YDLogError";
    public static final String KEY_INFO = "YDLogInfo";
    public static final String KEY_DETAIL = "YDLogDetail";
    public static final String KEY_DEBUG = "YDLogDebug";
    public static final String KEY_VERBOSE = "YDLogVerbose";

    private static final Set<String> KNOWN_TAGS = new HashSet<>(Arrays.asList(
            "Erro", "Info", "Deta", "Monitor", "Desc", "Dbug", "Verb",
            "ReqA", "ReqE", "Func", "Fwrd", "Cras"
    ));

    private int mClearDays = DEFAULT_CLEAR_DAYS;
    private String mLogDir;

    public YDLogService(String logDir) {
        mLogDir = logDir;
    }

    public void setClearDays(int days) {
        mClearDays = days;
    }

    /**
     * Auto-clean old log files beyond retention period.
     */
    public void autoClearLogFiles() {
        File dir = new File(mLogDir);
        if (!dir.exists()) return;

        File[] files = dir.listFiles();
        if (files == null) return;

        double now = System.currentTimeMillis() / 1000.0;
        double threshold = mClearDays * 24 * 60 * 60;

        for (File file : files) {
            if (!isValidFileName(file.getName())) continue;
            try {
                String[] parts = file.getName().split("-");
                double fileTime = Double.parseDouble(parts[1]);
                if (now - fileTime > threshold) {
                    file.delete();
                }
            } catch (Exception e) {
                Log.e(TAG, "autoClear error: " + e.getMessage());
            }
        }
    }

    /**
     * Delete all log files.
     */
    public void clearAllLogs() {
        File dir = new File(mLogDir);
        if (!dir.exists()) return;

        File[] files = dir.listFiles();
        if (files == null) return;

        for (File file : files) {
            if (isValidFileName(file.getName())) {
                file.delete();
            }
        }
    }

    /**
     * Get all log file paths, sorted by creation time descending.
     */
    public List<String> getAllLogFiles() {
        File dir = new File(mLogDir);
        if (!dir.exists()) return Collections.emptyList();

        File[] files = dir.listFiles();
        if (files == null) return Collections.emptyList();

        List<File> validFiles = new ArrayList<>();
        for (File file : files) {
            if (isValidFileName(file.getName())) {
                validFiles.add(file);
            }
        }

        Collections.sort(validFiles, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));

        List<String> paths = new ArrayList<>(validFiles.size());
        for (File f : validFiles) {
            paths.add(f.getAbsolutePath());
        }
        return paths;
    }

    /**
     * Parse a log file into categorized lines (mirrors iOS getYDLogInfo:).
     *
     * @return Map with KEY_ALL_LINES → List of String, and tag keys → List of Integer (line indices)
     */
    public Map<String, Object> parseLogFile(String filePath) {
        Map<String, Object> result = new HashMap<>();
        List<String> rawLines = new ArrayList<>();

        try {
            File file = new File(filePath);
            BufferedReader reader = new BufferedReader(new FileReader(file), 8192);
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.length() > 0 && line.charAt(0) == '\0') break;
                if (!line.isEmpty()) {
                    rawLines.add(line);
                }
            }
            reader.close();
        } catch (Exception e) {
            Log.e(TAG, "parseLogFile error", e);
            result.put(KEY_ALL_LINES, rawLines);
            return result;
        }

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        List<String> finalLines = new ArrayList<>(rawLines.size());
        List<Integer> errorArr = new ArrayList<>();
        List<Integer> infoArr = new ArrayList<>();
        List<Integer> detailArr = new ArrayList<>();
        List<Integer> debugArr = new ArrayList<>();
        List<Integer> verboseArr = new ArrayList<>();
        List<Integer> reqArr = new ArrayList<>();
        List<Integer> reqErrArr = new ArrayList<>();
        List<Integer> funcArr = new ArrayList<>();
        List<Integer> funcErrArr = new ArrayList<>();
        List<Integer> crashArr = new ArrayList<>();

        StringBuilder pendingMultiline = new StringBuilder();

        for (String str : rawLines) {
            int spaceIdx = str.indexOf(' ');
            String tag = spaceIdx > 0 ? str.substring(0, spaceIdx) : str;
            boolean isTag = KNOWN_TAGS.contains(tag);

            if (isTag) {
                if (pendingMultiline.length() > 0) {
                    int lastIdx = finalLines.size() - 1;
                    if (lastIdx >= 0) {
                        finalLines.set(lastIdx, pendingMultiline.toString());
                    }
                    pendingMultiline.setLength(0);
                }

                String formatted = formatTimestamp(str, sdf);
                finalLines.add(formatted != null ? formatted : str);
                int idx = finalLines.size() - 1;
                categorizeTag(tag, idx,
                        errorArr, infoArr, detailArr, debugArr, verboseArr,
                        reqArr, reqErrArr, funcArr, funcErrArr, crashArr);
            } else {
                if (finalLines.isEmpty()) {
                    finalLines.add(str);
                    continue;
                }
                if (pendingMultiline.length() == 0) {
                    pendingMultiline.append(finalLines.get(finalLines.size() - 1));
                }
                pendingMultiline.append("\n").append(str);
            }
        }

        if (pendingMultiline.length() > 0 && !finalLines.isEmpty()) {
            finalLines.set(finalLines.size() - 1, pendingMultiline.toString());
        }

        result.put(KEY_ALL_LINES, finalLines);
        result.put(KEY_ERROR, errorArr);
        result.put(KEY_INFO, infoArr);
        result.put(KEY_DETAIL, detailArr);
        result.put(KEY_DEBUG, debugArr);
        result.put(KEY_VERBOSE, verboseArr);
        result.put(KEY_REQ_ERR, reqErrArr);
        result.put(KEY_REQUEST, reqArr);
        result.put(KEY_FUNC, funcArr);
        result.put(KEY_FUNC_ERR, funcErrArr);
        result.put(KEY_CRASH, crashArr);

        return result;
    }

    /**
     * Extract display title (formatted date) from a log file path.
     */
    public String getDisplayTitle(String filePath) {
        try {
            String name = new File(filePath).getName();
            String[] parts = name.split("-");
            if (parts.length >= 2) {
                double ts = Double.parseDouble(parts[1]);
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                return sdf.format(new Date((long) (ts * 1000)));
            }
        } catch (Exception ignored) {
        }
        return filePath;
    }

    /**
     * Get actual content size of a log file (excludes trailing null bytes from mmap).
     */
    public long getActualFileSize(String filePath) {
        try {
            java.io.RandomAccessFile raf = new java.io.RandomAccessFile(filePath, "r");
            long length = raf.length();
            if (length == 0) { raf.close(); return 0; }

            long lo = 0, hi = length - 1;
            while (lo <= hi) {
                long mid = (lo + hi) >>> 1;
                raf.seek(mid);
                int b = raf.read();
                if (b == 0) {
                    hi = mid - 1;
                } else {
                    lo = mid + 1;
                }
            }
            raf.close();
            return lo;
        } catch (Exception e) {
            return new File(filePath).length();
        }
    }

    // --- Internal ---

    private boolean isValidFileName(String name) {
        return name.startsWith(LOG_FILE_PREFIX) && name.split("-").length == 3;
    }

    private boolean isNullBytes(String str) {
        for (int i = 0; i < Math.min(str.length(), 5); i++) {
            if (str.charAt(i) != '\0') return false;
        }
        return str.length() <= 5;
    }

    private void categorizeTag(String tag, int adjustedIndex,
                               List<Integer> errorArr, List<Integer> infoArr,
                               List<Integer> detailArr, List<Integer> debugArr,
                               List<Integer> verboseArr, List<Integer> reqArr,
                               List<Integer> reqErrArr, List<Integer> funcArr,
                               List<Integer> funcErrArr, List<Integer> crashArr) {
        switch (tag) {
            case "Erro":
                errorArr.add(adjustedIndex);
                break;
            case "Info":
            case "Desc":
            case "Monitor":
                infoArr.add(adjustedIndex);
                break;
            case "Deta":
                detailArr.add(adjustedIndex);
                break;
            case "Dbug":
                debugArr.add(adjustedIndex);
                break;
            case "Verb":
                verboseArr.add(adjustedIndex);
                break;
            case "ReqA":
                reqArr.add(adjustedIndex);
                break;
            case "ReqE":
                reqErrArr.add(adjustedIndex);
                break;
            case "Func":
                funcArr.add(adjustedIndex);
                break;
            case "Fwrd":
                funcErrArr.add(adjustedIndex);
                break;
            case "Cras":
                crashArr.add(adjustedIndex);
                break;
        }
    }

    private String formatTimestamp(String line, SimpleDateFormat sdf) {
        try {
            int firstSpace = line.indexOf(' ');
            if (firstSpace < 0) return null;
            int secondSpace = line.indexOf(' ', firstSpace + 1);
            if (secondSpace < 0) secondSpace = line.length();

            String tsStr = line.substring(firstSpace + 1, secondSpace);
            double ts = Double.parseDouble(tsStr);
            String dateStr = sdf.format(new Date((long) (ts * 1000)));
            return dateStr + line.substring(secondSpace);
        } catch (Exception e) {
            return null;
        }
    }
}
