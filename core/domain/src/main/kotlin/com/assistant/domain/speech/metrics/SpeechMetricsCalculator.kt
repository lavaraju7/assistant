package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.SpeechAudio
import com.assistant.domain.speech.live.AcousticFrame
import com.assistant.domain.speech.live.SyllableRateEstimator
import com.assistant.domain.speech.AsrCapabilities
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.SpeechSegment
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure Kotlin speech intelligence calculation engine (F6).
 *
 * Implements metric calculations strictly according to ARCHITECTURE.md section 8.1:
 * - Pace: Overall WPM, articulation rate, 10s windowed rates, CV consistency.
 * - Pauses: Gaps >= 250 ms, classification heuristic, location, extended silences.
 * - Fluency: Unambiguous/context-dependent filler lexicon matching, repetitions, restarts.
 * - Acoustics: YIN fundamental frequency, RMS loudness in dBFS, intonation slope, rhythm CV.
 * - Confidence & Limitations: Strict enforcement of F6.8 (drops for speech < 20s, missing ASR capabilities).
 * - Hard Rule 7 & F6.9: Zero inferences regarding nervousness, personality, or psychological confidence.
 */
object SpeechMetricsCalculator {

    const val DEFAULT_PAUSE_THRESHOLD_MS: Long = 250L

    /** Report version written by this calculator; 1 = Phase 1, 2 = P2.2 (AS7), 3 = P3.3 (rhythm field). */
    const val METRICS_VERSION = 3
    const val DEFAULT_EXTENDED_SILENCE_THRESHOLD_MS: Long = 2000L
    const val MIN_SPEECH_DURATION_FOR_ANALYSIS_SEC: Double = 3.0
    const val CONFIDENCE_DURATION_THRESHOLD_SEC: Double = 20.0

    private val REPETITION_ALLOW_LIST = setOf("very very", "no no", "bye bye")

