#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <pthread.h>
#include <unistd.h>
#include <getopt.h>
#include <signal.h>
#include <sys/socket.h>
#include <android/log.h>
#include "third_party/byedpi/params.h"
#include "third_party/byedpi/proxy.h"
#include "third_party/byedpi/error.h"

#define LOG_TAG "SoundCloudByeDpiJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
extern int parse_args(int argc, char **argv);
extern int init(void);
extern int run(const union sockaddr_u *srv);
extern void clear_params(char *cmd_line, char **argv);
extern int server_fd;

static pthread_t g_byedpi_thread;
static volatile int g_is_running = 0;
static volatile int g_thread_active = 0;
static volatile int g_last_error = 0;
static pthread_mutex_t g_lifecycle_mutex = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t g_start_cond = PTHREAD_COND_INITIALIZER;

static const struct params default_params = {
    .await_int = 10,
    .ipv6 = 1,
    .resolve = 1,
    .udp = 1,
    .max_open = 512,
    .bfsize = 16384,
    .baddr = {
        .in6 = { .sin6_family = AF_INET6 }
    },
    .laddr = {
        .in = { .sin_family = AF_INET }
    },
    .debug = 0
};

static void reset_params(void) {
    clear_params(NULL, NULL);
    params = default_params;
    optind = 1;
    opterr = 1;
    optopt = 0;
}

static void* byedpi_thread_func(void *arg) {
    pthread_mutex_lock(&g_lifecycle_mutex);
    g_is_running = 1;
    g_last_error = 0;
    pthread_cond_broadcast(&g_start_cond);
    pthread_mutex_unlock(&g_lifecycle_mutex);

    LOGI("ByeDPI thread starting...");
    
    int status = run(&params.laddr);
    if (status < 0) {
        LOGE("ByeDPI run error: %d", status);
        g_last_error = status;
    }
    
    pthread_mutex_lock(&g_lifecycle_mutex);
    g_is_running = 0;
    g_thread_active = 0;
    pthread_cond_broadcast(&g_start_cond);
    pthread_mutex_unlock(&g_lifecycle_mutex);

    LOGI("ByeDPI thread stopped.");
    return NULL;
}

static void stop_internal(void) {
    g_is_running = 0;
    if (server_fd >= 0) {
        shutdown(server_fd, SHUT_RDWR);
    }
    if (g_thread_active) {
        pthread_kill(g_byedpi_thread, SIGTERM);
        pthread_t th = g_byedpi_thread;
        // Unlock lifecycle mutex while joining to avoid deadlock with thread exit
        pthread_mutex_unlock(&g_lifecycle_mutex);
        pthread_join(th, NULL);
        pthread_mutex_lock(&g_lifecycle_mutex);
        g_thread_active = 0;
        server_fd = -1;
    }
}

JNIEXPORT jint JNICALL
Java_com_gxbriel_soundo_backend_SoundCloudByeDpiJni_nativeStart(
        JNIEnv *env,
        jobject thiz,
        jobjectArray argsArray) {
    pthread_mutex_lock(&g_lifecycle_mutex);
    if (g_is_running || g_thread_active) {
        LOGW("ByeDPI engine already running or thread active, stopping previous instance first...");
        stop_internal();
        if (g_is_running) {
            LOGW("Previous ByeDPI thread is still shutting down; refusing to reuse global params yet.");
            pthread_mutex_unlock(&g_lifecycle_mutex);
            return -3;
        }
    }
    int argc = (*env)->GetArrayLength(env, argsArray);
    char **argv = (char **)calloc(argc + 1, sizeof(char *));
    if (!argv) {
        pthread_mutex_unlock(&g_lifecycle_mutex);
        return -1;
    }

    for (int i = 0; i < argc; i++) {
        jstring argStr = (jstring)(*env)->GetObjectArrayElement(env, argsArray, i);
        const char *utf = (*env)->GetStringUTFChars(env, argStr, NULL);
        argv[i] = strdup(utf);
        (*env)->ReleaseStringUTFChars(env, argStr, utf);
    }
    argv[argc] = NULL;

    reset_params();
    int parse_res = parse_args(argc, argv);
    if (parse_res != 0) {
        LOGE("ByeDPI parse_args failed: %d", parse_res);
        for (int i = 0; i < argc; i++) free(argv[i]);
        free(argv);
        pthread_mutex_unlock(&g_lifecycle_mutex);
        return parse_res;
    }

    INIT_ADDR_STR(params.laddr);
    LOGI("ByeDPI listen target: %s:%d", ADDR_STR, ntohs(params.laddr.in.sin_port));

    if (init() < 0) {
        LOGE("ByeDPI init failed.");
        clear_params(NULL, argv);
        for (int i = 0; i < argc; i++) free(argv[i]);
        free(argv);
        pthread_mutex_unlock(&g_lifecycle_mutex);
        return -1;
    }

    g_thread_active = 1;
    g_is_running = 0;
    if (pthread_create(&g_byedpi_thread, NULL, byedpi_thread_func, NULL) != 0) {
        LOGE("pthread_create failed for ByeDPI");
        g_is_running = 0;
        g_thread_active = 0;
        clear_params(NULL, argv);
        for (int i = 0; i < argc; i++) free(argv[i]);
        free(argv);
        pthread_mutex_unlock(&g_lifecycle_mutex);
        return -2;
    }

    // Wait for worker thread to signal that it has started
    struct timespec ts;
    clock_gettime(CLOCK_REALTIME, &ts);
    ts.tv_nsec += 300000000; // 300ms
    if (ts.tv_nsec >= 1000000000) {
        ts.tv_sec += 1;
        ts.tv_nsec -= 1000000000;
    }
    while (!g_is_running && g_thread_active) {
        if (pthread_cond_timedwait(&g_start_cond, &g_lifecycle_mutex, &ts) != 0) {
            break;
        }
    }

    for (int i = 0; i < argc; i++) free(argv[i]);
    free(argv);
    pthread_mutex_unlock(&g_lifecycle_mutex);
    return 0;
}

JNIEXPORT void JNICALL
Java_com_gxbriel_soundo_backend_SoundCloudByeDpiJni_nativeStop(
        JNIEnv *env,
        jobject thiz) {
    pthread_mutex_lock(&g_lifecycle_mutex);
    LOGI("Stopping ByeDPI native engine...");
    stop_internal();
    pthread_mutex_unlock(&g_lifecycle_mutex);
}

JNIEXPORT jboolean JNICALL
Java_com_gxbriel_soundo_backend_SoundCloudByeDpiJni_nativeIsRunning(
        JNIEnv *env,
        jobject thiz) {
    return g_is_running ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_gxbriel_soundo_backend_SoundCloudByeDpiJni_nativeGetLastError(
        JNIEnv *env,
        jobject thiz) {
    return g_last_error;
}
