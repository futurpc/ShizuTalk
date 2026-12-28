#include <jni.h>
#include <atomic>
#include <chrono>
#include <cmath>
#include <mutex>
#include <string>
#include <vector>
#include <android/log.h>
#include "ggml-backend.h"
#include "llama.h"

#pragma clang diagnostic ignored "-Wdeprecated-declarations"

#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "ShizuTalkLlm", __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "ShizuTalkLlm", __VA_ARGS__)

namespace {

struct Engine {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    const llama_vocab *vocab = nullptr;
    int nCtx = 0;
    int nBatch = 512;
    std::atomic<bool> cancel{false};
};

std::string utf8(JNIEnv *env, jstring s) {
    const jclass cls = env->FindClass("java/lang/String");
    const jmethodID getBytes = env->GetMethodID(cls, "getBytes", "(Ljava/lang/String;)[B");
    auto bytes = (jbyteArray) env->CallObjectMethod(s, getBytes, env->NewStringUTF("UTF-8"));
    const jsize n = env->GetArrayLength(bytes);
    std::string out(n, '\0');
    env->GetByteArrayRegion(bytes, 0, n, reinterpret_cast<jbyte *>(out.data()));
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(cls);
    return out;
}

std::mutex cpuLock;
std::string cpu;

double since(std::chrono::steady_clock::time_point t) {
    return std::chrono::duration<double>(std::chrono::steady_clock::now() - t).count();
}

std::vector<llama_token> tokenize(const llama_vocab *vocab, const std::string &text, bool addSpecial) {
    const int n = -llama_tokenize(vocab, text.data(), (int32_t) text.size(), nullptr, 0, addSpecial, true);
    std::vector<llama_token> tokens(n > 0 ? n : 0);
    if (n > 0) llama_tokenize(vocab, text.data(), (int32_t) text.size(), tokens.data(), n, addSpecial, true);
    return tokens;
}

void release(Engine *e) {
    if (!e) return;
    llama_free(e->ctx);
    llama_model_free(e->model);
    delete e;
}

bool stopped(void *engine) {
    return static_cast<Engine *>(engine)->cancel;
}

}

extern "C" JNIEXPORT jstring JNICALL
Java_app_shizutalk_summary_LocalLlm_nativeInit(JNIEnv *env, jobject, jstring forced) {
    std::lock_guard<std::mutex> lock(cpuLock);
    if (cpu.empty()) {
        std::vector<std::string> order = {"android_armv8.6_1", "android_armv8.2_2", "android_armv8.0_1"};
        if (forced) order.insert(order.begin(), utf8(env, forced));
        for (const auto &name : order) {
            if (!name.empty() && ggml_backend_load(("libggml-cpu-" + name + ".so").c_str())) {
                cpu = name;
                break;
            }
        }
        LOGI("cpu backend %s", cpu.empty() ? "none" : cpu.c_str());
    }
    return env->NewStringUTF(cpu.c_str());
}

extern "C" JNIEXPORT jlong JNICALL
Java_app_shizutalk_summary_LocalLlm_nativeLoad(JNIEnv *env, jobject, jstring path, jint nCtx, jint nThreads) {
    llama_backend_init();
    const std::string file = utf8(env, path);
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    llama_model *model = llama_model_load_from_file(file.c_str(), mp);
    if (!model) return 0;
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = nCtx;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_threads = nThreads;
    cp.n_threads_batch = nThreads;
    llama_context *ctx = llama_init_from_model(model, cp);
    if (!ctx) {
        llama_model_free(model);
        return 0;
    }
    auto *e = new Engine();
    e->model = model;
    e->ctx = ctx;
    e->vocab = llama_model_get_vocab(model);
    e->nCtx = nCtx;
    return reinterpret_cast<jlong>(e);
}

extern "C" JNIEXPORT jint JNICALL
Java_app_shizutalk_summary_LocalLlm_nativeCount(JNIEnv *env, jobject, jlong handle, jstring text) {
    auto *e = reinterpret_cast<Engine *>(handle);
    return (jint) tokenize(e->vocab, utf8(env, text), false).size();
}

