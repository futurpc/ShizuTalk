#define _GNU_SOURCE
#include <jni.h>
#include <limits.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <zlib.h>
#include <android/log.h>
#include "tinyasr.h"
#include "tinylid.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "ShizuTalkSpeech", __VA_ARGS__)

static __thread cpu_set_t saved;
static __thread int pinned;

static void throw_io(JNIEnv *env, const char *msg) {
    jclass c = (*env)->FindClass(env, "java/io/IOException");
    if (c != NULL) (*env)->ThrowNew(env, c, msg);
}

static uint8_t *inflate_file(const char *path, size_t *len) {
    gzFile g = gzopen(path, "rb");
    if (g == NULL) return NULL;
    gzbuffer(g, 1 << 20);
    size_t cap = 1 << 24, n = 0;
    uint8_t *buf = malloc(cap);
    while (buf != NULL) {
        if (n == cap) {
            uint8_t *grown = realloc(buf, cap * 2);
            if (grown == NULL) {
                free(buf);
                buf = NULL;
                break;
            }
            buf = grown;
            cap *= 2;
        }
        size_t want = cap - n;
        int r = gzread(g, buf + n, want > INT_MAX ? INT_MAX : (unsigned) want);
        if (r < 0) {
            free(buf);
            buf = NULL;
            break;
        }
        if (r == 0) break;
        n += (size_t) r;
    }
    int err = Z_OK;
    gzerror(g, &err);
    gzclose(g);
    if (buf != NULL && err != Z_OK && err != Z_STREAM_END) {
        free(buf);
        buf = NULL;
    }
    *len = n;
    return buf;
}

static int big_cores(cpu_set_t *set) {
    int cap[CPU_SETSIZE], n = 0, max = 0, big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    CPU_ZERO(set);
    for (int i = 0; i < n; i++) {
        if (max > 0 && cap[i] * 10 >= max * 9) {
            CPU_SET(i, set);
            big++;
        }
    }
    return big;
}

JNIEXPORT jint JNICALL Java_app_shizutalk_transcription_TinyAsr_pin(JNIEnv *env, jclass cls) {
    cpu_set_t set;
    int big = big_cores(&set);
    if (big > 0 && !pinned && sched_getaffinity(0, sizeof saved, &saved) == 0) {
        if (sched_setaffinity(0, sizeof set, &set) == 0) pinned = 1;
    }
    return big;
}

JNIEXPORT void JNICALL Java_app_shizutalk_transcription_TinyAsr_unpin(JNIEnv *env, jclass cls) {
    if (pinned) sched_setaffinity(0, sizeof saved, &saved);
    pinned = 0;
}

JNIEXPORT jlong JNICALL Java_app_shizutalk_transcription_TinyAsr_load(JNIEnv *env, jclass cls, jstring asrPath, jstring vadPath,
                                                                     jint threads) {
    const char *ap = (*env)->GetStringUTFChars(env, asrPath, NULL);
    if (ap == NULL) return 0;
    const char *vp = (*env)->GetStringUTFChars(env, vadPath, NULL);
    if (vp == NULL) {
        (*env)->ReleaseStringUTFChars(env, asrPath, ap);
        return 0;
    }
    size_t an = 0, vn = 0;
    uint8_t *asr = inflate_file(ap, &an);
    uint8_t *vad = asr == NULL ? NULL : inflate_file(vp, &vn);
    (*env)->ReleaseStringUTFChars(env, asrPath, ap);
    (*env)->ReleaseStringUTFChars(env, vadPath, vp);
    if (asr == NULL || vad == NULL) {
        free(asr);
        free(vad);
        throw_io(env, "Cannot read the speech model");
        return 0;
    }
    char err[256] = {0};
    tinyasr_models *m = tinyasr_load(asr, an, vad, vn, err, sizeof err);
    free(asr);
    free(vad);
    if (m == NULL) {
        throw_io(env, err[0] ? err : "Cannot load the speech model");
        return 0;
    }
    tinyasr_set_threads(m, (uint32_t) (threads > 0 ? threads : 1));
    LOGI("tinyasr v%u loaded, %u ms chunks, %d threads", tinyasr_version(), tinyasr_chunk_ms(m), threads);
    return (jlong) (intptr_t) m;
}

JNIEXPORT void JNICALL Java_app_shizutalk_transcription_TinyAsr_free(JNIEnv *env, jclass cls, jlong m) {
    tinyasr_free((tinyasr_models *) (intptr_t) m);
}

