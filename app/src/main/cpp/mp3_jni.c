#include <jni.h>
#include <stdlib.h>
#include <lame.h>

JNIEXPORT jlong JNICALL
Java_app_shizutalk_calls_Mp3Encoder_nativeOpen(JNIEnv *env, jclass cls, jint rate, jint channels, jint kbps) {
    lame_global_flags *g = lame_init();
    if (g == NULL) return 0;
    lame_set_in_samplerate(g, rate);
    lame_set_num_channels(g, channels);
    lame_set_mode(g, channels == 1 ? MONO : STEREO);
    lame_set_VBR(g, vbr_off);
    lame_set_brate(g, kbps);
    lame_set_quality(g, 7);
    lame_set_write_id3tag_automatic(g, 0);
    lame_set_bWriteVbrTag(g, 0);
    if (lame_init_params(g) < 0) {
        lame_close(g);
        return 0;
    }
    return (jlong) (intptr_t) g;
}

static jbyteArray bytes(JNIEnv *env, const unsigned char *data, int n) {
    jbyteArray result = (*env)->NewByteArray(env, n);
    if (result != NULL && n > 0) (*env)->SetByteArrayRegion(env, result, 0, n, (const jbyte *) data);
    return result;
}

JNIEXPORT jbyteArray JNICALL
Java_app_shizutalk_calls_Mp3Encoder_nativeEncode(JNIEnv *env, jclass cls, jlong handle, jshortArray pcm, jint frames, jint channels) {
    lame_global_flags *g = (lame_global_flags *) (intptr_t) handle;
    if (g == NULL || frames <= 0) return (*env)->NewByteArray(env, 0);
    int size = frames * 5 / 4 + 7200;
    unsigned char *out = malloc(size);
    if (out == NULL) return NULL;
    jshort *samples = (*env)->GetShortArrayElements(env, pcm, NULL);
    if (samples == NULL) {
        free(out);
        return NULL;
    }
    int n = channels == 2
        ? lame_encode_buffer_interleaved(g, samples, frames, out, size)
        : lame_encode_buffer(g, samples, samples, frames, out, size);
    (*env)->ReleaseShortArrayElements(env, pcm, samples, JNI_ABORT);
    jbyteArray result = n < 0 ? NULL : bytes(env, out, n);
    free(out);
    return result;
}

JNIEXPORT jbyteArray JNICALL
Java_app_shizutalk_calls_Mp3Encoder_nativeFlush(JNIEnv *env, jclass cls, jlong handle) {
    lame_global_flags *g = (lame_global_flags *) (intptr_t) handle;
    if (g == NULL) return (*env)->NewByteArray(env, 0);
    unsigned char out[7200];
    int n = lame_encode_flush(g, out, sizeof(out));
    return n < 0 ? NULL : bytes(env, out, n);
}

JNIEXPORT void JNICALL
Java_app_shizutalk_calls_Mp3Encoder_nativeClose(JNIEnv *env, jclass cls, jlong handle) {
    lame_global_flags *g = (lame_global_flags *) (intptr_t) handle;
    if (g != NULL) lame_close(g);
}
