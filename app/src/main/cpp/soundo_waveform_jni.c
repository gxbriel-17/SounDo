#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <math.h>
#include <time.h>
#include <android/log.h>

#define DR_MP3_IMPLEMENTATION
#define DR_MP3_NO_STDIO
#include "third_party/dr_mp3.h"

#define LOG_TAG "SoundoWaveformNative"
#define CANONICAL_BUCKETS 1024
#define DECODE_CHUNK_FRAMES 4096
#define MIN_DECODE_COVERAGE 0.99

typedef struct {
    int fd;
    int64_t size;
    JNIEnv* env;
    jobject cancelled;
    jmethodID isCancelled;
    int64_t deadlineMs;
} FdReader;

static int64_t monotonic_ms(void) {
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) return 0;
    return (int64_t)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}

static int decode_stopped(FdReader* reader) {
    if (monotonic_ms() >= reader->deadlineMs) return 1;
    jboolean cancelled = (*reader->env)->CallBooleanMethod(reader->env, reader->cancelled, reader->isCancelled);
    if ((*reader->env)->ExceptionCheck(reader->env)) {
        (*reader->env)->ExceptionClear(reader->env);
        return 1;
    }
    return cancelled ? 1 : 0;
}

static size_t fd_read_cb(void* pUserData, void* pBufferOut, size_t bytesToRead) {
    FdReader* reader = (FdReader*)pUserData;
    uint8_t* dst = (uint8_t*)pBufferOut;
    size_t total = 0;
    while (total < bytesToRead) {
        if (decode_stopped(reader)) break;
        ssize_t n = read(reader->fd, dst + total, bytesToRead - total);
        if (n <= 0) break;
        total += (size_t)n;
    }
    return total;
}

static drmp3_bool32 fd_seek_cb(void* pUserData, int offset, drmp3_seek_origin origin) {
    FdReader* reader = (FdReader*)pUserData;
    int whence = SEEK_SET;
    if (origin == DRMP3_SEEK_CUR) whence = SEEK_CUR;
    else if (origin == DRMP3_SEEK_END) whence = SEEK_END;
    off_t res = lseek(reader->fd, (off_t)offset, whence);
    return (res != (off_t)-1) ? DRMP3_TRUE : DRMP3_FALSE;
}

static drmp3_bool32 fd_tell_cb(void* pUserData, drmp3_int64* pCursor) {
    FdReader* reader = (FdReader*)pUserData;
    off_t res = lseek(reader->fd, 0, SEEK_CUR);
    if (res == (off_t)-1) return DRMP3_FALSE;
    *pCursor = (drmp3_int64)res;
    return DRMP3_TRUE;
}