JNIEXPORT jlong JNICALL Java_app_shizutalk_transcription_TinyAsr_fileNew(JNIEnv *env, jclass cls, jlong m, jstring language,
                                                                        jint beam, jbyteArray names) {
    const char *l = (*env)->GetStringUTFChars(env, language, NULL);
    if (l == NULL) return 0;
    char err[512] = {0};
    tinyasr_file *f = tinyasr_file_new((const tinyasr_models *) (intptr_t) m, l, (uint32_t) beam, err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, language, l);
    if (f == NULL) {
        throw_io(env, err[0] ? err : "Cannot start the speech model");
        return 0;
    }
    jsize n = names == NULL ? 0 : (*env)->GetArrayLength(env, names);
    if (n > 0) {
        char *title = calloc((size_t) n + 1, 1);
        if (title != NULL) {
            (*env)->GetByteArrayRegion(env, names, 0, n, (jbyte *) title);
            tinyasr_file_set_context(f, title, NULL, NULL, 0);
            free(title);
        }
    }
    return (jlong) (intptr_t) f;
}

JNIEXPORT void JNICALL Java_app_shizutalk_transcription_TinyAsr_filePush(JNIEnv *env, jclass cls, jlong f, jfloatArray pcm, jint n) {
    if (n <= 0 || n > (*env)->GetArrayLength(env, pcm)) return;
    jfloat *x = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (x == NULL) return;
    tinyasr_file_push((tinyasr_file *) (intptr_t) f, x, (size_t) n);
    (*env)->ReleaseFloatArrayElements(env, pcm, x, JNI_ABORT);
}

JNIEXPORT void JNICALL Java_app_shizutalk_transcription_TinyAsr_fileFinish(JNIEnv *env, jclass cls, jlong f) {
    tinyasr_file_finish((tinyasr_file *) (intptr_t) f);
}

JNIEXPORT jbyteArray JNICALL Java_app_shizutalk_transcription_TinyAsr_fileNext(JNIEnv *env, jclass cls, jlong f) {
    const char *json = tinyasr_file_next((tinyasr_file *) (intptr_t) f);
    if (json == NULL) return NULL;
    jsize len = (jsize) strlen(json);
    jbyteArray out = (*env)->NewByteArray(env, len);
    if (out != NULL) (*env)->SetByteArrayRegion(env, out, 0, len, (const jbyte *) json);
    return out;
}

JNIEXPORT void JNICALL Java_app_shizutalk_transcription_TinyAsr_fileFree(JNIEnv *env, jclass cls, jlong f) {
    tinyasr_file_free((tinyasr_file *) (intptr_t) f);
}

JNIEXPORT jlong JNICALL Java_app_shizutalk_transcription_TinyAsr_lidNew(JNIEnv *env, jclass cls, jbyteArray model, jstring vadPath,
                                                                       jint threads) {
    const char *vp = (*env)->GetStringUTFChars(env, vadPath, NULL);
    if (vp == NULL) return 0;
    size_t vn = 0;
    uint8_t *vad = inflate_file(vp, &vn);
    (*env)->ReleaseStringUTFChars(env, vadPath, vp);
    if (vad == NULL) {
        throw_io(env, "Cannot read the voice detector");
        return 0;
    }
    jsize n = (*env)->GetArrayLength(env, model);
    jbyte *bytes = (*env)->GetByteArrayElements(env, model, NULL);
    TinylidModel *m = bytes == NULL ? NULL : tinylid_load((const uint8_t *) bytes, (size_t) n);
    if (bytes != NULL) (*env)->ReleaseByteArrayElements(env, model, bytes, JNI_ABORT);
    if (m != NULL && tinylid_set_vad(m, vad, vn) != 0) {
        tinylid_free(m);
        m = NULL;
    }
    free(vad);
    if (m == NULL) {
        if (!(*env)->ExceptionCheck(env)) throw_io(env, "Cannot load the language detector");
        return 0;
    }
    tinylid_set_threads(m, (uint32_t) (threads > 0 ? threads : 1));
    return (jlong) (intptr_t) m;
}

JNIEXPORT jstring JNICALL Java_app_shizutalk_transcription_TinyAsr_lidDetect(JNIEnv *env, jclass cls, jlong m, jfloatArray pcm, jint n,
                                                                           jstring candidates, jfloatArray sure) {
    if (n <= 0 || n > (*env)->GetArrayLength(env, pcm) || (*env)->GetArrayLength(env, sure) < 1) return NULL;
    const char *c = (*env)->GetStringUTFChars(env, candidates, NULL);
    if (c == NULL) return NULL;
    jfloat *x = (*env)->GetFloatArrayElements(env, pcm, NULL);
    char lang[32] = {0};
    jfloat p = 0;
    int found = x != NULL && tinylid_detect((const TinylidModel *) (intptr_t) m, x, (size_t) n, c, lang, sizeof lang, &p) == 1;
    if (x != NULL) (*env)->ReleaseFloatArrayElements(env, pcm, x, JNI_ABORT);
    (*env)->ReleaseStringUTFChars(env, candidates, c);
    if (!found) return NULL;
    (*env)->SetFloatArrayRegion(env, sure, 0, 1, &p);
    return (*env)->NewStringUTF(env, lang);
}

JNIEXPORT void JNICALL Java_app_shizutalk_transcription_TinyAsr_lidFree(JNIEnv *env, jclass cls, jlong m) {
    tinylid_free((TinylidModel *) (intptr_t) m);
}