    fun compute(
        pcm: ShortArray,
        sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ,
        totalDurationMs: Long,
        segments: List<SpeechSegment>,
        words: List<AsrWord>,
        capabilities: AsrCapabilities,
        fillerLexicon: FillerLexicon = FillerLexicon.DEFAULT,
        baseline: SpeechBaseline? = null
    ): SpeechReport {
        val totalDurationSec = (totalDurationMs / 1000.0).coerceAtLeast(0.0)
        val speechSegments = segments.filter { it.isSpeech && it.endMs > it.startMs }.sortedBy { it.startMs }
        val speechDurationSec = speechSegments.sumOf { (it.endMs - it.startMs).coerceAtLeast(0L) } / 1000.0
        val isShortSpeech = speechDurationSec < CONFIDENCE_DURATION_THRESHOLD_SEC

        // 1. Fluency & Disfluencies (needed before word count calculation)
        val fluencyResult = computeFluency(
            words = words,
            totalDurationSec = totalDurationSec,
            fillerLexicon = fillerLexicon,
            capabilities = capabilities,
            isShortSpeech = isShortSpeech
        )

        // 2. Pace Metrics (W = word count excluding fillers)
        val paceResult = computePace(
            words = words,
            disfluencies = fluencyResult.value.items,
            speechSegments = speechSegments,
            totalDurationSec = totalDurationSec,
            speechDurationSec = speechDurationSec,
            capabilities = capabilities,
            isShortSpeech = isShortSpeech
        )

        // 3. Acoustic Metrics (Pitch, Loudness, Rhythm, Intonation). Pitch and loudness frames
        // are computed once and shared with the filled-pause detector (P2.2 Task 5).
        val floatSamples = FloatArray(pcm.size) { i -> pcm[i].toFloat() / 32768.0f }
        val pitchFrames = YinPitchEstimator(sampleRate = sampleRate).processAudio(floatSamples)
        val dbfsFrames = RmsLoudnessEstimator(sampleRate = sampleRate).processAudio(floatSamples)
        val acousticsResult = computeAcoustics(
            pcm = pcm,
            sampleRate = sampleRate,
            speechSegments = speechSegments,
            words = words,
            isShortSpeech = isShortSpeech,
            pitchFrames = pitchFrames,
            dbfsFrames = dbfsFrames
        )

        // 3b. Possible filled pauses from the sound (decision 43, SPEC AS3): low confidence,
        // never counted as words.
        val possibleFillers = FilledPauseDetector().detect(
            pitchFrames = pitchFrames,
            dbfsFrames = dbfsFrames,
            speechSegments = speechSegments,
            words = words,
            wordTimesMeasured = capabilities.wordTimestamps,
            textFillers = fluencyResult.value.items.filter {
                it.type == DisfluencyType.FILLER_UNAMBIGUOUS || it.type == DisfluencyType.FILLER_CONTEXT_DEPENDENT
            }
        )

        // 4. Pause Metrics & Classifications
        val meanLoudness = acousticsResult.value.loudness.meanDbfs
        val pauseResult = computePauses(
            speechSegments = speechSegments,
            words = words,
            disfluencies = fluencyResult.value.items,
            pcm = pcm,
            sampleRate = sampleRate,
            meanLoudnessDbfs = meanLoudness,
            totalDurationSec = totalDurationSec,
            speechDurationSec = speechDurationSec,
            capabilities = capabilities,
            baseline = baseline,
            isShortSpeech = isShortSpeech,
            possibleFillers = possibleFillers
        )

        // 4b. Breath groups and pitch detail (P2.2 Tasks 6–7, SPEC AS4–AS5).
        val textFillers = fluencyResult.value.items.filter {
            it.type == DisfluencyType.FILLER_UNAMBIGUOUS || it.type == DisfluencyType.FILLER_CONTEXT_DEPENDENT
        }
        val breathGroups = BreathGroups.compute(
            speechSegments = speechSegments,
            words = words,
            textFillers = textFillers,
            wordTimesMeasured = capabilities.wordTimestamps,
            isShortSpeech = isShortSpeech
        )
        val pitchDetail = PitchDetail.compute(
            words = words,
            pitchFrames = pitchFrames,
            speechSegments = speechSegments,
            intonations = acousticsResult.value.sentenceIntonations,
            wordTimesMeasured = capabilities.wordTimestamps,
            isShortSpeech = isShortSpeech
        )

        // 5. Observations & Positives / Improvement Areas (F6.7, F6.9, F6.10)
        val observations = mutableListOf<SpeechObservation>()
        val positives = mutableListOf<String>()
        val improvementAreas = mutableListOf<String>()

        generateObservations(
            pace = paceResult.value,
            pauses = pauseResult.value,
            fluency = fluencyResult.value,
            acoustics = acousticsResult.value,
            baseline = baseline,
            outObservations = observations,
            outPositives = positives,
            outImprovementAreas = improvementAreas
        )

        return SpeechReport(
            pace = paceResult,
            pauses = pauseResult,
            fluency = fluencyResult,
            acoustics = acousticsResult,
            observations = observations,
            positives = positives,
            improvementAreas = improvementAreas,
            wordTimingEstimated = !capabilities.wordTimestamps,
            possibleFillers = possibleFillers,
            breathGroups = breathGroups,
            pitchDetail = pitchDetail,
            syllableRateP90 = syllableRateP90(pitchFrames, dbfsFrames, speechSegments),
            // Version 2 (P2.2, AS7): possible fillers, breath groups, pitch detail, pause v2.
            metricsVersion = METRICS_VERSION
        )
    }

    /** The same estimate the live coach uses, over the whole recording (P2.3, decision 49). */
    private fun syllableRateP90(
        pitchFrames: List<PitchFrame>,
        dbfsFrames: List<Double>,
        speechSegments: List<SpeechSegment>
    ): Double? {
        val speech = speechSegments.filter { it.isSpeech }
        val frames = (0 until minOf(pitchFrames.size, dbfsFrames.size)).map { i ->
            val t = i * 10L
            AcousticFrame(t, dbfsFrames[i], pitchFrames[i], speech.any { t >= it.startMs && t < it.endMs })
        }
        return SyllableRateEstimator.p90Of(frames)
    }

