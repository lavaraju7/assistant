#include <android/log.h>
#include <jni.h>
#include <string>
#include <vector>
#include <cmath>

#include "llama.h"
#include "common/common.h"

#define LOG_TAG "AssistantLlmJNI"
#define LOGi(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGe(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// Embedding-only native layer. The chat/generation path (Gemma 4 E2B et al.) moved to
// LiteRT-LM (M-TOOLCHAIN) — see LiteRtLmEngine.kt. llama.cpp is kept solely to host the
// bge-small-en-v1.5 embedding model used by the knowledge-library/retrieval feature, which
// has no LiteRT-LM equivalent.

static llama_model   * g_embed_model = nullptr;
static llama_context * g_embed_context = nullptr;
static common_batch    g_embed_batch;
static int32_t          g_embed_n_ctx = 512;

extern "C" {

JNIEXPORT void JNICALL
Java_com_assistant_engine_llm_LlamaEmbeddingNativeEngine_nativeInit(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring jnativeLibDir
) {
    const auto * nativeLibDir = env->GetStringUTFChars(jnativeLibDir, nullptr);
    LOGi("Initializing embedding backends from %s", nativeLibDir);
    ggml_backend_load_all_from_path(nativeLibDir);
    env->ReleaseStringUTFChars(jnativeLibDir, nativeLibDir);

    llama_backend_init();
}

JNIEXPORT jint JNICALL
Java_com_assistant_engine_llm_LlamaEmbeddingNativeEngine_nativeLoadModel(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring jmodelPath,
        jint nCtx
) {
    const auto * modelPath = env->GetStringUTFChars(jmodelPath, nullptr);
    LOGi("Loading embedding model from: %s (ctx: %d)", modelPath, nCtx);

    llama_model_params mparams = llama_model_default_params();
    g_embed_model = llama_model_load_from_file(modelPath, mparams);
    env->ReleaseStringUTFChars(jmodelPath, modelPath);

    if (!g_embed_model) {
        LOGe("Failed to load embedding model from %s", modelPath);
        return 1;
    }

    g_embed_n_ctx = nCtx > 0 ? nCtx : 512;
    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = g_embed_n_ctx;
    cparams.n_batch = g_embed_n_ctx;
    cparams.n_ubatch = g_embed_n_ctx;
    cparams.embeddings = true;
    cparams.pooling_type = LLAMA_POOLING_TYPE_MEAN;

    g_embed_context = llama_init_from_model(g_embed_model, cparams);
    if (!g_embed_context) {
        LOGe("Failed to initialize llama_context for embedding model");
        llama_model_free(g_embed_model);
        g_embed_model = nullptr;
        return 2;
    }

    g_embed_batch = common_batch(g_embed_context);
    LOGi("Embedding model and context loaded successfully! n_embd=%d", llama_model_n_embd(g_embed_model));
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_assistant_engine_llm_LlamaEmbeddingNativeEngine_nativeDimensions(
        JNIEnv * /*env*/,
        jobject /*thiz*/
) {
    return g_embed_model ? llama_model_n_embd(g_embed_model) : 0;
}

JNIEXPORT jfloatArray JNICALL
Java_com_assistant_engine_llm_LlamaEmbeddingNativeEngine_nativeEmbedText(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring jtext
) {
    if (!g_embed_context || !g_embed_model) return nullptr;

    llama_memory_clear(llama_get_memory(g_embed_context), false);

    const auto * textStr = env->GetStringUTFChars(jtext, nullptr);
    const auto tokens = common_tokenize(g_embed_context, textStr, true, true);
    env->ReleaseStringUTFChars(jtext, textStr);

    const int n_tokens = (int) tokens.size();
    if (n_tokens == 0 || n_tokens > g_embed_n_ctx) {
        LOGe("Embedding text token count %d out of range (max %d)", n_tokens, g_embed_n_ctx);
        return nullptr;
    }

    g_embed_batch.clear();
    for (int i = 0; i < n_tokens; i++) {
        g_embed_batch.add(tokens[i], i, 0, true);
    }

    if (llama_process(g_embed_context, LLAMA_PROCESS_TYPE_DECODE, g_embed_batch.get()) != 0) {
        LOGe("llama_decode failed while embedding text");
        return nullptr;
    }

    const float * embd = llama_get_embeddings_seq(g_embed_context, 0);
    if (!embd) {
        LOGe("No pooled embedding returned for sequence");
        return nullptr;
    }

    const int n_embd = llama_model_n_embd(g_embed_model);
    double norm = 0.0;
    for (int i = 0; i < n_embd; i++) norm += (double) embd[i] * embd[i];
    norm = norm > 0.0 ? std::sqrt(norm) : 1.0;

    std::vector<float> normalized(n_embd);
    for (int i = 0; i < n_embd; i++) normalized[i] = (float) (embd[i] / norm);

    jfloatArray result = env->NewFloatArray(n_embd);
    env->SetFloatArrayRegion(result, 0, n_embd, normalized.data());
    return result;
}

JNIEXPORT void JNICALL
Java_com_assistant_engine_llm_LlamaEmbeddingNativeEngine_nativeUnload(
        JNIEnv * /*env*/,
        jobject /*thiz*/
) {
    LOGi("Unloading embedding model and freeing resources");
    g_embed_batch = common_batch();

    if (g_embed_context) {
        llama_free(g_embed_context);
        g_embed_context = nullptr;
    }
    if (g_embed_model) {
        llama_model_free(g_embed_model);
        g_embed_model = nullptr;
    }
}

} // extern "C"
