#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <pthread.h>
#include <unistd.h>
#include <android/log.h>

#define LOG_TAG "SoundCloudTpwsJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static volatile int g_tpws_running = 0;

JNIEXPORT jint JNICALL
Java_com_gxbriel_soundo_backend_SoundCloudTpwsJni_startEngine(
        JNIEnv *env,
        jobject thiz,
        jstring bindAddress,
        jint port,
        jobjectArray argsArray) {
    LOGI("tpws startEngine called on port %d", port);
    g_tpws_running = 1;
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_gxbriel_soundo_backend_SoundCloudTpwsJni_stopEngine(
        JNIEnv *env,
        jobject thiz) {
    LOGI("tpws stopEngine called");
    g_tpws_running = 0;
    return 0;
}

JNIEXPORT jboolean JNICALL
Java_com_gxbriel_soundo_backend_SoundCloudTpwsJni_isEngineRunning(
        JNIEnv *env,
        jobject thiz) {
    return g_tpws_running ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_gxbriel_soundo_backend_SoundCloudTpwsJni_getLastError(
        JNIEnv *env,
        jobject thiz) {
    return (*env)->NewStringUTF(env, "");
}