    private fun computePace(
        words: List<AsrWord>,
        disfluencies: List<DisfluencyItem>,
        speechSegments: List<SpeechSegment>,
        totalDurationSec: Double,
        speechDurationSec: Double,
        capabilities: AsrCapabilities,
        isShortSpeech: Boolean
    ): Measured<PaceMetrics> {
        val unambiguousFillerCount = disfluencies.count { it.type == DisfluencyType.FILLER_UNAMBIGUOUS }
        val wordCountExcludingFillers = (words.size - unambiguousFillerCount).coerceAtLeast(0)

        val overallWpm = if (totalDurationSec > 0.0) {
            (wordCountExcludingFillers / (totalDurationSec / 60.0))
        } else {
            0.0
        }

        val articulationWpm = if (speechDurationSec > 0.0) {
            (wordCountExcludingFillers / (speechDurationSec / 60.0))
        } else {
            0.0
        }

        // Windowed rate: rate per 10-second window with at least 3 s of speech
        val windowedRates = mutableListOf<WindowRate>()
        val windowDurationSec = 10.0
        val maxWindowIndex = if (totalDurationSec > 0.0) (totalDurationSec / windowDurationSec).toInt() else 0

        for (wIndex in 0..maxWindowIndex) {
            val wStartSec = wIndex * windowDurationSec
            val wEndSec = (wStartSec + windowDurationSec).coerceAtMost(totalDurationSec)
            if (wEndSec <= wStartSec) continue

            // Compute active speech in window
            var speechInWindowSec = 0.0
            for (seg in speechSegments) {
                val segStartSec = seg.startMs / 1000.0
                val segEndSec = seg.endMs / 1000.0
                val overlapStart = maxOf(wStartSec, segStartSec)
                val overlapEnd = minOf(wEndSec, segEndSec)
                if (overlapEnd > overlapStart) {
                    speechInWindowSec += (overlapEnd - overlapStart)
                }
            }

            if (speechInWindowSec >= 3.0) {
                val wStartMs = (wStartSec * 1000.0).toLong()
                val wEndMs = (wEndSec * 1000.0).toLong()
                val wordsInWindow = words.count { it.startMs in wStartMs until wEndMs }
                val windowWpm = wordsInWindow / (windowDurationSec / 60.0)

                windowedRates.add(
                    WindowRate(
                        windowIndex = wIndex,
                        startSec = wStartSec,
                        endSec = wEndSec,
                        speechDurationSec = speechInWindowSec,
                        wordCount = wordsInWindow,
                        wpm = windowWpm
                    )
                )
            }
        }

        val (cv, minWpm, maxWpm, stdDevWpm) = if (windowedRates.size >= 2) {
            val mean = windowedRates.map { it.wpm }.average()
            val variance = windowedRates.sumOf { (it.wpm - mean).pow(2) } / windowedRates.size
            val stdDev = sqrt(variance)
            val cvVal = if (mean > 0.0) stdDev / mean else 0.0
            Quad(cvVal, windowedRates.minOf { it.wpm }, windowedRates.maxOf { it.wpm }, stdDev)
        } else if (windowedRates.size == 1) {
            Quad(0.0, windowedRates[0].wpm, windowedRates[0].wpm, 0.0)
        } else {
            Quad(0.0, overallWpm, overallWpm, 0.0)
        }

        val limitations = mutableListOf<String>()
        var confidence = MetricConfidence.HIGH

        if (isShortSpeech) {
            confidence = MetricConfidence.LOW
            limitations.add("Speech duration is under 20 seconds; pace consistency has reduced confidence.")
        }
        if (!capabilities.wordTimestamps) {
            confidence = MetricConfidence.LOW
            limitations.add("Speech recognizer did not provide word timestamps; windowed rates are estimated.")
        }

        val metrics = PaceMetrics(
            totalDurationSec = totalDurationSec,
            speechDurationSec = speechDurationSec,
            wordCountExcludingFillers = wordCountExcludingFillers,
            overallWpm = overallWpm,
            articulationWpm = articulationWpm,
            windowedRates = windowedRates,
            paceConsistencyCv = cv,
            minWindowWpm = minWpm,
            maxWindowWpm = maxWpm,
            stdDevWindowWpm = stdDevWpm
        )

        return Measured(
            value = metrics,
            confidence = confidence,
            limitations = limitations
        )
    }

