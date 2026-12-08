package com.assistant.engine.speech.audio

import android.media.MediaDataSource

/**
 * Serves a decrypted WAV image to [android.media.MediaPlayer] from memory, so playback never
 * leaves a plaintext copy of a recording in the cache folder (PRAGMA_FINDINGS O13).
 */
internal class InMemoryMediaDataSource(private val bytes: ByteArray) : MediaDataSource() {

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= bytes.size) return END_OF_STREAM
        val count = minOf(size.toLong(), bytes.size - position).toInt()
        System.arraycopy(bytes, position.toInt(), buffer, offset, count)
        return count
    }

    override fun getSize(): Long = bytes.size.toLong()

    override fun close() = Unit

    private companion object {
        const val END_OF_STREAM = -1
    }
}
