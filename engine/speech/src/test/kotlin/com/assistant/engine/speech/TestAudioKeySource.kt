package com.assistant.engine.speech

import com.assistant.engine.speech.audio.AudioKeySource
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** An in-memory recording key for JVM tests (AndroidKeyStore does not exist there). */
class TestAudioKeySource : AudioKeySource {
    private var key: SecretKey? = null

    @Synchronized
    override fun getOrCreateKey(): SecretKey = key ?: KeyGenerator.getInstance("AES")
        .apply { init(256) }.generateKey().also { key = it }

    @Synchronized
    override fun deleteKey() {
        key = null
    }
}