extern "C" JNIEXPORT void JNICALL
Java_app_shizutalk_summary_LocalLlm_nativeCancel(JNIEnv *, jobject, jlong handle) {
    reinterpret_cast<Engine *>(handle)->cancel = true;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_shizutalk_summary_LocalLlm_nativeGenerate(JNIEnv *env, jobject, jlong handle, jstring prompt, jint maxTokens) {
    auto *e = reinterpret_cast<Engine *>(handle);
    e->cancel = false;
    llama_memory_clear(llama_get_memory(e->ctx), true);
    std::vector<llama_token> tokens = tokenize(e->vocab, utf8(env, prompt), true);
    if (tokens.empty() || (int) tokens.size() + maxTokens > e->nCtx) {
        LOGW("prompt of %d tokens does not fit", (int) tokens.size());
        return nullptr;
    }
    const auto started = std::chrono::steady_clock::now();
    for (size_t i = 0; i < tokens.size(); i += e->nBatch) {
        if (e->cancel) return nullptr;
        const int n = (int) std::min(tokens.size() - i, (size_t) e->nBatch);
        if (llama_decode(e->ctx, llama_batch_get_one(tokens.data() + i, n)) != 0) {
            LOGW("decode failed at %d", (int) i);
            return nullptr;
        }
    }
    const double read = since(started);
    const auto writing = std::chrono::steady_clock::now();
    int written = 0;
    llama_sampler *sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_penalties(llama_vocab_n_tokens(e->vocab), 64, 1.1f, 0.0f, 0.0f));
    llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
    std::string out;
    char piece[256];
    for (int i = 0; i < maxTokens && !e->cancel; i++) {
        llama_token token = llama_sampler_sample(sampler, e->ctx, -1);
        if (llama_vocab_is_eog(e->vocab, token)) break;
        const int n = llama_token_to_piece(e->vocab, token, piece, sizeof(piece), 0, false);
        if (n > 0) out.append(piece, n);
        written++;
        if (llama_decode(e->ctx, llama_batch_get_one(&token, 1)) != 0) break;
    }
    llama_sampler_free(sampler);
    const double wrote = since(writing);
    LOGI("cpu %s: prompt %d tokens in %.2f s (%.1f t/s), output %d tokens in %.2f s (%.1f t/s)", cpu.c_str(), (int) tokens.size(), read,
         tokens.size() / read, written, wrote, written > 0 ? written / wrote : 0.0);
    if (e->cancel) return nullptr;
    jbyteArray result = env->NewByteArray((jsize) out.size());
    env->SetByteArrayRegion(result, 0, (jsize) out.size(), reinterpret_cast<const jbyte *>(out.data()));
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_app_shizutalk_summary_LocalLlm_nativeFree(JNIEnv *, jobject, jlong handle) {
    release(reinterpret_cast<Engine *>(handle));
}

extern "C" JNIEXPORT jlong JNICALL
Java_app_shizutalk_search_Embedder_nativeOpen(JNIEnv *env, jobject, jstring path, jint nCtx) {
    llama_backend_init();
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    llama_model *model = llama_model_load_from_file(utf8(env, path).c_str(), mp);
    if (!model) return 0;
    auto *e = new Engine();
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = nCtx;
    cp.n_batch = nCtx;
    cp.n_ubatch = nCtx;
    cp.embeddings = true;
    cp.abort_callback = stopped;
    cp.abort_callback_data = e;
    llama_context *ctx = llama_init_from_model(model, cp);
    if (!ctx) {
        llama_model_free(model);
        delete e;
        return 0;
    }
    e->model = model;
    e->ctx = ctx;
    e->vocab = llama_model_get_vocab(model);
    e->nCtx = nCtx;
    return reinterpret_cast<jlong>(e);
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_app_shizutalk_search_Embedder_nativeEmbed(JNIEnv *env, jobject, jlong handle, jstring text, jint nThreads) {
    auto *e = reinterpret_cast<Engine *>(handle);
    e->cancel = false;
    std::vector<llama_token> tokens = tokenize(e->vocab, utf8(env, text), true);
    if (tokens.empty()) return env->NewFloatArray(0);
    if ((int) tokens.size() > e->nCtx) {
        const llama_token last = tokens.back();
        tokens.resize(e->nCtx);
        tokens.back() = last;
    }
    const int n = (int) tokens.size();
    llama_set_n_threads(e->ctx, nThreads, nThreads);
    if (llama_memory_t memory = llama_get_memory(e->ctx)) llama_memory_clear(memory, true);
    llama_batch batch = llama_batch_init(n, 0, 1);
    for (int i = 0; i < n; i++) {
        batch.token[i] = tokens[i];
        batch.pos[i] = i;
        batch.n_seq_id[i] = 1;
        batch.seq_id[i][0] = 0;
        batch.logits[i] = 1;
    }
    batch.n_tokens = n;
    const bool encoder = llama_model_has_encoder(e->model) && !llama_model_has_decoder(e->model);
    const int status = encoder ? llama_encode(e->ctx, batch) : llama_decode(e->ctx, batch);
    llama_batch_free(batch);
    if (e->cancel) return nullptr;
    const float *vector = status == 0 ? llama_get_embeddings_seq(e->ctx, 0) : nullptr;
    if (!vector) {
        LOGW("embedding %d tokens failed: %d", n, status);
        return env->NewFloatArray(0);
    }
    const int dim = llama_model_n_embd_out(e->model);
    double sum = 0;
    for (int i = 0; i < dim; i++) sum += (double) vector[i] * vector[i];
    if (!(sum > 0)) return env->NewFloatArray(0);
    const double norm = std::sqrt(sum);
    std::vector<float> out(dim);
    for (int i = 0; i < dim; i++) out[i] = (float) (vector[i] / norm);
    jfloatArray result = env->NewFloatArray(dim);
    env->SetFloatArrayRegion(result, 0, dim, out.data());
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_app_shizutalk_search_Embedder_nativeCancel(JNIEnv *, jobject, jlong handle) {
    reinterpret_cast<Engine *>(handle)->cancel = true;
}

extern "C" JNIEXPORT void JNICALL
Java_app_shizutalk_search_Embedder_nativeClose(JNIEnv *, jobject, jlong handle) {
    release(reinterpret_cast<Engine *>(handle));
}
