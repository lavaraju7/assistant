package com.assistant.domain.lens

import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.RhythmMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LensTest {

    private fun tendency(id: String, check: TendencyCheck, readAloudId: String? = null, related: List<String> = emptyList()) =
        LanguageTendency(
            id = id, title = "Title $id", description = "What it is.", whyItMatters = "May make some words harder to understand.",
            check = check, drill = "Practise it.", readAloudId = readAloudId, relatedDimensions = related,
            sources = listOf("Author, A. (2006). A paper. A journal 1(1), 1-2.")
        )

    private val profile = LanguageProfile(
        id = "lens_te", languageCode = "te", version = "1.0.0", about = "Common patterns, not a description of you.",
        tendencies = listOf(
            tendency("rhythm", TendencyCheck.RHYTHM),
            tendency("th_sound", TendencyCheck.READ_ALOUD, readAloudId = "read_aloud_th"),
            tendency("articles", TendencyCheck.AI_LANGUAGE, related = listOf("grammar")),
            tendency("word_stress", TendencyCheck.EXPLAINED_ONLY)
        )
    )

    private fun invalid(p: LanguageProfile) = LanguageProfileValidator.validate(p) as LanguageProfileValidation.Invalid

    @Test
    fun theAiDimensionKeysAreThoseOfTheAiTendenciesOnly() {
        assertEquals(setOf("grammar"), profile.aiDimensionKeys())
        assertEquals(emptySet<String>(), profile.copy(tendencies = profile.tendencies.filter { it.check != TendencyCheck.AI_LANGUAGE }).aiDimensionKeys())
    }

    // --- validator ---

    @Test
    fun aWellFormedProfileIsValid() {
        assertTrue(LanguageProfileValidator.validate(profile) is LanguageProfileValidation.Valid)
    }

    @Test
    fun theWordingRuleRejectsWrongAndAccent() {
        val wrong = profile.copy(tendencies = listOf(tendency("a", TendencyCheck.EXPLAINED_ONLY).copy(description = "This is wrong.")))
        val accent = profile.copy(about = "About your accent.")
        assertTrue(invalid(wrong).errors.any { "wording" in it })
        assertTrue(invalid(accent).errors.any { "wording" in it })
    }

    @Test
    fun theWordingRuleRejectsVerdictWordsButNotOrdinaryOnes() {
        listOf("A speech defect.", "An error in vowels.", "Common mistakes.", "Incorrect sounds.", "You mispronounce it.").forEach { text ->
            val p = profile.copy(tendencies = listOf(tendency("a", TendencyCheck.EXPLAINED_ONLY).copy(whyItMatters = text)))
            assertTrue(text, invalid(p).errors.any { "wording" in it })
        }
        val fine = profile.copy(tendencies = listOf(tendency("a", TendencyCheck.EXPLAINED_ONLY).copy(whyItMatters = "Listeners may hear another word.")))
        assertTrue(LanguageProfileValidator.validate(fine) is LanguageProfileValidation.Valid)
    }

    @Test
    fun everyTendencyNeedsACitationThatIsNotALink() {
        val none = profile.copy(tendencies = listOf(tendency("a", TendencyCheck.EXPLAINED_ONLY).copy(sources = emptyList())))
        val link = profile.copy(tendencies = listOf(tendency("a", TendencyCheck.EXPLAINED_ONLY).copy(sources = listOf("see https://example.org"))))
        assertTrue(invalid(none).errors.any { "source" in it })
        assertTrue(invalid(link).errors.any { "links" in it })
    }

    @Test
    fun checksMustBeWiredToSomethingTheAppHas() {
        val unknownReading = profile.copy(tendencies = listOf(tendency("a", TendencyCheck.READ_ALOUD, readAloudId = "read_aloud_zz")))
        val aiWithoutSkills = profile.copy(tendencies = listOf(tendency("a", TendencyCheck.AI_LANGUAGE)))
        val noProfileLanguage = profile.copy(languageCode = "kn")
        assertTrue(invalid(unknownReading).errors.any { "read-aloud" in it })
        assertTrue(invalid(aiWithoutSkills).errors.any { "skills" in it })
        assertTrue(invalid(noProfileLanguage).errors.any { "languageCode" in it })
    }

    @Test
    fun unknownJsonFieldsAreRejected() {
        val text = """{"id":"lens_te","languageCode":"te","version":"1.0.0","about":"x","tendencies":[],"extra":1}"""
        assertTrue(LanguageProfileValidator.parseAndValidate(text) is LanguageProfileValidation.Invalid)
    }

    // --- read-aloud check ---

    private val th = ReadAloudExercises.byId("read_aloud_th")!!

    @Test
    fun everyTargetWordHeardAsWrittenCountsInFull() {
        val result = ReadAloudCheck.check(th, th.text.split(" "))!!
        assertEquals(result.targetCount, result.heardCount)
        assertEquals(1.0, result.heardShare, 1e-9)
        assertTrue(result.notHeard.isEmpty())
    }

    @Test
    fun wordsHeardAsTheirPairAreNotHeardAsWritten() {
        val heard = th.text.replace("three thin", "tree tin").replace("Three, then", "Tree, then").split(" ")
        val result = ReadAloudCheck.check(th, heard)!!
        assertEquals(listOf("three", "thin", "three"), result.notHeard)
    }

    @Test
    fun noTranscriptIsNoEvidence() {
        assertNull(ReadAloudCheck.check(th, emptyList()))
    }

    @Test
    fun readAloudIdsAreHiddenExercises() {
        assertTrue(ReadAloudExercises.ALL.all { ReadAloudExercises.isReadAloudId(it.id) })
        assertTrue(ReadAloudExercises.ALL.all { ex -> ex.targetWords.all { it in ex.text.lowercase() } })
        assertEquals("read_aloud_w_v", ReadAloudExercises.byId("read_aloud_w_v")!!.asExercise().id)
    }

    // --- report ---

    private fun rhythm(npvi: Double, confidence: MetricConfidence = MetricConfidence.MEDIUM) =
        Measured(RhythmMetrics(npvi, 45.0, 50.0, 40.0, 50), confidence)

    private fun statusOf(report: LensReport, id: String) = report.items.first { it.tendency.id == id }.status

    @Test
    fun oneRecordingOrOneReadingIsNeverEnough() {
        val report = LensReportBuilder.build(
            profile,
            LensEvidence(listOf(rhythm(50.0)), mapOf("read_aloud_th" to listOf(ReadAloudResult(10, 2, emptyList()))), emptyList())
        )
        assertEquals(TendencyStatus.NotEnoughData(1, 2), statusOf(report, "rhythm"))
        assertEquals(TendencyStatus.NotEnoughData(1, 2), statusOf(report, "th_sound"))
        assertEquals(TendencyStatus.NotEnoughData(0, 1), statusOf(report, "articles"))
        assertEquals(TendencyStatus.ExplainedOnly, statusOf(report, "word_stress"))
    }

    @Test
    fun rhythmShowsTheMedianAndTrendAndIsNeverHigh() {
        val report = LensReportBuilder.build(
            profile, LensEvidence(listOf(rhythm(40.0), rhythm(44.0), rhythm(50.0), rhythm(60.0, MetricConfidence.LOW)), emptyMap(), emptyList())
        )
        val status = statusOf(report, "rhythm") as TendencyStatus.RhythmChecked
        assertEquals(47.0, status.medianNpvi, 1e-9)
        assertEquals(42.0, status.earlierNpvi!!, 1e-9)
        assertEquals(55.0, status.recentNpvi!!, 1e-9)
        assertEquals(MetricConfidence.LOW, status.confidence)
    }

    @Test
    fun readAloudMayAffectUnderstandingBelowSixtyPercentOverTwoReadings() {
        fun statusFor(vararg results: ReadAloudResult) = statusOf(
            LensReportBuilder.build(profile, LensEvidence(emptyList(), mapOf("read_aloud_th" to results.toList()), emptyList())),
            "th_sound"
        ) as TendencyStatus.ReadAloudChecked

        val low = statusFor(ReadAloudResult(10, 5, listOf("three", "thin")), ReadAloudResult(10, 6, listOf("three")))
        assertEquals(0.55, low.heardShare, 1e-9)
        assertTrue(low.mayAffectUnderstanding)
        assertEquals(listOf("three"), low.oftenNotHeard)

        val fine = statusFor(ReadAloudResult(10, 6, emptyList()), ReadAloudResult(10, 6, emptyList()))
        assertFalse(fine.mayAffectUnderstanding)
    }

    @Test
    fun aiHintsUseOnlyEstablishedSkills() {
        val skills = listOf(
            Skill("grammar", SkillCategory.COMMUNICATION, "Grammar", level = 3.0, isProvisional = false),
            Skill("vocabulary", SkillCategory.COMMUNICATION, "Vocabulary", level = 2.0, isProvisional = false)
        )
        val status = statusOf(LensReportBuilder.build(profile, LensEvidence(emptyList(), emptyMap(), skills)), "articles") as TendencyStatus.AiHint
        assertEquals(mapOf("grammar" to 3.0), status.levels)
        assertTrue(status.mayRelate)

        val provisional = listOf(Skill("grammar", SkillCategory.COMMUNICATION, "Grammar", level = 2.0, isProvisional = true))
        assertEquals(
            TendencyStatus.NotEnoughData(0, 1),
            statusOf(LensReportBuilder.build(profile, LensEvidence(emptyList(), emptyMap(), provisional)), "articles")
        )
    }
}
