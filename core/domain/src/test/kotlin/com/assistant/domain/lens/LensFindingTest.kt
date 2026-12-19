package com.assistant.domain.lens

import com.assistant.domain.speech.metrics.MetricConfidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LensFindingTest {

    private fun tendency(check: TendencyCheck, readAloudId: String? = null) = LanguageTendency(
        id = "t_${check.name.lowercase()}", title = "Title", description = "What it is.", whyItMatters = "Why.",
        check = check, drill = "Say the pairs slowly.", readAloudId = readAloudId,
        relatedDimensions = if (check == TendencyCheck.AI_LANGUAGE) listOf("grammar") else emptyList(), sources = listOf("A source.")
    )

    private fun finding(check: TendencyCheck, status: TendencyStatus, readAloudId: String? = null) =
        LensFindings.of(LensItem(tendency(check, readAloudId), status))

    @Test
    fun aReadAloudResultBelowTheLimitIsAPossibleInfluenceWithLowConfidenceBecauseTheCheckIsUnvalidated() {
        val f = finding(
            TendencyCheck.READ_ALOUD,
            TendencyStatus.ReadAloudChecked(0.4, 30, 12, mayAffectUnderstanding = true, oftenNotHeard = listOf("thin")),
            readAloudId = "read_aloud_th"
        )
        assertEquals(PossibleInfluence.POSSIBLE, f.influence)
        // Even after twelve readings: the proxy is not validated on Indian English.
        assertEquals(MetricConfidence.LOW, f.confidence)
        assertEquals(ConfidenceReason.UNVALIDATED_PROXY, f.confidenceReason)
        assertEquals("Say the pairs slowly.", f.suggestedExercise)
        assertEquals("read_aloud_th", f.readAloudId)
    }

    @Test
    fun aReadAloudResultAboveTheLimitIsNotIndicated() {
        val f = finding(TendencyCheck.READ_ALOUD, TendencyStatus.ReadAloudChecked(0.9, 30, 3, false, emptyList()))
        assertEquals(PossibleInfluence.NOT_INDICATED, f.influence)
    }

    @Test
    fun anAiHintIsAtMostAPossibilityWithLowConfidence() {
        val relates = finding(TendencyCheck.AI_LANGUAGE, TendencyStatus.AiHint(mapOf("grammar" to 2.8), mayRelate = true))
        val not = finding(TendencyCheck.AI_LANGUAGE, TendencyStatus.AiHint(mapOf("grammar" to 4.1), mayRelate = false))
        assertEquals(PossibleInfluence.POSSIBLE, relates.influence)
        assertEquals(PossibleInfluence.NOT_INDICATED, not.influence)
        assertEquals(MetricConfidence.LOW, relates.confidence)
        assertEquals(ConfidenceReason.AI_OPINION, relates.confidenceReason)
    }

    @Test
    fun rhythmIsShownButNeverJudgedAndNeverHighConfidence() {
        val f = finding(TendencyCheck.RHYTHM, TendencyStatus.RhythmChecked(55.0, 45.0, 8, MetricConfidence.HIGH, 54.0, 56.0))
        assertEquals(PossibleInfluence.NOT_JUDGED, f.influence)
        assertEquals(MetricConfidence.MEDIUM, f.confidence)
    }

    @Test
    fun withoutEvidenceTheInfluenceIsUnknownAndThereIsNoConfidence() {
        listOf(
            finding(TendencyCheck.READ_ALOUD, TendencyStatus.NotEnoughData(1, 2)),
            finding(TendencyCheck.EXPLAINED_ONLY, TendencyStatus.ExplainedOnly)
        ).forEach { f ->
            assertEquals(PossibleInfluence.UNKNOWN, f.influence)
            assertNull(f.confidence)
            assertEquals(ConfidenceReason.NO_EVIDENCE, f.confidenceReason)
        }
    }

    @Test
    fun noFindingIsEverHighConfidence() {
        val statuses = listOf(
            TendencyCheck.READ_ALOUD to TendencyStatus.ReadAloudChecked(0.1, 100, 50, true, emptyList()),
            TendencyCheck.AI_LANGUAGE to TendencyStatus.AiHint(mapOf("grammar" to 1.0), true),
            TendencyCheck.RHYTHM to TendencyStatus.RhythmChecked(60.0, 40.0, 10, MetricConfidence.HIGH, null, null)
        )
        assertTrue(statuses.all { (check, status) -> finding(check, status).confidence != MetricConfidence.HIGH })
    }

    @Test
    fun possibleInfluencesAreListedFirstAndTheRestKeepProfileOrder() {
        val profile = LanguageProfile(
            "lens_te", "te", "1.0.0", "About.",
            listOf(tendency(TendencyCheck.RHYTHM), tendency(TendencyCheck.EXPLAINED_ONLY), tendency(TendencyCheck.AI_LANGUAGE))
        )
        val report = LensReport(
            profile,
            listOf(
                LensItem(profile.tendencies[0], TendencyStatus.NotEnoughData(0, 2)),
                LensItem(profile.tendencies[1], TendencyStatus.ExplainedOnly),
                LensItem(profile.tendencies[2], TendencyStatus.AiHint(mapOf("grammar" to 2.0), true))
            )
        )
        assertEquals(
            listOf(TendencyCheck.AI_LANGUAGE, TendencyCheck.RHYTHM, TendencyCheck.EXPLAINED_ONLY),
            LensFindings.of(report).map { it.item.tendency.check }
        )
    }
}