    private fun computePauses(
        speechSegments: List<SpeechSegment>,
        words: List<AsrWord>,
        disfluencies: List<DisfluencyItem>,
        pcm: ShortArray,
        sampleRate: Int,
        meanLoudnessDbfs: Double,
        totalDurationSec: Double,
        speechDurationSec: Double,
        capabilities: AsrCapabilities,
        baseline: SpeechBaseline?,
        isShortSpeech: Boolean,
        possibleFillers: List<PossibleFiller> = emptyList()
    ): Measured<PauseMetrics> {
        val pauses = mutableListOf<PauseEvent>()
        val extendedSilenceThreshold = if (baseline?.pauseDurationMs?.p90 != null) {
            maxOf(DEFAULT_EXTENDED_SILENCE_THRESHOLD_MS, (baseline.pauseDurationMs.p90 * 2.0).toLong())
        } else {
            DEFAULT_EXTENDED_SILENCE_THRESHOLD_MS
        }

        val firstWordStartMs = words.firstOrNull()?.startMs ?: 0L

        // Detect pause before the first word
        val initialSilence = speechSegments.firstOrNull()?.startMs ?: 0L
        if (initialSilence >= DEFAULT_PAUSE_THRESHOLD_MS) {
            pauses.add(
                PauseEvent(
                    startMs = 0L,
                    endMs = initialSilence,
                    durationMs = initialSilence,
                    location = if (capabilities.punctuation) PauseLocation.BETWEEN_SENTENCES else PauseLocation.UNKNOWN,
                    classification = PauseClassification.THINKING
                )
            )
        }

        // Detect pauses between speech segments
        for (i in 0 until speechSegments.size - 1) {
            val gapStart = speechSegments[i].endMs
            val gapEnd = speechSegments[i + 1].startMs
            val durationMs = gapEnd - gapStart
            if (durationMs >= DEFAULT_PAUSE_THRESHOLD_MS) {
                // Determine Location
                val location = if (!capabilities.punctuation) {
                    PauseLocation.UNKNOWN
                } else {
                    val precedingWord = words.lastOrNull { it.endMs <= gapStart + 200 }
                    if (precedingWord != null && (precedingWord.word.endsWith('.') || precedingWord.word.endsWith('?') || precedingWord.word.endsWith('!'))) {
                        PauseLocation.BETWEEN_SENTENCES
                    } else {
                        PauseLocation.WITHIN_SENTENCE
                    }
                }

                // Determine Classification
                val classification = if (gapEnd <= firstWordStartMs) {
                    PauseClassification.THINKING
                } else if (location == PauseLocation.BETWEEN_SENTENCES) {
                    if (durationMs in 250..700) {
                        PauseClassification.NATURAL
                    } else if (durationMs in 701..1500) {
                        // Check if next segment loudness >= mean loudness
                        val nextSegLoudness = calculateSegmentLoudnessDbfs(speechSegments[i + 1], pcm, sampleRate)
                        if (nextSegLoudness >= meanLoudnessDbfs) {
                            PauseClassification.EMPHASIS_OR_TRANSITION
                        } else {
                            PauseClassification.NATURAL
                        }
                    } else {
                        PauseClassification.THINKING
                    }
                } else { // WITHIN_SENTENCE or UNKNOWN
                    // v2 (P2.2 Task 8, AS6): fillers heard in the sound count too, since the
                    // recogniser drops most of them.
                    val isAdjacentToDisfluency = disfluencies.any { d ->
                        abs(d.startMs - gapEnd) <= 600 || abs(d.endMs - gapStart) <= 600
                    } || possibleFillers.any { f ->
                        abs(f.startMs - gapEnd) <= 600 || abs(f.endMs - gapStart) <= 600
                    }
                    if (isAdjacentToDisfluency) {
                        PauseClassification.HESITATION
                    } else if (durationMs > 700) {
                        PauseClassification.POSSIBLY_UNNECESSARY
                    } else {
                        PauseClassification.NATURAL
                    }
                }

                pauses.add(PauseEvent(gapStart, gapEnd, durationMs, location, classification))
            }
        }

        val count = pauses.size
        val meanDurationMs = if (count > 0) pauses.map { it.durationMs }.average() else 0.0
        val maxDurationMs = if (count > 0) pauses.maxOf { it.durationMs } else 0L
        val pausesPerMinute = if (totalDurationSec > 0.0) (count / (totalDurationSec / 60.0)) else 0.0
        val pauseRatio = if (totalDurationSec > 0.0) ((totalDurationSec - speechDurationSec) / totalDurationSec).coerceIn(0.0, 1.0) else 0.0
        val betweenSentenceCount = pauses.count { it.location == PauseLocation.BETWEEN_SENTENCES }
        val withinSentenceCount = pauses.count { it.location == PauseLocation.WITHIN_SENTENCE }
        val extendedSilenceCount = pauses.count { it.durationMs >= extendedSilenceThreshold }

        val limitations = mutableListOf<String>()
        limitations.add("Pause classifications are rule-based heuristics shown as likely.")

        // v2 (P2.2 Task 8, AS6): confidence follows the timing source. With measured word times,
        // punctuation and enough speech, locations are reliable and confidence may be HIGH;
        // otherwise it stays at the Phase 1 cap of MEDIUM.
        var confidence = if (capabilities.wordTimestamps && capabilities.punctuation) MetricConfidence.HIGH else MetricConfidence.MEDIUM
        if (!capabilities.wordTimestamps) {
            limitations.add("Word times are estimated, so whether a pause falls between or within sentences is approximate.")
        }
        if (isShortSpeech) {
            confidence = MetricConfidence.LOW
            limitations.add("Speech duration is under 20 seconds; pause counts have reduced confidence.")
        }
        if (!capabilities.punctuation) {
            limitations.add("Punctuation not provided by speech recognizer; between-sentence pause locations cannot be determined.")
        }

        val metrics = PauseMetrics(
            count = count,
            meanDurationMs = meanDurationMs,
            maxDurationMs = maxDurationMs,
            pausesPerMinute = pausesPerMinute,
            pauseRatio = pauseRatio,
            betweenSentenceCount = betweenSentenceCount,
            withinSentenceCount = withinSentenceCount,
            extendedSilenceCount = extendedSilenceCount,
            pauses = pauses
        )

        return Measured(
            value = metrics,
            confidence = confidence,
            limitations = limitations
        )
    }

