package com.assistant.engine.llm

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LlamaEmbeddingNativeEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        init {
            System.loadLibrary("assistant_llm")
        }
    }

    private var initialized = false

    @Synchronized
    fun ensureInitialized() {
        if (!initialized) {
            val nativeLibDir = context.applicationInfo.nativeLibraryDir
            nativeInit(nativeLibDir)
            initialized = true
        }
    }

    external fun nativeInit(nativeLibDir: String)
    external fun nativeLoadModel(modelPath: String, nCtx: Int): Int
    external fun nativeDimensions(): Int
    external fun nativeEmbedText(text: String): FloatArray?
    external fun nativeUnload()
}
