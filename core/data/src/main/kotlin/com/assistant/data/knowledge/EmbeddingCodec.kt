package com.assistant.data.knowledge

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Encodes an L2-normalized embedding as a BLOB (ARCHITECTURE.md section 10: "stored as a BLOB on the chunk row"). */
object EmbeddingCodec {
    fun encode(vector: FloatArray): ByteArray {
        val buffer = ByteBuffer.allocate(vector.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        vector.forEach { buffer.putFloat(it) }
        return buffer.array()
    }

    fun decode(bytes: ByteArray): FloatArray {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val vector = FloatArray(bytes.size / 4)
        for (i in vector.indices) vector[i] = buffer.getFloat()
        return vector
    }
}