    private fun computeFluency(
        words: List<AsrWord>,
        totalDurationSec: Double,
        fillerLexicon: FillerLexicon,
        capabilities: AsrCapabilities,
        isShortSpeech: Boolean
    ): Measured<FluencyMetrics> {
        val items = mutableListOf<DisfluencyItem>()
        val n = words.size
        val cleanWords = words.map { cleanWord(it.word) }

        val matchedIndices = BooleanArray(n) { false }

        // 1. Multi-word context-dependent fillers (longest match first, e.g. "you know")
        for (i in 0 until n - 1) {
            if (matchedIndices[i] || matchedIndices[i + 1]) continue
            val twoWord = "${cleanWords[i]} ${cleanWords[i + 1]}"
            if (fillerLexicon.isContextDependent(twoWord)) {
                // Check if in filler position (sentence-initial or pause >= 150ms on both sides)
                val isSentenceInitial = (i == 0) || isPrecedingTerminal(words[i - 1].word)
                val prevGap = if (i > 0) words[i].startMs - words[i - 1].endMs else 200L
                val nextGap = if (i + 1 < n - 1) words[i + 2].startMs - words[i + 1].endMs else 200L
                val isSetOffByPauses = prevGap >= 150L && nextGap >= 150L

                if (isSentenceInitial || isSetOffByPauses) {
                    items.add(
                        DisfluencyItem(
                            type = DisfluencyType.FILLER_CONTEXT_DEPENDENT,
                            text = "${words[i].word} ${words[i + 1].word}",
                            startMs = words[i].startMs,
                            endMs = words[i + 1].endMs,
                            isDefinite = false
                        )
                    )
                    matchedIndices[i] = true
                    matchedIndices[i + 1] = true
                }
            }
        }

        // 2. Single-word fillers
        for (i in 0 until n) {
            if (matchedIndices[i]) continue
            val clean = cleanWords[i]

            if (fillerLexicon.isUnambiguous(clean)) {
                items.add(
                    DisfluencyItem(
                        type = DisfluencyType.FILLER_UNAMBIGUOUS,
                        text = words[i].word,
                        startMs = words[i].startMs,
                        endMs = words[i].endMs,
                        isDefinite = true
                    )
                )
                matchedIndices[i] = true
            } else if (fillerLexicon.isContextDependent(clean)) {
                // Check filler position
                val isSentenceInitialSo = clean == "so" && ((i == 0) || isPrecedingTerminal(words[i - 1].word))
                val prevGap = if (i > 0) words[i].startMs - words[i - 1].endMs else 200L
                val nextGap = if (i < n - 1) words[i + 1].startMs - words[i].endMs else 200L
                val isSetOffByPauses = prevGap >= 150L && nextGap >= 150L

                if (isSentenceInitialSo || isSetOffByPauses) {
                    items.add(
                        DisfluencyItem(
                            type = DisfluencyType.FILLER_CONTEXT_DEPENDENT,
                            text = words[i].word,
                            startMs = words[i].startMs,
                            endMs = words[i].endMs,
                            isDefinite = false
                        )
                    )
                    matchedIndices[i] = true
                }
            }
        }

        // 3. Repetitions
        // Word pair repetition: "we can we can"
        for (i in 0 until n - 3) {
            if (cleanWords[i].isNotBlank() && cleanWords[i + 1].isNotBlank()) {
                if (cleanWords[i] == cleanWords[i + 2] && cleanWords[i + 1] == cleanWords[i + 3]) {
                    val phrase = "${cleanWords[i]} ${cleanWords[i + 1]}"
                    if (phrase !in REPETITION_ALLOW_LIST) {
                        items.add(
                            DisfluencyItem(
                                type = DisfluencyType.REPETITION,
                                text = "${words[i].word} ${words[i + 1].word} ${words[i + 2].word} ${words[i + 3].word}",
                                startMs = words[i].startMs,
                                endMs = words[i + 3].endMs,
                                isDefinite = true
                            )
                        )
                    }
                }
            }
        }

        // Single word immediate repetition: "the the"
        for (i in 0 until n - 1) {
            if (cleanWords[i].isNotBlank() && cleanWords[i] == cleanWords[i + 1]) {
                val phrase = "${cleanWords[i]} ${cleanWords[i + 1]}"
                if (phrase !in REPETITION_ALLOW_LIST) {
                    items.add(
                        DisfluencyItem(
                            type = DisfluencyType.REPETITION,
                            text = "${words[i].word} ${words[i + 1].word}",
                            startMs = words[i].startMs,
                            endMs = words[i + 1].endMs,
                            isDefinite = true
                        )
                    )
                }
            }
        }

        // 4. Restarts (words ending in hyphen or sequence repeated after a pause)
        for (i in 0 until n) {
            if (words[i].word.endsWith('-')) {
                items.add(
                    DisfluencyItem(
                        type = DisfluencyType.RESTART,
                        text = words[i].word,
                        startMs = words[i].startMs,
                        endMs = words[i].endMs,
                        isDefinite = true
                    )
                )
            }
        }

        val fillersCount = items.count { it.type == DisfluencyType.FILLER_UNAMBIGUOUS }
        val possibleFillersCount = items.count { it.type == DisfluencyType.FILLER_CONTEXT_DEPENDENT }
        val repetitionsCount = items.count { it.type == DisfluencyType.REPETITION }
        val restartsCount = items.count { it.type == DisfluencyType.RESTART }

        val fillersPerMinute = if (totalDurationSec > 0.0) (fillersCount / (totalDurationSec / 60.0)) else 0.0
        val fillersPer100Words = if (words.isNotEmpty()) (fillersCount.toDouble() / words.size) * 100.0 else 0.0

        val limitations = mutableListOf<String>()
        var confidence = MetricConfidence.HIGH

        if (isShortSpeech) {
            confidence = MetricConfidence.LOW
            limitations.add("Speech duration is under 20 seconds; fluency metrics have reduced confidence.")
        }
        if (!capabilities.keepsFillers) {
            confidence = MetricConfidence.LOW
            limitations.add("Speech recognizer does not reliably retain filler words ('um', 'uh'); filler count may be underestimated.")
        }

        val metrics = FluencyMetrics(
            fillersCount = fillersCount,
            possibleFillersCount = possibleFillersCount,
            repetitionsCount = repetitionsCount,
            restartsCount = restartsCount,
            fillersPerMinute = fillersPerMinute,
            fillersPer100Words = fillersPer100Words,
            items = items
        )

        return Measured(
            value = metrics,
            confidence = confidence,
            limitations = limitations
        )
    }

