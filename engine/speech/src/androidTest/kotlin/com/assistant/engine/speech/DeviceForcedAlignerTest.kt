package com.assistant.engine.speech

import com.assistant.domain.common.AppDispatchers
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.TranscriptAligner
import com.assistant.engine.speech.align.SherpaForcedAligner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * P2.2 Task 4 on a real device: the native forced aligner with the catalog's MFA English model.
 *
 * Needs the extracted `english-mfa-v3.1.0` folder pushed to [MODEL_DIR] (it includes `en.wav`,
 * 24 kHz, whose transcript is [TEXT]). Skipped when the folder is absent.
 */
@RunWith(AndroidJUnit4::class)
class DeviceForcedAlignerTest {

    private companion object {
        const val MODEL_DIR = "/data/local/tmp/sherpa/models/english-mfa-v3.1.0"
        const val TEXT = "ask not what your country can do for you, ask what you can do for your country."
        const val TAG = "DeviceForcedAligner"
    }

    private fun model() = InstalledModel(
        id = "sherpa-onnx-fa-english-mfa-v3.1.0", role = ModelRole.ASR_ALIGNER, runtime = "sherpa-onnx-fa",
        displayName = "English Speech Timing (MFA)", fileName = "english-mfa-v3.1.0", path = MODEL_DIR,
        sizeBytes = 0L, sha256 = "", status = ModelStatus.INSTALLED, license = "CC-BY-4.0"
    )

    /** Reads a 16-bit mono PCM WAV and resamples it linearly to 16 kHz, as the app records. */
    private fun read16k(file: File): ShortArray {
        RandomAccessFile(file, "r").use { raf ->
            val bytes = ByteArray(raf.length().toInt()).also { raf.readFully(it) }
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val rate = buf.getInt(24)
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4)
                val size = buf.getInt(pos + 4)
                if (id == "data") {
                    val n = size / 2
                    val src = ShortArray(n) { buf.getShort(pos + 8 + it * 2) }
                    val outN = (n.toLong() * 16000 / rate).toInt()
                    return ShortArray(outN) { i ->
                        val x = i.toDouble() * rate / 16000
                        val a = x.toInt().coerceAtMost(n - 1)
                        val b = (a + 1).coerceAtMost(n - 1)
                        (src[a] + (src[b] - src[a]) * (x - a)).toInt().toShort()
                    }
                }
                pos += 8 + size
            }
        }
        error("No data chunk in $file")
    }

    @Test
    fun alignsTheModelsOwnTestRecordingWordByWord() = runBlocking {
        val wav = File(MODEL_DIR, "en.wav")
        assumeTrue("Push english-mfa-v3.1.0 to $MODEL_DIR to run this test", wav.isFile)

        val aligner = SherpaForcedAligner(dispatchers = AppDispatchers.platform())
        val loadStart = System.nanoTime()
        val load = aligner.load(model())
        val loadMs = (System.nanoTime() - loadStart) / 1_000_000
        assertTrue("load: $load", load is LoadResult.Success)

        val pcm = read16k(wav)
        val durationMs = pcm.size / 16L
        val start = System.nanoTime()
        val alignment = aligner.align(pcm, offsetMs = 1_000L, transcript = TEXT)
        val alignMs = (System.nanoTime() - start) / 1_000_000
        aligner.unload()

        val spoken = alignment.words.filter { it.text.isNotBlank() }
        Log.i(TAG, "load ${loadMs} ms, align ${alignMs} ms for ${durationMs} ms of audio; words=$spoken; phones=${alignment.phones.size}")

        // Every word placed, in order, inside the audio, shifted by the offset.
        assertEquals(17, spoken.size)
        spoken.zipWithNext().forEach { (a, b) -> assertTrue("$a then $b", a.endMs <= b.startMs + 1) }
        assertTrue(spoken.first().startMs >= 1_000L)
        assertTrue(spoken.last().endMs <= 1_000L + durationMs + 50)
        assertTrue("phones", alignment.phones.size > spoken.size)

        // Mapped onto recogniser-style words (capitals, punctuation), every word is timed.
        val whisperStyle = TEXT.split(" ").mapIndexed { i, w ->
            AsrWord(w.replaceFirstChar { it.uppercase() }, 1_000L + i * 200L, 1_000L + i * 200L + 150L)
        }
        assertEquals(1.0, TranscriptAligner.apply(whisperStyle, alignment.words).modelTimedShare, 0.0)
    }
}
