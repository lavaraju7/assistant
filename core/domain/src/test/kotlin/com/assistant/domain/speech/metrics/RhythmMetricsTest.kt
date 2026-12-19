package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.AlignedInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RhythmMetricsTest {

    /** Builds back-to-back phones from (label, duration) pairs starting at [startMs]. */
    private fun phones(vararg spec: Pair<String, Long>, startMs: Long = 0): List<AlignedInterval> {
        var t = startMs
        return spec.map { (label, d) -> AlignedInterval(label, t, t + d).also { t += d } }
    }

    private fun alternating(count: Int, vowelMs: (Int) -> Long, consonantMs: Long = 60): List<AlignedInterval> =
        phones(*(0 until count).flatMap { listOf("t" to consonantMs, "ə" to vowelMs(it)) }.toTypedArray())

    @Test
    fun ipaVowelsAreRecognisedByFirstLetter() {
        assertTrue(RhythmMetrics.isVowel("ə"))
        assertTrue(RhythmMetrics.isVowel("aj"))
        assertTrue(RhythmMetrics.isVowel("ɪ"))
        assertTrue(RhythmMetrics.isVowel("iː"))
        assertFalse(RhythmMetrics.isVowel("t"))
        assertFalse(RhythmMetrics.isVowel("ʃ"))
        assertFalse(RhythmMetrics.isVowel(""))
    }

    @Test
    fun tooFewVowelsGiveNoRhythm() {
        assertNull(RhythmMetrics.from(alternating(RhythmMetrics.MIN_VOWELS - 1, { 100 }), 1.0))
    }

    @Test
    fun equalVowelsHaveZeroVariabilityAndKnownVowelShare() {
        val m = RhythmMetrics.from(alternating(20, { 100 }, consonantMs = 100), 1.0)!!.value
        assertEquals(0.0, m.vowelNpvi, 1e-9)
        assertEquals(0.0, m.vowelVarco, 1e-9)
        assertEquals(50.0, m.vowelPercent, 1e-9)
        assertEquals(0.0, m.consonantSdMs, 1e-9)
        assertEquals(20, m.vowelCount)
    }

    @Test
    fun alternatingLongAndShortVowelsGiveTheTextbookNpvi() {
        // |150-50| / 100 = 1 for every pair, so nPVI-V = 100.
        val m = RhythmMetrics.from(alternating(20, { if (it % 2 == 0) 150 else 50 }), 1.0)!!.value
        assertEquals(100.0, m.vowelNpvi, 1e-9)
        assertEquals(50.0, m.vowelVarco, 1e-9)
    }

    @Test
    fun consecutiveVowelPhonesMergeAndPausesSplitPairs() {
        val run = phones("t" to 50, "a" to 60, "ɪ" to 40, "n" to 50)
        val list = (0 until 12).flatMap { i ->
            phones("sil" to 200).map { it.copy(startMs = it.startMs + i * 1000, endMs = it.endMs + i * 1000) } +
                run.map { it.copy(startMs = it.startMs + i * 1000 + 200, endMs = it.endMs + i * 1000 + 200) }
        }
        val m = RhythmMetrics.from(list, 1.0)!!.value
        assertEquals(12, m.vowelCount)
        // One merged 100 ms vowel per run and no pair crosses a pause.
        assertEquals(0.0, m.vowelNpvi, 1e-9)
        assertEquals(50.0, m.vowelPercent, 1e-9)
    }

    @Test
    fun confidenceIsMediumOnlyForLongWellAlignedSpeechAndNeverHigh() {
        val long = alternating(RhythmMetrics.MEDIUM_VOWELS, { 100 })
        assertEquals(MetricConfidence.MEDIUM, RhythmMetrics.from(long, 0.95)!!.confidence)
        assertEquals(MetricConfidence.LOW, RhythmMetrics.from(long, 0.5)!!.confidence)
        assertEquals(MetricConfidence.LOW, RhythmMetrics.from(long, null)!!.confidence)
        assertEquals(MetricConfidence.LOW, RhythmMetrics.from(alternating(20, { 100 }), 1.0)!!.confidence)
    }

    @Test
    fun storedRhythmDecodes() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val text = """{"value":{"vowelNpvi":1.0,"vowelPercent":2.0,"vowelVarco":3.0,"consonantSdMs":4.0,"vowelCount":12},"confidence":"LOW"}"""
        val decoded = json.decodeFromString(Measured.serializer(RhythmMetrics.serializer()), text)
        assertEquals(12, decoded.value.vowelCount)
    }
}
