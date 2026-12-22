package com.assistant.domain.evaluation

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EvaluationValidatorTest {

    private val allowedDimensions = setOf(
        "articulation", "logical_structure", "clarity", "conciseness",
        "storytelling", "sentence_construction", "vocabulary", "grammar",
        "transitions", "explanation_quality"
    )

    private val allowedExercises = setOf(
        "ex-pyramid-structure", "ex-concise-summary", "ex-star-narrative",
        "ex-technical-breakdown", "ex-persuasive-transition"
    )

    private val sampleUserAnswer = """
        When building our offline first mobile architecture, we encountered severe memory pressure during ASR model loading.
        Specifically, the native model allocated two gigabytes of contiguous heap, causing the operating system to send low memory warnings.
        To resolve this, we implemented an explicit residency manager that ensures only one heavy model is resident in memory at any given time.
        As a result, background unloads completed in under one hundred milliseconds and memory available stayed rock solid above three gigabytes.
    """.trimIndent()

    private val validJson = """
        {
          "dimensions": [
            {
              "key": "logical_structure",
              "band": 4,
              "evidence": ["To resolve this, we implemented an explicit residency manager"],
              "rationale": "Clear problem-solution progression with quantified results."
            },
            {
              "key": "clarity",
              "band": 4,
              "evidence": ["the native model allocated two gigabytes of contiguous heap"],
              "rationale": "Precise technical explanation of the memory bottleneck."
            }
          ],
          "strengths": [
            {
              "point": "Clear cause-and-effect explanation of the architectural bottleneck.",
              "evidence": "causing the operating system to send low memory warnings"
            }
          ],
          "problems": [
            {
              "point": "Slightly wordy phrasing around model allocation details.",
              "evidence": "allocated two gigabytes of contiguous heap",
              "impact": "Slows pacing and listener absorption.",
              "suggestion": "State the allocation size directly before the effect."
            }
          ],
          "improved_example": {
            "original": "causing the operating system to send low memory warnings",
            "improved": "triggering immediate OS low-memory alerts"
          },
          "exercise_id": "ex-concise-summary",
          "not_assessable": ["storytelling", "sentence_construction", "vocabulary", "grammar", "transitions", "explanation_quality", "articulation", "conciseness"]
        }
    """.trimIndent()

    @Test
    fun testValidEvaluationReportPasses() {
        val result = EvaluationValidator.parseAndValidate(
            jsonString = validJson,
            userAnswer = sampleUserAnswer,
            allowedDimensionKeys = allowedDimensions,
            allowedExerciseIds = allowedExercises
        )

        assertTrue("Expected valid report but got: $result", result is EvaluationValidationResult.Valid)
        val valid = (result as EvaluationValidationResult.Valid).report
        assertEquals(2, valid.dimensions.size)
        assertEquals(4, valid.dimensions[0].band)
        assertEquals("ex-concise-summary", valid.exerciseId)
        assertTrue(valid.notAssessable.contains("storytelling"))

        val evidence = EvaluationValidator.extractAllEvidence(valid)
        assertTrue(evidence.isNotEmpty())
        assertTrue(evidence.contains("To resolve this, we implemented an explicit residency manager"))
    }

    @Test
    fun testIncompleteDimensionCoverageRejected() {
        // Same as validJson but omits "articulation" from both dimensions and not_assessable:
        // a model that silently drops a rubric dimension must be rejected and retried, per
        // ARCHITECTURE.md section 17 decision 10 (found during M5 Task 6 golden-set testing,
        // where this silent omission made the within-one-band metric unreliable).
        val incompleteJson = """
            {
              "dimensions": [
                {
                  "key": "logical_structure",
                  "band": 4,
                  "evidence": ["To resolve this, we implemented an explicit residency manager"],
                  "rationale": "Clear problem-solution progression with quantified results."
                },
                {
                  "key": "clarity",
                  "band": 4,
                  "evidence": ["the native model allocated two gigabytes of contiguous heap"],
                  "rationale": "Precise technical explanation of the memory bottleneck."
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-summary",
              "not_assessable": ["storytelling", "sentence_construction", "vocabulary", "grammar", "transitions", "explanation_quality"]
            }
        """.trimIndent()

        val result = EvaluationValidator.parseAndValidate(
            jsonString = incompleteJson,
            userAnswer = sampleUserAnswer,
            allowedDimensionKeys = allowedDimensions,
            allowedExerciseIds = allowedExercises
        )

        assertTrue("Expected Invalid result but got: $result", result is EvaluationValidationResult.Invalid)
        val errors = (result as EvaluationValidationResult.Invalid).errors
        assertTrue(
            "Expected a missing-coverage error for 'articulation', got: $errors",
            errors.any { it.field == "dimensions" && it.message.contains("articulation") }
        )
    }

    @Test
    fun testFabricatedQuoteRejected() {
        // Evidence string "We completely rewrote the JVM garbage collector" was never said in answer
        val fabricatedQuoteJson = """
            {
              "dimensions": [
                {
                  "key": "clarity",
                  "band": 3,
                  "evidence": ["We completely rewrote the JVM garbage collector"],
                  "rationale": "Technical assertion."
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-summary",
              "not_assessable": []
            }
        """.trimIndent()

        val result = EvaluationValidator.parseAndValidate(
            jsonString = fabricatedQuoteJson,
            userAnswer = sampleUserAnswer,
            allowedDimensionKeys = allowedDimensions,
            allowedExerciseIds = allowedExercises
        )

        assertTrue(result is EvaluationValidationResult.Invalid)
        val errors = (result as EvaluationValidationResult.Invalid).errors
        assertTrue(errors.any { it.message.contains("Fabricated quote") })
    }

    @Test
    fun testOutOfRangeBandScoreRejected() {
        // Band 6 and Band 0 are invalid
        val invalidBandJson = """
            {
              "dimensions": [
                {
                  "key": "clarity",
                  "band": 6,
                  "evidence": ["the native model allocated two gigabytes of contiguous heap"],
                  "rationale": "Above band 5"
                },
                {
                  "key": "conciseness",
                  "band": 0,
                  "evidence": ["background unloads completed in under one hundred milliseconds"],
                  "rationale": "Below band 1"
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-summary",
              "not_assessable": []
            }
        """.trimIndent()

        val result = EvaluationValidator.parseAndValidate(
            jsonString = invalidBandJson,
            userAnswer = sampleUserAnswer,
            allowedDimensionKeys = allowedDimensions,
            allowedExerciseIds = allowedExercises
        )

        assertTrue(result is EvaluationValidationResult.Invalid)
        val errors = (result as EvaluationValidationResult.Invalid).errors
        assertEquals(2, errors.count { it.message.contains("integer between 1 and 5") })
    }

    @Test
    fun testUnknownDimensionKeyRejected() {
        // "emotional_resonance" is not in allowed rubric dimensions
        val unknownDimJson = """
            {
              "dimensions": [
                {
                  "key": "emotional_resonance",
                  "band": 3,
                  "evidence": ["When building our offline first mobile architecture"],
                  "rationale": "Unknown dimension"
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-summary",
              "not_assessable": []
            }
        """.trimIndent()

        val result = EvaluationValidator.parseAndValidate(
            jsonString = unknownDimJson,
            userAnswer = sampleUserAnswer,
            allowedDimensionKeys = allowedDimensions,
            allowedExerciseIds = allowedExercises
        )

        assertTrue(result is EvaluationValidationResult.Invalid)
        val errors = (result as EvaluationValidationResult.Invalid).errors
        assertTrue(errors.any { it.message.contains("Unknown dimension key 'emotional_resonance'") })
    }

    @Test
    fun testWholeAnswerRewriteIsDroppedAndTheScoresKept() {
        // Improved example replaces the entire answer rather than a single passage (violates F4.3)
        val wholeAnswerRewriteJson = """
            {
              "dimensions": [
                {
                  "key": "conciseness",
                  "band": 2,
                  "evidence": ["When building our offline first mobile architecture"],
                  "rationale": "Needs whole rewrite"
                }
              ],
              "strengths": [],
              "problems": [],
              "improved_example": {
                "original": "$sampleUserAnswer",
                "improved": "We hit ASR memory limits on mobile, so we built a residency manager ensuring only one model is loaded at once, keeping available RAM above 3 GB."
              },
              "exercise_id": "ex-concise-summary",
              "not_assessable": ["articulation", "logical_structure", "clarity", "storytelling", "sentence_construction", "vocabulary", "grammar", "transitions", "explanation_quality"]
            }
        """.trimIndent()

        val result = EvaluationValidator.parseAndValidate(
            jsonString = wholeAnswerRewriteJson,
            userAnswer = sampleUserAnswer,
            allowedDimensionKeys = allowedDimensions,
            allowedExerciseIds = allowedExercises
        )

        val report = (result as EvaluationValidationResult.Valid).report
        assertEquals(null, report.improvedExample)
        assertEquals(listOf(2), report.dimensions.map { it.band })
    }

    @Test
    fun testUnknownExerciseIdRejected() {
        val unknownExJson = """
            {
              "dimensions": [
                {
                  "key": "clarity",
                  "band": 3,
                  "evidence": ["When building our offline first mobile architecture"],
                  "rationale": "Clarity comment"
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-non-existent-drill",
              "not_assessable": []
            }
        """.trimIndent()

        val result = EvaluationValidator.parseAndValidate(
            jsonString = unknownExJson,
            userAnswer = sampleUserAnswer,
            allowedDimensionKeys = allowedDimensions,
            allowedExerciseIds = allowedExercises
        )

        assertTrue(result is EvaluationValidationResult.Invalid)
        val errors = (result as EvaluationValidationResult.Invalid).errors
        assertTrue(errors.any { it.message.contains("Unknown exercise id 'ex-non-existent-drill'") })
    }

    @Test
    fun testDuplicateDimensionKeysRejected() {
        val dupDimJson = """
            {
              "dimensions": [
                {
                  "key": "clarity",
                  "band": 3,
                  "evidence": ["When building our offline first mobile architecture"],
                  "rationale": "First clarity"
                },
                {
                  "key": "clarity",
                  "band": 4,
                  "evidence": ["the native model allocated two gigabytes of contiguous heap"],
                  "rationale": "Second clarity"
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-summary",
              "not_assessable": []
            }
        """.trimIndent()

        val result = EvaluationValidator.parseAndValidate(
            jsonString = dupDimJson,
            userAnswer = sampleUserAnswer,
            allowedDimensionKeys = allowedDimensions,
            allowedExerciseIds = allowedExercises
        )

        assertTrue(result is EvaluationValidationResult.Invalid)
        val errors = (result as EvaluationValidationResult.Invalid).errors
        assertTrue(errors.any { it.message.contains("Duplicate dimension key 'clarity'") })
    }

    @Test
    fun testDimensionMarkedBothScoredAndNotAssessableRejected() {
        val conflictJson = """
            {
              "dimensions": [
                {
                  "key": "clarity",
                  "band": 3,
                  "evidence": ["When building our offline first mobile architecture"],
                  "rationale": "Scored clarity"
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-summary",
              "not_assessable": ["clarity"]
            }
        """.trimIndent()

        val result = EvaluationValidator.parseAndValidate(
            jsonString = conflictJson,
            userAnswer = sampleUserAnswer,
            allowedDimensionKeys = allowedDimensions,
            allowedExerciseIds = allowedExercises
        )

        assertTrue(result is EvaluationValidationResult.Invalid)
        val errors = (result as EvaluationValidationResult.Invalid).errors
        assertTrue(errors.any { it.message.contains("cannot be both scored and marked not_assessable") })
    }

    @Test
    fun testForbiddenPsychologicalTermsRejected() {
        // Model attempts to diagnose user's confidence / nervous state (violates Hard Rule 7 & F6.9)
        val psychologicalJson = """
            {
              "dimensions": [
                {
                  "key": "clarity",
                  "band": 2,
                  "evidence": ["When building our offline first mobile architecture"],
                  "rationale": "The speaker sounded very nervous and lacked confidence in their technical delivery."
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-summary",
              "not_assessable": []
            }
        """.trimIndent()

        val result = EvaluationValidator.parseAndValidate(
            jsonString = psychologicalJson,
            userAnswer = sampleUserAnswer,
            allowedDimensionKeys = allowedDimensions,
            allowedExerciseIds = allowedExercises
        )

        assertTrue(result is EvaluationValidationResult.Invalid)
        val errors = (result as EvaluationValidationResult.Invalid).errors
        assertTrue(errors.any { it.message.contains("forbidden psychological/personality term") })
    }

    @Test
    fun testUnknownJsonSchemaPropertyRejected() {
        // Unknown property "hallucinated_field" violates closed schema
        val unknownPropJson = """
            {
              "dimensions": [],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-summary",
              "not_assessable": [],
              "hallucinated_field": "extra data"
            }
        """.trimIndent()

        val result = EvaluationValidator.parseAndValidate(
            jsonString = unknownPropJson,
            userAnswer = sampleUserAnswer,
            allowedDimensionKeys = allowedDimensions,
            allowedExerciseIds = allowedExercises
        )

        assertTrue(result is EvaluationValidationResult.Invalid)
        val errors = (result as EvaluationValidationResult.Invalid).errors
        assertTrue(errors.any { it.field == "schema" })
    }

    @Test
    fun testDerivedConfidenceCalculation() {
        // Rule 1: < 40 words -> LOW
        assertEquals(
            AssessmentConfidence.LOW,
            computeAssessmentConfidence(answerWordCount = 35, asrConfidenceLow = false, notAssessableCount = 0, totalDimensionsCount = 10)
        )

        // Rule 2: ASR confidence low -> LOW
        assertEquals(
            AssessmentConfidence.LOW,
            computeAssessmentConfidence(answerWordCount = 80, asrConfidenceLow = true, notAssessableCount = 0, totalDimensionsCount = 10)
        )

        // Rule 3: > 1/3 dimensions not assessable (4/10 > 3.33) -> LOW
        assertEquals(
            AssessmentConfidence.LOW,
            computeAssessmentConfidence(answerWordCount = 80, asrConfidenceLow = false, notAssessableCount = 4, totalDimensionsCount = 10)
        )

        // Standard adequate evaluation -> MEDIUM
        assertEquals(
            AssessmentConfidence.MEDIUM,
            computeAssessmentConfidence(answerWordCount = 80, asrConfidenceLow = false, notAssessableCount = 2, totalDimensionsCount = 10)
        )
    }

    @Test
    fun testEvaluationSchemaAndGrammarGenerator() {
        val schema = EvaluationSchemaGenerator.generateJsonSchema(
            allowedDimensionKeys = allowedDimensions.toList(),
            allowedExerciseIds = allowedExercises.toList()
        )
        assertTrue(schema.contains("articulation"))
        assertTrue(schema.contains("ex-concise-summary"))
        assertTrue(schema.contains("\"minimum\":1"))
        assertTrue(schema.contains("\"maximum\":5"))

        // Ensure schema is valid JSON
        val parsed = Json.parseToJsonElement(schema)
        assertTrue(parsed is kotlinx.serialization.json.JsonObject)

        val grammar = EvaluationSchemaGenerator.generateGbnfGrammar(
            allowedDimensionKeys = allowedDimensions.toList(),
            allowedExerciseIds = allowedExercises.toList()
        )
        assertTrue(grammar.contains("root ::="))
        assertTrue(grammar.contains("ex-concise-summary"))
        assertTrue(grammar.contains("[1-5]"))
    }

    // Decision 37: unverified quotes are dropped, not the whole report.

    private fun reportWithImprovedPassage(original: String, improved: String) = """
        {
          "dimensions": [
            { "key": "clarity", "band": 4, "evidence": ["severe memory pressure"], "rationale": "Precise." }
          ],
          "strengths": [ { "point": "Kept.", "evidence": "severe memory pressure" } ],
          "problems": [],
          "improved_example": { "original": "$original", "improved": "$improved" },
          "exercise_id": "ex-concise-summary",
          "not_assessable": ["logical_structure", "storytelling", "sentence_construction", "vocabulary", "grammar", "transitions", "explanation_quality", "articulation", "conciseness"]
        }
    """.trimIndent()

    @Test
    fun anUnchangedImprovedPassageIsDroppedAndTheRestKept() {
        // Seen on device (golden-15): the model returned the passage itself, twice, and lost everything.
        val result = validate(reportWithImprovedPassage("severe memory pressure", "Severe  memory pressure"))

        val report = (result as EvaluationValidationResult.Valid).report
        assertEquals(null, report.improvedExample)
        assertEquals(listOf(4), report.dimensions.map { it.band })
        assertEquals(listOf("Kept."), report.strengths.map { it.point })
    }

    @Test
    fun aBlankOrPsychologicalImprovedPassageIsDroppedToo() {
        listOf(" ", "I was nervous about the memory pressure").forEach { improved ->
            val result = validate(reportWithImprovedPassage("severe memory pressure", improved))

            assertTrue("$improved: $result", result is EvaluationValidationResult.Valid)
            assertEquals(null, (result as EvaluationValidationResult.Valid).report.improvedExample)
        }
    }

    private fun validate(json: String) = EvaluationValidator.parseAndValidate(
        jsonString = json,
        userAnswer = sampleUserAnswer,
        allowedDimensionKeys = allowedDimensions,
        allowedExerciseIds = allowedExercises
    )

    private val restNotAssessable =
        """["storytelling", "sentence_construction", "vocabulary", "grammar", "transitions", "explanation_quality", "articulation", "conciseness"]"""

    @Test
    fun nearMissQuoteIsDroppedAndTheRestOfTheReportIsKept() {
        // Seen on device 2026-12-06: the model quoted "implement" where the answer said "implemented".
        val json = """
            {
              "dimensions": [
                {
                  "key": "logical_structure",
                  "band": 4,
                  "evidence": ["To resolve this, we implement an explicit residency manager", "As a result, background unloads completed"],
                  "rationale": "Problem then solution then result."
                },
                {
                  "key": "clarity",
                  "band": 4,
                  "evidence": ["the native model allocated two gigabytes of contiguous heap"],
                  "rationale": "Precise."
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-summary",
              "not_assessable": $restNotAssessable
            }
        """.trimIndent()

        val result = validate(json)

        assertTrue("Expected Valid but got $result", result is EvaluationValidationResult.Valid)
        val report = (result as EvaluationValidationResult.Valid).report
        val structure = report.dimensions.single { it.key == "logical_structure" }
        assertEquals(4, structure.band)
        assertEquals(listOf("As a result, background unloads completed"), structure.evidence)
    }

    @Test
    fun dimensionLeftWithoutVerbatimEvidenceBecomesNotAssessable() {
        val json = """
            {
              "dimensions": [
                {
                  "key": "logical_structure",
                  "band": 2,
                  "evidence": ["We completely rewrote the JVM garbage collector"],
                  "rationale": "Made up."
                },
                {
                  "key": "clarity",
                  "band": 4,
                  "evidence": ["the native model allocated two gigabytes of contiguous heap"],
                  "rationale": "Precise."
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-summary",
              "not_assessable": $restNotAssessable
            }
        """.trimIndent()

        val report = (validate(json) as EvaluationValidationResult.Valid).report

        assertEquals(listOf("clarity"), report.dimensions.map { it.key })
        assertTrue(report.notAssessable.contains("logical_structure"))
        assertTrue(EvaluationValidator.extractAllEvidence(report).none { it.contains("JVM") })
    }

    @Test
    fun strengthProblemAndExampleWithUnverifiedQuotesAreRemoved() {
        val json = """
            {
              "dimensions": [
                {
                  "key": "clarity",
                  "band": 4,
                  "evidence": ["the native model allocated two gigabytes of contiguous heap"],
                  "rationale": "Precise."
                }
              ],
              "strengths": [
                { "point": "Kept.", "evidence": "causing the operating system to send low memory warnings" },
                { "point": "Dropped.", "evidence": "Flawless grammatical control across complex sentences." }
              ],
              "problems": [
                { "point": "Dropped.", "evidence": "we rewrote everything", "impact": "x", "suggestion": "y" }
              ],
              "improved_example": { "original": "we fixed the heap quickly", "improved": "we fixed it" },
              "exercise_id": "ex-concise-summary",
              "not_assessable": ["logical_structure", "storytelling", "sentence_construction", "vocabulary", "grammar", "transitions", "explanation_quality", "articulation", "conciseness"]
            }
        """.trimIndent()

        val report = (validate(json) as EvaluationValidationResult.Valid).report

        assertEquals(listOf("Kept."), report.strengths.map { it.point })
        assertTrue(report.problems.isEmpty())
        assertEquals(null, report.improvedExample)
    }

    @Test
    fun otherErrorsStillRejectAndNameTheUnverifiedQuotesForTheRetry() {
        // Pruning never hides a psychological term (Hard Rule 7); the errors returned are the
        // original report's, so the retry prompt also hears about the bad quote.
        val json = """
            {
              "dimensions": [
                {
                  "key": "clarity",
                  "band": 4,
                  "evidence": ["the native model allocated two gigabytes of contiguous heap", "not in the answer at all"],
                  "rationale": "The speaker sounds confident."
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-summary",
              "not_assessable": ["logical_structure", "storytelling", "sentence_construction", "vocabulary", "grammar", "transitions", "explanation_quality", "articulation", "conciseness"]
            }
        """.trimIndent()

        val errors = (validate(json) as EvaluationValidationResult.Invalid).errors

        assertTrue(errors.any { it.message.contains("forbidden psychological") })
        assertTrue(errors.any { it.message.contains("Fabricated quote") })
    }
}
