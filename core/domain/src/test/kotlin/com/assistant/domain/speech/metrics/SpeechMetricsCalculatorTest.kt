package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.AsrCapabilities
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.SpeechSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpeechMetricsCalculatorTest {

    private val defaultCapabilities = AsrCapabilities(
        wordTimestamps = true,
        confidence = true,
        punctuation = true,
        keepsFillers = true
    )

    private fun generateSyntheticPcm(durationSec: Double, sampleRate: Int = 16000, freqHz: Double = 150.0): ShortArray {
        val totalSamples = (durationSec * sampleRate).toInt()
        val pcm = ShortArray(totalSamples)
        val angular = 2.0 * PI * freqHz
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate
            pcm[i] = (sin(angular * t) * 16000.0).toInt().toShort()
        }
        return pcm
    }

    @Test
    fun testKnownWordTimingsGiveKnownPaceRates() {
        // Total duration: 30 seconds; active speech duration: 24 seconds (4 segments of 6s)
        val totalDurationMs = 30000L
        val segments = listOf(
            SpeechSegment(startMs = 0L, endMs = 6000L, isSpeech = true),
            SpeechSegment(startMs = 7000L, endMs = 13000L, isSpeech = true),
            SpeechSegment(startMs = 14000L, endMs = 20000L, isSpeech = true),
            SpeechSegment(startMs = 21000L, endMs = 27000L, isSpeech = true)
        )

        // 60 words evenly spaced across the active segments (15 words per segment)
        val words = mutableListOf<AsrWord>()
        var wordIdx = 0
        for (seg in segments) {
            for (w in 0 until 15) {
                val start = seg.startMs + (w * 380L)
                val end = start + 300L
                words.add(AsrWord(word = "word${wordIdx++}", startMs = start, endMs = end))
            }
        }

        val pcm = generateSyntheticPcm(durationSec = 30.0)

        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = 16000,
            totalDurationMs = totalDurationMs,
            segments = segments,
            words = words,
            capabilities = defaultCapabilities
        )

        val pace = report.pace.value
        // W = 60 words
        // Overall WPM = 60 / (30s / 60) = 120.0 WPM
        assertEquals(120.0, pace.overallWpm, 0.1)

        // S = 24s
        // Articulation WPM = 60 / (24s / 60) = 150.0 WPM
        assertEquals(150.0, pace.articulationWpm, 0.1)

        // Duration is > 20s, confidence should be HIGH
        assertEquals(MetricConfidence.HIGH, report.pace.confidence)
        assertTrue(report.pace.limitations.isEmpty())
    }

    @Test
    fun testWindowedRatesAndConsistencyCv() {
        val totalDurationMs = 30000L
        val segments = listOf(
            SpeechSegment(startMs = 0L, endMs = 9000L, isSpeech = true),
            SpeechSegment(startMs = 10000L, endMs = 19000L, isSpeech = true),
            SpeechSegment(startMs = 20000L, endMs = 29000L, isSpeech = true)
        )

        // Window 0 (0-10s): 20 words -> 120 WPM
        // Window 1 (10-20s): 25 words -> 150 WPM
        // Window 2 (20-30s): 30 words -> 180 WPM
        val words = mutableListOf<AsrWord>()
        for (i in 0 until 20) {
            words.add(AsrWord("w", startMs = i * 400L, endMs = i * 400L + 300L))
        }
        for (i in 0 until 25) {
            words.add(AsrWord("w", startMs = 10000L + i * 350L, endMs = 10000L + i * 350L + 300L))
        }
        for (i in 0 until 30) {
            words.add(AsrWord("w", startMs = 20000L + i * 280L, endMs = 20000L + i * 280L + 250L))
        }

        val pcm = generateSyntheticPcm(durationSec = 30.0)

        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = 16000,
            totalDurationMs = totalDurationMs,
            segments = segments,
            words = words,
            capabilities = defaultCapabilities
        )

        val pace = report.pace.value
        assertEquals(3, pace.windowedRates.size)
        assertEquals(120.0, pace.windowedRates[0].wpm, 0.1)
        assertEquals(150.0, pace.windowedRates[1].wpm, 0.1)
        assertEquals(180.0, pace.windowedRates[2].wpm, 0.1)
        assertEquals(120.0, pace.minWindowWpm, 0.1)
        assertEquals(180.0, pace.maxWindowWpm, 0.1)
        // Mean = 150, Variance = ((120-150)^2 + (150-150)^2 + (180-150)^2)/3 = (900+0+900)/3 = 600
        // StdDev = sqrt(600) = 24.494897, CV = 24.494897 / 150 = 0.1633
        assertEquals(0.1633, pace.paceConsistencyCv, 0.01)
    }

    @Test
    fun testKnownGapsGiveKnownPauseStatisticsAndClassification() {
        // Gaps:
        // [0..2000]: sentence 1 ending in '.'
        // Gap 1: 2000..2500 (500 ms) at sentence boundary -> NATURAL
        // [2500..5000]: sentence 2 within sentence
        // Gap 2: 5000..6000 (1000 ms) within sentence (> 700ms, not near disfluency) -> POSSIBLY_UNNECESSARY
        // [6000..9000]: speech with filler "um" at 6050
        // Gap 3: 9000..9500 (500 ms) adjacent to "um" -> HESITATION
        // [9500..12000]: speech
        // Gap 4: 12000..14500 (2500 ms) at sentence boundary -> THINKING (extended silence >= 2000 ms)
        // [14500..25000]: speech
        val totalDurationMs = 25000L
        val segments = listOf(
            SpeechSegment(startMs = 0L, endMs = 2000L, isSpeech = true),
            SpeechSegment(startMs = 2500L, endMs = 5000L, isSpeech = true),
            SpeechSegment(startMs = 6000L, endMs = 9000L, isSpeech = true),
            SpeechSegment(startMs = 9500L, endMs = 12000L, isSpeech = true),
            SpeechSegment(startMs = 14500L, endMs = 25000L, isSpeech = true)
        )

        val words = listOf(
            AsrWord("Hello", 100L, 800L),
            AsrWord("world.", 900L, 1950L), // terminal punctuation -> between sentences
            AsrWord("We", 2600L, 3500L),
            AsrWord("are", 3600L, 4900L),   // no terminal punctuation -> within sentence
            AsrWord("now", 6000L, 6500L),
            AsrWord("speaking", 6600L, 7500L),
            AsrWord("um", 8700L, 8950L),    // filler adjacent to gap at 9000
            AsrWord("moving", 9600L, 10500L),
            AsrWord("forward.", 10600L, 11950L), // terminal punctuation -> between sentences
            AsrWord("Finally", 14600L, 15500L),
            AsrWord("finished.", 15600L, 16500L)
        )

        val pcm = generateSyntheticPcm(durationSec = 25.0)

        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = 16000,
            totalDurationMs = totalDurationMs,
            segments = segments,
            words = words,
            capabilities = defaultCapabilities
        )

        val pauses = report.pauses.value
        assertEquals(4, pauses.count)
        // Durations: 500, 1000, 500, 2500 -> Mean = 1125.0 ms, Max = 2500 ms
        assertEquals(1125.0, pauses.meanDurationMs, 0.1)
        assertEquals(2500L, pauses.maxDurationMs)

        // Classifications
        assertEquals(PauseClassification.NATURAL, pauses.pauses[0].classification)
        assertEquals(PauseLocation.BETWEEN_SENTENCES, pauses.pauses[0].location)

        assertEquals(PauseClassification.POSSIBLY_UNNECESSARY, pauses.pauses[1].classification)
        assertEquals(PauseLocation.WITHIN_SENTENCE, pauses.pauses[1].location)

        assertEquals(PauseClassification.HESITATION, pauses.pauses[2].classification)
        assertEquals(PauseLocation.WITHIN_SENTENCE, pauses.pauses[2].location)

        assertEquals(PauseClassification.THINKING, pauses.pauses[3].classification)
        assertEquals(PauseLocation.BETWEEN_SENTENCES, pauses.pauses[3].location)

        // Extended silence count (>= 2000 ms): only pause 4
        assertEquals(1, pauses.extendedSilenceCount)
    }

    @Test
    fun testDisfluencyDetectionFillersRepetitionsRestarts() {
        val totalDurationMs = 30000L
        val segments = listOf(
            SpeechSegment(startMs = 0L, endMs = 30000L, isSpeech = true)
        )

        // Script:
        // "Um we can we can discuss the project. So the the system consid- was good.
        // I know that you know the architecture. Actually it was very very fast."
        val words = listOf(
            AsrWord("Um", 100L, 500L), // Unambiguous filler
            AsrWord("we", 600L, 900L),  // 2-word repetition start
            AsrWord("can", 1000L, 1300L),
            AsrWord("we", 1400L, 1700L),
            AsrWord("can", 1800L, 2100L), // 2-word repetition end
            AsrWord("discuss", 2200L, 2800L),
            AsrWord("the", 2900L, 3200L),
            AsrWord("project.", 3300L, 3900L),
            AsrWord("So", 4100L, 4400L), // Context-dependent filler: sentence-initial "so"
            AsrWord("the", 4500L, 4800L), // Immediate single-word repetition start
            AsrWord("the", 4900L, 5200L), // Immediate single-word repetition end
            AsrWord("system", 5300L, 5800L),
            AsrWord("consid-", 5900L, 6400L), // Restart (ends with '-')
            AsrWord("was", 6500L, 6800L),
            AsrWord("good.", 6900L, 7400L),
            AsrWord("I", 7500L, 7700L),
            AsrWord("know", 7800L, 8100L),
            AsrWord("that", 8200L, 8500L),
            AsrWord("you", 8600L, 8800L), // "you know" NOT in filler position (no pauses, not initial)
            AsrWord("know", 8900L, 9200L),
            AsrWord("the", 9300L, 9500L),
            AsrWord("architecture.", 9600L, 10300L),
            AsrWord("Actually", 10500L, 11000L), // Context-dependent filler: set off by >= 150ms pauses (200ms before, 200ms after)
            AsrWord("it", 11200L, 11400L),
            AsrWord("was", 11500L, 11700L),
            AsrWord("very", 11800L, 12100L), // "very very" is in allow-list, must NOT be repetition
            AsrWord("very", 12200L, 12500L),
            AsrWord("fast.", 12600L, 13100L)
        )

        val pcm = generateSyntheticPcm(durationSec = 30.0)

        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = 16000,
            totalDurationMs = totalDurationMs,
            segments = segments,
            words = words,
            capabilities = defaultCapabilities
        )

        val fluency = report.fluency.value

        // Unambiguous: "Um"
        assertEquals(1, fluency.fillersCount)

        // Possible fillers (context-dependent): "So", "Actually"
        assertEquals(2, fluency.possibleFillersCount)

        // Repetitions: "we can we can", "the the" ("very very" is excluded by allow-list)
        assertEquals(2, fluency.repetitionsCount)

        // Restarts: "consid-"
        assertEquals(1, fluency.restartsCount)
    }

    @Test
    fun testShortSpeechDropsConfidenceUnder20Seconds() {
        // Speech is only 15 seconds (< 20s threshold)
        val totalDurationMs = 15000L
        val segments = listOf(
            SpeechSegment(startMs = 0L, endMs = 15000L, isSpeech = true)
        )
        val words = (1..30).map { i ->
            AsrWord("word$i", startMs = (i - 1) * 450L, endMs = (i - 1) * 450L + 400L)
        }

        val pcm = generateSyntheticPcm(durationSec = 15.0)

        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = 16000,
            totalDurationMs = totalDurationMs,
            segments = segments,
            words = words,
            capabilities = defaultCapabilities
        )

        // Under 20s must drop confidence to LOW across all metrics
        assertEquals(MetricConfidence.LOW, report.pace.confidence)
        assertEquals(MetricConfidence.LOW, report.pauses.confidence)
        assertEquals(MetricConfidence.LOW, report.fluency.confidence)
        assertEquals(MetricConfidence.LOW, report.acoustics.confidence)

        // Verify valid computed numbers, NOT an error
        assertTrue("Overall WPM must be a valid positive number", report.pace.value.overallWpm > 0.0)
        assertEquals(120.0, report.pace.value.overallWpm, 0.1)

        // Limitations must explain the reduction honestly
        assertTrue(report.pace.limitations.any { it.contains("under 20 seconds") })
        assertTrue(report.pauses.limitations.any { it.contains("under 20 seconds") })
    }

    @Test
    fun testMissingCapabilitiesDropsConfidenceAndAddsLimitations() {
        val totalDurationMs = 30000L
        val segments = listOf(SpeechSegment(0L, 30000L, isSpeech = true))
        val words = listOf(AsrWord("Hello", 0L, 500L), AsrWord("world", 600L, 1200L))
        val pcm = generateSyntheticPcm(durationSec = 30.0)

        // ASR without punctuation and without filler retention (e.g. Whisper default)
        val limitedCapabilities = AsrCapabilities(
            wordTimestamps = true,
            confidence = true,
            punctuation = false,
            keepsFillers = false
        )

        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = 16000,
            totalDurationMs = totalDurationMs,
            segments = segments,
            words = words,
            capabilities = limitedCapabilities
        )

        // Fluency confidence must drop to LOW because keepsFillers = false
        assertEquals(MetricConfidence.LOW, report.fluency.confidence)
        assertTrue(report.fluency.limitations.any { it.contains("filler words") })

        // Pauses limitation must note absence of punctuation
        assertTrue(report.pauses.limitations.any { it.contains("Punctuation not provided") })
    }

    @Test
    fun testNoPsychologicalOrPersonalityWordsInReport() {
        val totalDurationMs = 25000L
        val segments = listOf(SpeechSegment(0L, 25000L, isSpeech = true))
        val words = listOf(
            AsrWord("Hello.", 100L, 500L),
            AsrWord("This", 600L, 900L),
            AsrWord("is", 1000L, 1300L),
            AsrWord("a", 1400L, 1600L),
            AsrWord("test.", 1700L, 2200L)
        )
        val pcm = generateSyntheticPcm(durationSec = 25.0)

        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = 16000,
            totalDurationMs = totalDurationMs,
            segments = segments,
            words = words,
            capabilities = defaultCapabilities
        )

        val allTexts = mutableListOf<String>()
        allTexts.addAll(report.positives)
        allTexts.addAll(report.improvementAreas)
        allTexts.addAll(report.observations.map { it.text })
        allTexts.addAll(report.pace.limitations)
        allTexts.addAll(report.pauses.limitations)
        allTexts.addAll(report.fluency.limitations)
        allTexts.addAll(report.acoustics.limitations)

        // Hard Rule 7 & F6.9: Never refer to confidence as feeling, nervousness, personality, or intelligence
        val forbiddenSubstrings = listOf(
            "nervous",
            "nervousness",
            "personality",
            "intelligence",
            "honest",
            "honesty",
            "psychological",
            "confident speaker",
            "unconfident",
            "shyness",
            "anxiety"
        )

        for (text in allTexts) {
            val lower = text.lowercase()
            for (forbidden in forbiddenSubstrings) {
                assertFalse(
                    "Output contained forbidden psychological term '$forbidden': \"$text\"",
                    lower.contains(forbidden)
                )
            }
        }
    }

    @Test
    fun testPersonalBaselineExceededGeneratesObservation() {
        val totalDurationMs = 30000L
        // 5 speech segments with 4 pauses -> 8 pauses per minute (on 30s)
        val segments = listOf(
            SpeechSegment(0L, 4000L, isSpeech = true),
            SpeechSegment(5000L, 9000L, isSpeech = true),
            SpeechSegment(10000L, 14000L, isSpeech = true),
            SpeechSegment(15000L, 19000L, isSpeech = true),
            SpeechSegment(20000L, 28000L, isSpeech = true)
        )
        val words = (1..60).map { i ->
            AsrWord("w$i.", (i - 1) * 450L, (i - 1) * 450L + 400L)
        }
        val pcm = generateSyntheticPcm(durationSec = 30.0)

        // Established baseline with 5 sessions: user's median pause rate is 4 pauses/min
        val baseline = SpeechBaseline(
            sessionCount = 5,
            pausesPerMinute = MetricBaseline(median = 4.0, iqr = 1.0, sessionCount = 5)
        )

        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = 16000,
            totalDurationMs = totalDurationMs,
            segments = segments,
            words = words,
            capabilities = defaultCapabilities,
            baseline = baseline
        )

        // Current pause rate is 8 pauses/min (> 1.5x of 4.0) -> improvement area referencing baseline
        assertTrue(
            "Report should flag pause frequency exceeding personal baseline",
            report.improvementAreas.any { it.contains("higher than your personal baseline") }
        )
    }

    @Test
    fun reportRecordsWhetherWordTimesWereEstimated() {
        // P2.1 decision 40: replay labels timing as approximate when the recogniser gave none.
        val segments = listOf(SpeechSegment(0L, 30000L, isSpeech = true))
        val words = listOf(AsrWord("Hello", 0L, 500L), AsrWord("world", 600L, 1200L))
        val pcm = generateSyntheticPcm(durationSec = 30.0)
        fun reportWith(timestamps: Boolean) = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = 16000,
            totalDurationMs = 30000L,
            segments = segments,
            words = words,
            capabilities = defaultCapabilities.copy(wordTimestamps = timestamps)
        )

        assertTrue(reportWith(timestamps = false).wordTimingEstimated)
        assertFalse(reportWith(timestamps = true).wordTimingEstimated)
    }

    @Test
    fun reportListsAHeldVoicedSoundAsAPossibleFillerWithoutCountingIt() {
        // P2.2 Task 5, SPEC AS3: 1 s silence, 0.6 s held 140 Hz tone, 1.4 s silence.
        val sr = 16000
        val tone = generateSyntheticPcm(durationSec = 0.6, freqHz = 140.0)
        val pcm = ShortArray(sr * 3).also { tone.copyInto(it, destinationOffset = sr) }
        val words = listOf(AsrWord("Well", 0L, 900L))

        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = sr,
            totalDurationMs = 3000L,
            segments = listOf(SpeechSegment(0L, 3000L, isSpeech = true)),
            words = words,
            capabilities = defaultCapabilities.copy(wordTimestamps = false, keepsFillers = false)
        )

        assertEquals(1, report.possibleFillers.size)
        assertTrue(report.possibleFillers.single().startMs in 950L..1100L)
        assertEquals(0, report.fluency.value.fillersCount)
    }

    // --- P2.2 Task 8: pause classification v2 (SPEC AS6) ---

    /** 30 s, speech everywhere except a 1 s mid-sentence pause at 3–4 s. */
    private fun pauseReport(heldToneBeforePause: Boolean, timestamps: Boolean): SpeechReport {
        val sr = 16000
        val pcm = ShortArray(sr * 30)
        if (heldToneBeforePause) {
            generateSyntheticPcm(durationSec = 0.6, freqHz = 140.0).copyInto(pcm, destinationOffset = sr * 23 / 10)
        }
        return SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = sr,
            totalDurationMs = 30_000L,
            segments = listOf(SpeechSegment(0L, 3_000L, true), SpeechSegment(4_000L, 30_000L, true)),
            words = listOf(AsrWord("We", 0L, 1_000L), AsrWord("and", 1_000L, 2_200L), AsrWord("then.", 4_000L, 5_000L)),
            capabilities = defaultCapabilities.copy(wordTimestamps = timestamps, keepsFillers = false)
        )
    }

    @Test
    fun aFillerHeardInTheSoundMakesTheNextPauseAHesitation() {
        val without = pauseReport(heldToneBeforePause = false, timestamps = false).pauses.value.pauses.single()
        val with = pauseReport(heldToneBeforePause = true, timestamps = false).pauses.value.pauses.single()

        assertEquals(PauseClassification.POSSIBLY_UNNECESSARY, without.classification)
        assertEquals(PauseClassification.HESITATION, with.classification)
    }

    @Test
    fun pauseConfidenceIsHighOnlyWithMeasuredWordTimes() {
        assertEquals(MetricConfidence.HIGH, pauseReport(false, timestamps = true).pauses.confidence)

        val estimated = pauseReport(false, timestamps = false).pauses
        assertEquals(MetricConfidence.MEDIUM, estimated.confidence)
        assertTrue(estimated.limitations.any { it.contains("estimated") })
    }

    @Test
    fun reportCarriesBreathGroupsAndPitchDetail() {
        val report = pauseReport(false, timestamps = true)

        assertEquals(2, report.breathGroups!!.value.groups.size)
        assertEquals(1, report.pitchDetail!!.value.sentences.size)
    }

    @Test
    fun newReportsAreVersionThreeAndOldOnesDecodeAsVersionOne() {
        assertEquals(3, pauseReport(false, timestamps = true).metricsVersion)

        // A Phase 1 report stored without the new fields still opens (AS7).
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val old = json.encodeToString(SpeechReport.serializer(), pauseReport(false, true).copy(
            metricsVersion = 1, breathGroups = null, pitchDetail = null, possibleFillers = emptyList()
        ))
        val decoded = json.decodeFromString(SpeechReport.serializer(), old)
        assertEquals(1, decoded.metricsVersion)
        assertEquals(null, decoded.breathGroups)
        assertEquals(null, decoded.rhythm)
    }

    // --- P2.3: live coach fields (decisions 49 and 53) ---

    @Test
    fun reportCarriesTheRecordingsSyllableRateForTheLiveCoachBaseline() {
        val sr = 16000
        var phase = 0.0
        // 20 s of a voiced tone whose loudness pulses 4 times a second.
        val pcm = ShortArray(sr * 20) { i ->
            val t = i.toDouble() / sr
            phase += 2 * Math.PI * 150.0 / sr
            ((0.55 - 0.45 * kotlin.math.cos(2 * Math.PI * 4.0 * t)) * 0.3 * kotlin.math.sin(phase) * 32767).toInt().toShort()
        }
        val report = SpeechMetricsCalculator.compute(
            pcm = pcm, sampleRate = sr, totalDurationMs = 20_000L,
            segments = listOf(SpeechSegment(0L, 20_000L, true)),
            words = listOf(AsrWord("Hello.", 0L, 1_000L)),
            capabilities = defaultCapabilities
        )
        assertEquals(4.0, report.syllableRateP90!!, 0.5)
        // Too little speech for five one-second samples: no value.
        val short = SpeechMetricsCalculator.compute(
            pcm = pcm.copyOf(sr * 3), sampleRate = sr, totalDurationMs = 3_000L,
            segments = listOf(SpeechSegment(0L, 3_000L, true)),
            words = listOf(AsrWord("Hello.", 0L, 1_000L)),
            capabilities = defaultCapabilities
        )
        assertEquals(null, short.syllableRateP90)
    }

    @Test
    fun liveNudgesRoundTripAndOlderReportsOpenWithout() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val nudges = listOf(
            com.assistant.domain.speech.live.LiveNudge(16_000L, com.assistant.domain.speech.live.LiveNudgeType.LONG_SILENCE)
        )
        val report = pauseReport(false, timestamps = true).copy(liveNudges = nudges, syllableRateP90 = 4.2)
        val text = json.encodeToString(SpeechReport.serializer(), report)
        assertEquals(nudges, json.decodeFromString(SpeechReport.serializer(), text).liveNudges)

        // A report stored before P2.3 has neither key.
        val obj = json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        val old = kotlinx.serialization.json.JsonObject(obj - "liveNudges" - "syllableRateP90").toString()
        val decoded = json.decodeFromString(SpeechReport.serializer(), old)
        assertTrue(decoded.liveNudges.isEmpty())
        assertEquals(null, decoded.syllableRateP90)
    }
}
