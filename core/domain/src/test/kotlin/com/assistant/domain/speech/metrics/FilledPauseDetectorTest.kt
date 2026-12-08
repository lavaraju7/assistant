package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.SpeechSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** P2.2 Task 5, decision 43, SPEC AS3. */
class FilledPauseDetectorTest {

    private val detector = FilledPauseDetector()
    private val allSpeech = listOf(SpeechSegment(0, 10_000, true))

    private fun voiced(hz: Double, frames: Int) = List(frames) { PitchFrame(hz, true, 0.05) }
    private fun unvoiced(frames: Int) = List(frames) { PitchFrame(null, false, 0.9) }

    private fun detect(
        pitch: List<PitchFrame>,
        db: List<Double> = List(pitch.size) { -20.0 },
        words: List<AsrWord> = emptyList(),
        measured: Boolean = false,
        textFillers: List<DisfluencyItem> = emptyList(),
        segments: List<SpeechSegment> = allSpeech
    ) = detector.detect(pitch, db, segments, words, measured, textFillers)

    @Test
    fun aHeldFlatVoicedSoundIsAPossibleFiller() {
        val found = detect(unvoiced(10) + voiced(150.0, 40) + unvoiced(10))
        assertEquals(listOf(PossibleFiller(100, 500)), found)
    }

    @Test
    fun shortHeldSoundsAreOrdinaryVowels() {
        assertTrue(detect(unvoiced(10) + voiced(150.0, 20) + unvoiced(10)).isEmpty())
    }

    @Test
    fun movingPitchIsSpeechNotAFiller() {
        // Each 10 ms frame rises a third of a semitone: a normal intonation glide.
        val glide = List(60) { i -> PitchFrame(150.0 * 2.0.pow(i / 36.0), true, 0.05) }
        assertTrue(detect(glide).isEmpty())
    }

    @Test
    fun aLoudnessJumpEndsTheRun() {
        val db = List(15) { -20.0 } + List(15) { -8.0 }
        assertTrue(detect(voiced(150.0, 30), db).isEmpty())
    }

    @Test
    fun outsideSpeechNothingIsReported() {
        assertTrue(detect(voiced(150.0, 40), segments = listOf(SpeechSegment(0, 100, true))).isEmpty())
    }

    @Test
    fun aFillerTheTextAlreadyShowsIsNotCountedTwice() {
        val um = DisfluencyItem(DisfluencyType.FILLER_UNAMBIGUOUS, "um", 150, 450)
        assertTrue(detect(unvoiced(10) + voiced(150.0, 40), textFillers = listOf(um)).isEmpty())
    }

    @Test
    fun aMeasuredWordCoveringTheSoundRulesItOutButEstimatedWordsDoNot() {
        val pitch = unvoiced(10) + voiced(150.0, 40)
        val sooo = listOf(AsrWord("so", 100, 480))
        assertTrue(detect(pitch, words = sooo, measured = true).isEmpty())
        assertEquals(1, detect(pitch, words = sooo, measured = false).size)
    }

    @Test
    fun onSyntheticAudioAHeldToneIsFoundAndAGlideIsNot() {
        val sr = 16_000
        fun tone(ms: Int, hz: (Double) -> Double): FloatArray {
            var phase = 0.0
            return FloatArray(sr * ms / 1000) { i ->
                val t = i.toDouble() / sr
                phase += 2 * PI * hz(t) / sr
                (0.3 * sin(phase)).toFloat()
            }
        }
        val silence = FloatArray(sr / 5)
        val held = tone(600) { 140.0 }
        val glide = tone(600) { t -> 120.0 * 2.0.pow(t * 4) } // rises 4 octaves a second, about 0.5 semitone per frame
        val audio = silence + held + silence + glide + silence

        val pitch = YinPitchEstimator(sampleRate = sr).processAudio(audio)
        val db = RmsLoudnessEstimator(sampleRate = sr).processAudio(audio)
        val found = detect(pitch, db)

        assertEquals("only the held tone: $found", 1, found.size)
        val heldStart = 200L
        assertTrue(found.single().startMs in heldStart - 50..heldStart + 50)
        assertTrue(found.single().endMs - found.single().startMs >= 450)
    }
}