JNIEXPORT jlong JNICALL
Java_com_gxbriel_soundo_waveform_NativeWaveformDecoder_decodeMp3Fd(
    JNIEnv* env,
    jclass clazz,
    jint fd,
    jobject cancelled,
    jlong fallbackDurationMs,
    jfloatArray outPeaks,
    jdoubleArray outSumSq,
    jlongArray outSampleCounts
) {
    if (fd < 0 || !cancelled || !outPeaks || !outSumSq || !outSampleCounts) return -1L;
    if ((*env)->GetArrayLength(env, outPeaks) != CANONICAL_BUCKETS ||
        (*env)->GetArrayLength(env, outSumSq) != CANONICAL_BUCKETS ||
        (*env)->GetArrayLength(env, outSampleCounts) != CANONICAL_BUCKETS) {
        return -1L;
    }

    if (lseek(fd, 0, SEEK_SET) == (off_t)-1) {
        return -1L;
    }

    FdReader reader;
    reader.fd = fd;
    reader.size = 0;
    reader.env = env;
    reader.cancelled = cancelled;
    jclass flagClass = (*env)->GetObjectClass(env, cancelled);
    if (!flagClass) return -1L;
    reader.isCancelled = (*env)->GetMethodID(env, flagClass, "get", "()Z");
    (*env)->DeleteLocalRef(env, flagClass);
    if (!reader.isCancelled) return -1L;
    reader.deadlineMs = monotonic_ms() + 120000;
    if (decode_stopped(&reader)) return -1L;

    drmp3 mp3;
    if (!drmp3_init(&mp3, fd_read_cb, fd_seek_cb, fd_tell_cb, NULL, &reader, NULL)) {
        return -1L;
    }

    drmp3_uint32 sampleRate = mp3.sampleRate;
    drmp3_uint32 channels = mp3.channels;
    if (sampleRate == 0 || channels == 0 || channels > 8) {
        drmp3_uninit(&mp3);
        return -1L;
    }

    drmp3_uint64 totalPcmFrames = drmp3_get_pcm_frame_count(&mp3);
    if (totalPcmFrames == 0 && fallbackDurationMs > 0) {
        totalPcmFrames = (drmp3_uint64)((double)fallbackDurationMs * (double)sampleRate / 1000.0);
    }
    if (totalPcmFrames == 0) {
        drmp3_uninit(&mp3);
        return -1L;
    }

    // Rewind to frame 0 after get_pcm_frame_count
    drmp3_seek_to_pcm_frame(&mp3, 0);

    size_t pcmBufSamples = (size_t)DECODE_CHUNK_FRAMES * (size_t)channels;
    drmp3_int16* pcmBuf = (drmp3_int16*)malloc(pcmBufSamples * sizeof(drmp3_int16));
    if (!pcmBuf) {
        drmp3_uninit(&mp3);
        return -1L;
    }

    float peaks[CANONICAL_BUCKETS];
    double sumSq[CANONICAL_BUCKETS];
    int64_t sampleCounts[CANONICAL_BUCKETS];
    memset(peaks, 0, sizeof(peaks));
    memset(sumSq, 0, sizeof(sumSq));
    memset(sampleCounts, 0, sizeof(sampleCounts));

    const double inv32768Sq = 1.0 / (32768.0 * 32768.0);
    drmp3_uint64 frameCursor = 0;
    drmp3_uint64 validFrames = 0;

    while (frameCursor < totalPcmFrames && !decode_stopped(&reader)) {
        drmp3_uint64 framesRead = drmp3_read_pcm_frames_s16(&mp3, DECODE_CHUNK_FRAMES, pcmBuf);
        if (framesRead == 0) break;

        drmp3_uint64 f = 0;
        while (f < framesRead && frameCursor + f < totalPcmFrames) {
            drmp3_uint64 absFrame = frameCursor + f;
            int bucket = (int)((absFrame * CANONICAL_BUCKETS) / totalPcmFrames);
            if (bucket >= CANONICAL_BUCKETS) bucket = CANONICAL_BUCKETS - 1;

            drmp3_uint64 nextBucketStartFrame = (((drmp3_uint64)(bucket + 1) * totalPcmFrames) + CANONICAL_BUCKETS - 1) / CANONICAL_BUCKETS;
            drmp3_uint64 rangeEnd = framesRead;
            if (nextBucketStartFrame > frameCursor && nextBucketStartFrame - frameCursor < rangeEnd) {
                rangeEnd = nextBucketStartFrame - frameCursor;
            }
            if (frameCursor + rangeEnd > totalPcmFrames) {
                rangeEnd = totalPcmFrames - frameCursor;
            }
            if (rangeEnd <= f) rangeEnd = f + 1;

            int maxAbsInt = 0;
            int64_t sumSqInt = 0;
            size_t startIdx = (size_t)f * (size_t)channels;
            size_t endIdx = (size_t)rangeEnd * (size_t)channels;
            for (size_t idx = startIdx; idx < endIdx; idx++) {
                int s = (int)pcmBuf[idx];
                int a = s < 0 ? -s : s;
                if (a > maxAbsInt) maxAbsInt = a;
                sumSqInt += (int64_t)a * (int64_t)a;
            }

            float blockPeak = (float)maxAbsInt / 32768.0f;
            if (blockPeak > 1.0f) blockPeak = 1.0f;
            if (blockPeak > peaks[bucket]) peaks[bucket] = blockPeak;
            sumSq[bucket] += (double)sumSqInt * inv32768Sq;
            drmp3_uint64 countFrames = rangeEnd - f;
            sampleCounts[bucket] += (int64_t)(countFrames * channels);
            validFrames += countFrames;
            f = rangeEnd;
        }
        frameCursor += framesRead;
    }

    free(pcmBuf);
    drmp3_uninit(&mp3);

    /* A partial native decode must fall back to MediaCodec. Returning its
     * profile as complete would silently render a truncated waveform. */
    if (decode_stopped(&reader) || validFrames == 0 ||
        (double)validFrames < (double)totalPcmFrames * MIN_DECODE_COVERAGE) {
        return -1L;
    }

    (*env)->SetFloatArrayRegion(env, outPeaks, 0, CANONICAL_BUCKETS, peaks);
    (*env)->SetDoubleArrayRegion(env, outSumSq, 0, CANONICAL_BUCKETS, sumSq);
    (*env)->SetLongArrayRegion(env, outSampleCounts, 0, CANONICAL_BUCKETS, (const jlong*)sampleCounts);

    jlong actualDurationMs = (jlong)((double)totalPcmFrames * 1000.0 / (double)sampleRate);
    return actualDurationMs > 0 ? actualDurationMs : 1L;
}