    private fun computeAcoustics(
        pcm: ShortArray,
        sampleRate: Int,
        speechSegments: List<SpeechSegment>,
        words: List<AsrWord>,
        isShortSpeech: Boolean,
        pitchFrames: List<PitchFrame>,
        dbfsFrames: List<Double>
    ): Measured<AcousticMetrics> {
        // YIN Pitch
        val pitchEstimator = YinPitchEstimator(sampleRate = sampleRate)
        val pitchMetrics = pitchEstimator.computeMetrics(pitchFrames)

        // RMS Loudness
        val loudnessEstimator = RmsLoudnessEstimator(sampleRate = sampleRate)

        // Create speech mask matching frame boundaries (40ms frame, 10ms hop)
        val speechMask = dbfsFrames.indices.map { frameIdx ->
            val frameTimeMs = (frameIdx * loudnessEstimator.hopDurationMs).toLong()
            speechSegments.any { frameTimeMs in it.startMs..it.endMs }
        }
        val loudnessMetrics = loudnessEstimator.computeMetrics(dbfsFrames, speechMask)

        // Rhythm: mean duration and CV of speech segments
        val segmentDurations = speechSegments.map { (it.endMs - it.startMs).toDouble() }
        val (rhythmMean, rhythmCv) = if (segmentDurations.isNotEmpty()) {
            val mean = segmentDurations.average()
            val variance = segmentDurations.sumOf { (it - mean).pow(2) } / segmentDurations.size
            val stdDev = sqrt(variance)
            val cv = if (mean > 0.0) stdDev / mean else 0.0
            Pair(mean, cv)
        } else {
            Pair(0.0, 0.0)
        }

        // Intonation slope over final 500 ms of sentences
        val sentenceIntonations = computeSentenceIntonations(words, pitchFrames, pitchEstimator.hopDurationMs)

        val limitations = mutableListOf<String>()
        limitations.add("Phone microphones are uncalibrated; loudness is relative within this device.")

        var confidence = MetricConfidence.HIGH
        if (isShortSpeech) {
            confidence = MetricConfidence.LOW
            limitations.add("Speech duration is under 20 seconds; acoustic metrics have reduced confidence.")
        }

        val metrics = AcousticMetrics(
            pitch = pitchMetrics,
            loudness = loudnessMetrics,
            rhythmMeanDurationMs = rhythmMean,
            rhythmDurationCv = rhythmCv,
            sentenceIntonations = sentenceIntonations
        )

        return Measured(
            value = metrics,
            confidence = confidence,
            limitations = limitations
        )
    }

