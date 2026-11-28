#include <jni.h>
#include <android/log.h>

#define LOG_TAG "AssistantLlmStub"
#define LOGw(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

extern "C" {

JNIEXPORT void JNICALL
Java_com_assistant_engine_llm_LlamaNativeEngine_nativeInit(JNIEnv *, jobject, jstring) {
    LOGw("llama.cpp is not supported on this ABI (stub implementation)");
}

JNIEXPORT jint JNICALL
Java_com_assistant_engine_llm_LlamaNativeEngine_nativeLoadModel(JNIEnv *, jobject, jstring, jint, jint, jint) {
    LOGw("llama.cpp model load requested on stub ABI");
    return -1;
}

JNIEXPORT jstring JNICALL
Java_com_assistant_engine_llm_LlamaNativeEngine_nativeApplyChatTemplate(JNIEnv *, jobject, jobjectArray, jobjectArray, jboolean) {
    return nullptr;
}

JNIEXPORT void JNICALL
Java_com_assistant_engine_llm_LlamaNativeEngine_nativeInitSampler(JNIEnv *, jobject, jfloat, jfloat, jint, jfloat, jlong, jstring) {
}

JNIEXPORT jint JNICALL
Java_com_assistant_engine_llm_LlamaNativeEngine_nativeProcessPrompt(JNIEnv *, jobject, jstring) {
    return -1;
}

JNIEXPORT jstring JNICALL
Java_com_assistant_engine_llm_LlamaNativeEngine_nativeGenerateNextToken(JNIEnv *, jobject) {
    return nullptr;
}

JNIEXPORT void JNICALL
Java_com_assistant_engine_llm_LlamaNativeEngine_nativeCancel(JNIEnv *, jobject) {
}

JNIEXPORT void JNICALL
Java_com_assistant_engine_llm_LlamaNativeEngine_nativeUnload(JNIEnv *, jobject) {
}

JNIEXPORT void JNICALL
Java_com_assistant_engine_llm_LlamaNativeEngine_nativeShutdown(JNIEnv *, jobject) {
}

JNIEXPORT void JNICALL
Java_com_assistant_engine_llm_LlamaEmbeddingNativeEngine_nativeInit(JNIEnv *, jobject, jstring) {
    LOGw("llama.cpp embedding engine is not supported on this ABI (stub implementation)");
}

JNIEXPORT jint JNICALL
Java_com_assistant_engine_llm_LlamaEmbeddingNativeEngine_nativeLoadModel(JNIEnv *, jobject, jstring, jint) {
    LOGw("llama.cpp embedding model load requested on stub ABI");
    return -1;
}

JNIEXPORT jint JNICALL
Java_com_assistant_engine_llm_LlamaEmbeddingNativeEngine_nativeDimensions(JNIEnv *, jobject) {
    return 0;
}

JNIEXPORT jfloatArray JNICALL
Java_com_assistant_engine_llm_LlamaEmbeddingNativeEngine_nativeEmbedText(JNIEnv *, jobject, jstring) {
    return nullptr;
}

JNIEXPORT void JNICALL
Java_com_assistant_engine_llm_LlamaEmbeddingNativeEngine_nativeUnload(JNIEnv *, jobject) {
}

} // extern "C"
