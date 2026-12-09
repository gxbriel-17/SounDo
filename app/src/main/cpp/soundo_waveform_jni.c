#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <math.h>
#include <errno.h>
#include <limits.h>
#include <sys/stat.h>
#include <android/log.h>

#define DR_MP3_IMPLEMENTATION
#define DR_MP3_NO_STDIO
#include "third_party/dr_mp3.h"

#define LOG_TAG "SoundoWaveformNative"
#define CANONICAL_BUCKETS 1024
#define DECODE_CHUNK_FRAMES 4096

typedef struct {
    int fd;
    int64_t size;
    JNIEnv* env;
    jobject shouldStop;
    jmethodID stopMethod;
    int aborted;
} FdReader;

/* Called only on the owning JNI thread. Abort also during the headerless count pass. */
static int reader_stopped(FdReader* reader) {
    if (reader->aborted) return 1;
    jboolean stop = (*reader->env)->CallBooleanMethod(reader->env, reader->shouldStop, reader->stopMethod);
    if ((*reader->env)->ExceptionCheck(reader->env) || stop == JNI_TRUE) reader->aborted = 1;
    return reader->aborted;
}

static size_t fd_read_cb(void* pUserData, void* pBufferOut, size_t bytesToRead) {
    FdReader* reader = (FdReader*)pUserData;
    if (reader_stopped(reader)) return 0;
    off_t pos = lseek(reader->fd, 0, SEEK_CUR);
    if (pos < 0 || (int64_t)pos > reader->size) { reader->aborted = 1; return 0; }
    int64_t remaining = reader->size - (int64_t)pos;
    if ((uint64_t)bytesToRead > (uint64_t)remaining) bytesToRead = (size_t)remaining;
    uint8_t* dst = (uint8_t*)pBufferOut;
    size_t total = 0;
    while (total < bytesToRead) {
        ssize_t n = read(reader->fd, dst + total, bytesToRead - total);
        if (n < 0 && errno == EINTR) { if (reader_stopped(reader)) break; continue; }
        if (n <= 0) { reader->aborted = 1; break; }
        total += (size_t)n;
    }
    return total;
}

static drmp3_bool32 fd_seek_cb(void* pUserData, int offset, drmp3_seek_origin origin) {
    FdReader* reader = (FdReader*)pUserData;
    if (reader_stopped(reader)) return DRMP3_FALSE;
    int64_t base = 0;
    if (origin == DRMP3_SEEK_CUR) {
        off_t pos = lseek(reader->fd, 0, SEEK_CUR);
        if (pos < 0) return DRMP3_FALSE;
        base = (int64_t)pos;
    } else if (origin == DRMP3_SEEK_END) base = reader->size;
    int64_t target = base + (int64_t)offset;
    if (target < 0 || target > reader->size) return DRMP3_FALSE;
    return lseek(reader->fd, (off_t)target, SEEK_SET) == (off_t)target ? DRMP3_TRUE : DRMP3_FALSE;
}

static drmp3_bool32 fd_tell_cb(void* pUserData, drmp3_int64* pCursor) {
    FdReader* reader = (FdReader*)pUserData;
    if (reader_stopped(reader)) return DRMP3_FALSE;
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
    jlong fallbackDurationMs,
    jobject shouldStop,
    jfloatArray outPeaks,
    jdoubleArray outSumSq,
    jlongArray outSampleCounts
) {
    if (fd < 0 || !shouldStop || !outPeaks || !outSumSq || !outSampleCounts) return -1L;
    if ((*env)->GetArrayLength(env, outPeaks) != CANONICAL_BUCKETS ||
        (*env)->GetArrayLength(env, outSumSq) != CANONICAL_BUCKETS ||
        (*env)->GetArrayLength(env, outSampleCounts) != CANONICAL_BUCKETS) {
        return -1L;
    }

    if (lseek(fd, 0, SEEK_SET) == (off_t)-1) {
        return -1L;
    }

    struct stat st;
    /* Reject pipes, special files and offsets outside dr_mp3's int seek contract. */
    if (fstat(fd, &st) != 0 || !S_ISREG(st.st_mode) || st.st_size <= 0 || st.st_size > INT_MAX) return -1L;
    jclass supplierClass = (*env)->FindClass(env, "java/util/function/BooleanSupplier");
    if (!supplierClass) return -1L;
    jmethodID stopMethod = (*env)->GetMethodID(env, supplierClass, "getAsBoolean", "()Z");
    if (!stopMethod) return -1L;
    FdReader reader = {fd, (int64_t)st.st_size, env, shouldStop, stopMethod, 0};
    if (reader_stopped(&reader)) return -1L;

    drmp3 mp3;
    if (!drmp3_init(&mp3, fd_read_cb, fd_seek_cb, fd_tell_cb, NULL, &reader, NULL)) {
        return -1L;
    }

    drmp3_uint32 sampleRate = mp3.sampleRate;
    drmp3_uint32 channels = mp3.channels;
    if (sampleRate == 0 || sampleRate > 48000 || channels == 0 || channels > 2 || reader_stopped(&reader)) {
        drmp3_uninit(&mp3);
        return -1L;
    }

    drmp3_uint64 totalPcmFrames = drmp3_get_pcm_frame_count(&mp3);
    /* A guessed duration is not a valid exact peak profile. The count API can scan the whole stream. */
    if (reader_stopped(&reader) || totalPcmFrames == 0 || totalPcmFrames > (drmp3_uint64)sampleRate * 10800u) {
        drmp3_uninit(&mp3);
        return -1L;
    }

    // Rewind to frame 0 after get_pcm_frame_count
    if (!drmp3_seek_to_pcm_frame(&mp3, 0) || reader_stopped(&reader)) {
        drmp3_uninit(&mp3);
        return -1L;
    }
    const jlong actualDurationMs = (jlong)(totalPcmFrames * 1000u / sampleRate);
    if (fallbackDurationMs <= 0 || actualDurationMs <= 0 ||
        llabs(actualDurationMs - fallbackDurationMs) > 250L) {
        drmp3_uninit(&mp3);
        return -1L;
    }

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

    while (frameCursor < totalPcmFrames && !reader_stopped(&reader)) {
        drmp3_uint64 framesRead = drmp3_read_pcm_frames_s16(&mp3, DECODE_CHUNK_FRAMES, pcmBuf);
        if (framesRead == 0) break;
        if (framesRead > totalPcmFrames - frameCursor) { reader.aborted = 1; break; }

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

    /* Reject premature EOS, callback failure and inconsistent advertised counts. */
    int complete = !reader_stopped(&reader) && frameCursor == totalPcmFrames && validFrames == totalPcmFrames;
    if (complete && drmp3_read_pcm_frames_s16(&mp3, 1, pcmBuf) != 0) complete = 0;
    if (reader_stopped(&reader)) complete = 0;
    free(pcmBuf);
    drmp3_uninit(&mp3);

    if (!complete) {
        return -1L;
    }

    (*env)->SetFloatArrayRegion(env, outPeaks, 0, CANONICAL_BUCKETS, peaks);
    (*env)->SetDoubleArrayRegion(env, outSumSq, 0, CANONICAL_BUCKETS, sumSq);
    (*env)->SetLongArrayRegion(env, outSampleCounts, 0, CANONICAL_BUCKETS, (const jlong*)sampleCounts);

    return actualDurationMs;
}