    private fun computeSentenceIntonations(
        words: List<AsrWord>,
        pitchFrames: List<PitchFrame>,
        hopDurationMs: Double
    ): List<SentenceIntonation> {
        val sentences = mutableListOf<SentenceIntonation>()
        var sentenceWords = mutableListOf<AsrWord>()
        var sentenceIndex = 0

        for (word in words) {
            sentenceWords.add(word)
            if (word.word.endsWith('.') || word.word.endsWith('?') || word.word.endsWith('!')) {
                val endMs = word.endMs
                val windowStartMs = (endMs - 500L).coerceAtLeast(0L)
                val sentenceText = sentenceWords.joinToString(" ") { it.word }

                // Find pitch frames in [windowStartMs, endMs]
                val frameIndices = pitchFrames.indices.filter { idx ->
                    val frameTime = (idx * hopDurationMs).toLong()
                    frameTime in windowStartMs..endMs && pitchFrames[idx].isVoiced && pitchFrames[idx].f0Hz != null
                }

                if (frameIndices.size >= 3) {
                    // Linear regression slope of F0 over time (Hz / s)
                    val times = frameIndices.map { (it * hopDurationMs) / 1000.0 }
                    val f0s = frameIndices.map { pitchFrames[it].f0Hz!! }

                    val meanTime = times.average()
                    val meanF0 = f0s.average()

                    var numerator = 0.0
                    var denominator = 0.0
                    for (i in times.indices) {
                        val dt = times[i] - meanTime
                        numerator += dt * (f0s[i] - meanF0)
                        denominator += dt * dt
                    }

                    val slope = if (denominator > 0.0) numerator / denominator else 0.0
                    val label = when {
                        slope > 15.0 -> IntonationSlope.RISING
                        slope < -15.0 -> IntonationSlope.FALLING
                        else -> IntonationSlope.FLAT
                    }

                    sentences.add(
                        SentenceIntonation(
                            sentenceIndex = sentenceIndex++,
                            sentenceText = sentenceText,
                            endMs = endMs,
                            slopeHzPerSec = slope,
                            label = label
                        )
                    )
                }

                sentenceWords = mutableListOf()
            }
        }

        return sentences
    }

