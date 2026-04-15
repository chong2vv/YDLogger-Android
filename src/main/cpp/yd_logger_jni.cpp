#include <jni.h>
#include <string>
#include <android/log.h>
#include "yd-mmap-core/src/YDMmapLogger.h"

#define TAG "YDLogger-JNI"

static yd_logger g_logger;
static char *g_file_path = nullptr;

static void freeFilePath() {
    if (g_file_path) {
        free(g_file_path);
        g_file_path = nullptr;
    }
}

extern "C" {

JNIEXPORT jint JNICALL
Java_com_ydlogger_core_YDMmapBridge_nativeOpen(JNIEnv *env, jclass clazz,
                                                jstring filePath, jboolean readOnly) {
    const char *path = env->GetStringUTFChars(filePath, nullptr);
    if (!path) return -1;

    freeFilePath();
    g_file_path = strdup(path);
    env->ReleaseStringUTFChars(filePath, path);

    g_logger.setFilePath(g_file_path);
    g_logger.setReadWrite(!readOnly);

    int err = g_logger.mmapFile();
    if (err != 0) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "mmapFile failed: %d - %s",
                            err, g_logger.errorDescription(err).c_str());
    }
    return err;
}

JNIEXPORT jint JNICALL
Java_com_ydlogger_core_YDMmapBridge_nativeWrite(JNIEnv *env, jclass clazz,
                                                 jbyteArray data, jint length) {
    if (!g_logger.hasOpened()) return -1;

    jbyte *bytes = env->GetByteArrayElements(data, nullptr);
    if (!bytes) return -1;

    uint32_t totalSize = g_logger.totalSize();
    uint32_t fileSizeMax = g_logger.fileSizeMax();

    if (totalSize + length > fileSizeMax) {
        int expandErr = g_logger.increaseFileSize();
        if (expandErr != 0) {
            env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
            return expandErr;
        }
    }

    int err = g_logger.mRecordeNext(bytes, (size_t) length);
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);

    if (err != 0) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "mRecordeNext failed: %d", err);
    }
    return err;
}

JNIEXPORT jint JNICALL
Java_com_ydlogger_core_YDMmapBridge_nativeSync(JNIEnv *env, jclass clazz) {
    if (!g_logger.hasOpened()) return -1;
    return g_logger.syncAll();
}

JNIEXPORT jint JNICALL
Java_com_ydlogger_core_YDMmapBridge_nativeClose(JNIEnv *env, jclass clazz) {
    if (!g_logger.hasOpened()) return -1;
    g_logger.syncAll();
    int err = g_logger.munmapFile();
    freeFilePath();
    return err;
}

JNIEXPORT jboolean JNICALL
Java_com_ydlogger_core_YDMmapBridge_nativeHasOpened(JNIEnv *env, jclass clazz) {
    return g_logger.hasOpened() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_ydlogger_core_YDMmapBridge_nativeGetTotalSize(JNIEnv *env, jclass clazz) {
    return (jint) g_logger.totalSize();
}

JNIEXPORT jint JNICALL
Java_com_ydlogger_core_YDMmapBridge_nativeGetFileSizeMax(JNIEnv *env, jclass clazz) {
    return (jint) g_logger.fileSizeMax();
}

JNIEXPORT jint JNICALL
Java_com_ydlogger_core_YDMmapBridge_nativeIncreaseFileSize(JNIEnv *env, jclass clazz) {
    if (!g_logger.hasOpened()) return -1;
    return g_logger.increaseFileSize();
}

} // extern "C"
