#include <jni.h>
#include <string>
#include "llama.h"

// ASSISTRAL — wrapper JNI mínimo sobre llama.cpp
// Modelo con mmap, contexto fijo, generación token por token.

static llama_model *g_model = nullptr;
static llama_context *g_ctx = nullptr;
static llama_batch g_batch;
static llama_sampler_chain *g_smpl = nullptr;

static std::vector<llama_token> g_prompt_tokens;
static size_t g_pos = 0;
static llama_token g_last = 0;
static bool g_done = true;

extern "C" {

JNIEXPORT jboolean JNICALL
Java_org_anubisblack_assistral_LlmEngine_loadModel(
        JNIEnv *env, jobject, jstring path, jint context_tokens, jint n_threads) {
    const char *cpath = env->GetStringUTFChars(path, nullptr);
    llama_model_params mp = llama_model_default_params();
    mp.use_mmap = true;
    mp.n_gpu_layers = 0;
    g_model = llama_model_load_from_file(cpath, mp);
    env->ReleaseStringUTFChars(path, cpath);
    if (!g_model) return JNI_FALSE;

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) context_tokens;
    cp.n_threads = (int) n_threads;
    cp.n_threads_batch = (int) n_threads;
    cp.flash_attn = false;
    g_ctx = llama_init_from_model(g_model, cp);
    if (!g_ctx) { llama_model_free(g_model); g_model = nullptr; return JNI_FALSE; }

    auto *params = llama_sampler_chain_default_params();
    g_smpl = llama_sampler_chain_init(params);
    llama_sampler_chain_add(g_smpl, llama_sampler_init_greedy());
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_org_anubisblack_assistral_LlmEngine_startCompletion(
        JNIEnv *env, jobject, jstring prompt) {
    if (!g_ctx) return;
    const char *cprompt = env->GetStringUTFChars(prompt, nullptr);
    const llama_vocab *vocab = llama_model_get_vocab(g_model);

    g_prompt_tokens.clear();
    int n = -llama_tokenize(vocab, cprompt, (int32_t) strlen(cprompt),
                            nullptr, 0, true, true);
    g_prompt_tokens.resize(n);
    llama_tokenize(vocab, cprompt, (int32_t) strlen(cprompt),
                   g_prompt_tokens.data(), n, true, true);
    env->ReleaseStringUTFChars(prompt, cprompt);

    g_pos = 0;
    g_done = false;
}

JNIEXPORT jstring JNICALL
Java_org_anubisblack_assistral_LlmEngine_nextToken(JNIEnv *env, jobject) {
    if (g_done || !g_ctx) return env->NewStringUTF("");

    if (g_pos < g_prompt_tokens.size()) {
        g_batch = llama_batch_get_one(&g_prompt_tokens[g_pos], 1);
        g_last = g_prompt_tokens[g_pos];
        g_pos++;
    } else {
        g_batch = llama_batch_get_one(&g_last, 1);
    }
    if (llama_decode(g_ctx, g_batch) != 0) { g_done = true; return env->NewStringUTF(""); }

    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    llama_token tok = llama_sampler_sample(g_smpl, g_ctx, -1);

    char buf[256];
    int n = llama_token_to_piece(vocab, tok, buf, sizeof(buf), 0, true);
    if (n <= 0 || llama_vocab_is_eog(vocab, tok) ||
        llama_memory_seq_pos_max(llama_get_memory(g_ctx), 0) >= llama_n_ctx(g_ctx) - 8) {
        g_done = true;
        return env->NewStringUTF("");
    }
    g_last = tok;
    return env->NewStringUTF(std::string(buf, (size_t) n).c_str());
}

JNIEXPORT void JNICALL
Java_org_anubisblack_assistral_LlmEngine_freeModel(JNIEnv *, jobject) {
    if (g_smpl) { llama_sampler_free(g_smpl); g_smpl = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

JNIEXPORT jboolean JNICALL
Java_org_anubisblack_assistral_LlmEngine_isLoaded(JNIEnv *, jobject) {
    return g_model && g_ctx ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