    private fun generateObservations(
        pace: PaceMetrics,
        pauses: PauseMetrics,
        fluency: FluencyMetrics,
        acoustics: AcousticMetrics,
        baseline: SpeechBaseline?,
        outObservations: MutableList<SpeechObservation>,
        outPositives: MutableList<String>,
        outImprovementAreas: MutableList<String>
    ) {
        // Pace feedback
        if (pace.overallWpm in 120.0..160.0) {
            outPositives.add("Speaking pace is well-paced (${pace.overallWpm.roundToInt()} WPM).")
        } else if (pace.overallWpm > 180.0) {
            outImprovementAreas.add("Pace is rapid (${pace.overallWpm.roundToInt()} WPM); consider moderating speed.")
        } else if (pace.overallWpm < 100.0 && pace.overallWpm > 0.0) {
            outImprovementAreas.add("Pace is measured (${pace.overallWpm.roundToInt()} WPM).")
        }

        if (pace.paceConsistencyCv in 0.01..0.25) {
            outPositives.add("Pace is steady and consistent across speaking intervals.")
        }

        // Pause feedback
        val naturalPauses = pauses.pauses.count { it.classification == PauseClassification.NATURAL }
        if (naturalPauses > 0) {
            outPositives.add("Natural pausing observed at sentence boundaries.")
        }

        val hesitationCount = pauses.pauses.count { it.classification == PauseClassification.HESITATION }
        val unnecessaryCount = pauses.pauses.count { it.classification == PauseClassification.POSSIBLY_UNNECESSARY }

        if (baseline != null && baseline.hasEstablishedBaseline) {
            val pauseBaseline = baseline.pausesPerMinute?.median ?: 10.0
            if (pauses.pausesPerMinute > pauseBaseline * 1.5) {
                outImprovementAreas.add("Pause frequency (${pauses.pausesPerMinute.roundToInt()}/min) is higher than your personal baseline.")
            }
        } else {
            if (hesitationCount >= 3) {
                outImprovementAreas.add("Frequent within-sentence hesitation pauses observed.")
            }
        }

        // Fluency feedback
        if (fluency.fillersCount == 0 && fluency.repetitionsCount == 0) {
            outPositives.add("Fluent delivery with zero filler words or repetitions detected.")
        } else if (fluency.fillersCount > 0) {
            outImprovementAreas.add("${fluency.fillersCount} filler words detected (${String.format("%.1f", fluency.fillersPerMinute)} per minute).")
        }

        if (fluency.repetitionsCount > 0) {
            outImprovementAreas.add("${fluency.repetitionsCount} word repetition(s) detected.")
        }

        // Timestamped observations for specific events
        for (pause in pauses.pauses) {
            if (pause.classification == PauseClassification.HESITATION) {
                outObservations.add(
                    SpeechObservation(
                        startMs = pause.startMs,
                        endMs = pause.endMs,
                        kind = ObservationKind.IMPROVEMENT_AREA,
                        metricKey = "pause.hesitation",
                        text = "Hesitation pause (${pause.durationMs} ms)"
                    )
                )
            } else if (pause.classification == PauseClassification.THINKING && pause.durationMs >= 1500L) {
                outObservations.add(
                    SpeechObservation(
                        startMs = pause.startMs,
                        endMs = pause.endMs,
                        kind = ObservationKind.INFO,
                        metricKey = "pause.thinking",
                        text = "Thinking pause (${pause.durationMs} ms)"
                    )
                )
            }
        }

        for (item in fluency.items) {
            val kind = if (item.isDefinite) ObservationKind.IMPROVEMENT_AREA else ObservationKind.INFO
            val label = when (item.type) {
                DisfluencyType.FILLER_UNAMBIGUOUS -> "Filler word: \"${item.text}\""
                DisfluencyType.FILLER_CONTEXT_DEPENDENT -> "Possible filler: \"${item.text}\""
                DisfluencyType.REPETITION -> "Repetition: \"${item.text}\""
                DisfluencyType.RESTART -> "Restart: \"${item.text}\""
            }
            outObservations.add(
                SpeechObservation(
                    startMs = item.startMs,
                    endMs = item.endMs,
                    kind = kind,
                    metricKey = "fluency.${item.type.name.lowercase()}",
                    text = label
                )
            )
        }
    }

    private fun calculateSegmentLoudnessDbfs(segment: SpeechSegment, pcm: ShortArray, sampleRate: Int): Double {
        val startSample = ((segment.startMs * sampleRate) / 1000).toInt().coerceIn(0, pcm.size)
        val endSample = ((segment.endMs * sampleRate) / 1000).toInt().coerceIn(startSample, pcm.size)
        val len = endSample - startSample
        if (len <= 0) return -100.0

        var sumSquares = 0.0
        for (i in startSample until endSample) {
            val norm = pcm[i].toDouble() / 32768.0
            sumSquares += norm * norm
        }
        val rms = sqrt(sumSquares / len)
        if (rms <= 1e-5) return -100.0
        return (20.0 * kotlin.math.log10(rms)).coerceIn(-100.0, 0.0)
    }

    private fun cleanWord(word: String): String {
        return word.lowercase().trim().trimEnd('.', '?', '!', ',', ';', ':')
    }

    private fun isPrecedingTerminal(word: String): Boolean {
        return word.endsWith('.') || word.endsWith('?') || word.endsWith('!')
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
