package com.assistant.domain.evaluation

import com.assistant.domain.common.PsychologicalLanguage
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

data class EvaluationValidationError(
    val field: String,
    val message: String
)

sealed interface EvaluationValidationResult {
    data class Valid(val report: EvaluationReport) : EvaluationValidationResult
    data class Invalid(val errors: List<EvaluationValidationError>) : EvaluationValidationResult
}

/**
 * Strict validator for LLM evaluation reports conforming to ARCHITECTURE.md section 7,
 * docs/SPEC.md F4, F6.9, E4-E7, and Hard Rules 4, 7, and 9.
 *
 * Enforces:
 * 1. Strict closed schema matching (unknown JSON properties rejected).
 * 2. Band scores must be integers 1 to 5 (Amendment A5).
 * 3. Every dimension key must belong to the active rubric.
 * 4. Exercise ID must be among the supplied active pack exercise IDs.
 * 5. Every quoted evidence string must be found verbatim in the user's answer (case and whitespace normalized).
 * 6. Improved example rewrites a single passage, not the entire answer (F4.3).
 * 7. Zero psychological statements, personality judgments, or assessments of confidence/nervousness (Hard Rule 7 & F6.9).
 * 8. Every dimension in the active rubric must appear exactly once, either scored in `dimensions`
 *    or explicitly listed in `not_assessable` (see ARCHITECTURE.md section 17 decision 10). A model
 *    that silently omits a dimension produces an incomplete, unreliable report and must retry.
 */
object EvaluationValidator {

    private val strictJson = Json {
        ignoreUnknownKeys = false
        isLenient = false
    }

    fun parseAndValidate(
        jsonString: String,
        userAnswer: String,
        allowedDimensionKeys: Set<String>,
        allowedExerciseIds: Set<String>
    ): EvaluationValidationResult {
        val report = try {
            strictJson.decodeFromString<EvaluationReport>(jsonString)
        } catch (e: SerializationException) {
            val message = e.message ?: "Invalid evaluation report JSON"
            val field = if (message.contains("unknown", ignoreCase = true) || message.contains("unexpected", ignoreCase = true)) {
                "schema"
            } else {
                "json"
            }
            return EvaluationValidationResult.Invalid(
                listOf(EvaluationValidationError(field, "JSON parsing error: $message"))
            )
        } catch (e: Exception) {
            return EvaluationValidationResult.Invalid(
                listOf(EvaluationValidationError("json", "Failed to parse evaluation JSON: ${e.message}"))
            )
        }

        // Decision 37: a quote that is not in the answer costs only what rests on it, not the
        // whole report. If the pruned report still fails, or nothing scored is left, the original's
        // full error list is returned so the corrective retry prompt names every bad quote.
        // Decision 138: the same for an improved passage that breaks its own rules.
        val pruned = dropUnusableImprovedExample(dropUnverifiedQuotes(report, userAnswer), userAnswer)
        val prunedResult = validate(pruned, userAnswer, allowedDimensionKeys, allowedExerciseIds)
        val lostAllScores = pruned.dimensions.isEmpty() && report.dimensions.isNotEmpty()
        return if (prunedResult is EvaluationValidationResult.Valid && !lostAllScores) {
            prunedResult
        } else {
            validate(report, userAnswer, allowedDimensionKeys, allowedExerciseIds)
        }
    }

    /**
     * Removes every quote not found verbatim in [userAnswer] (decision 37), and what depends on it:
     * - a dimension keeps its verbatim quotes; one left with none (having cited some) moves to
     *   `not_assessable`, so its band is never stored without evidence;
     * - a strength or problem whose quote fails is removed;
     * - an improved example whose original fails is removed.
     * Every quote that survives is verbatim, so Hard Rule 4 holds. Nothing else is changed.
     */
    fun dropUnverifiedQuotes(report: EvaluationReport, userAnswer: String): EvaluationReport {
        val answerText = AnswerText(normalizeForEvidenceMatching(userAnswer))
        fun verbatim(quote: String): Boolean {
            val errors = mutableListOf<EvaluationValidationError>()
            validateEvidenceQuote("", quote, answerText, errors)
            return errors.isEmpty()
        }

        val keptDimensions = mutableListOf<DimensionScore>()
        val newlyNotAssessable = mutableListOf<String>()
        report.dimensions.forEach { dim ->
            val kept = dim.evidence.filter(::verbatim)
            if (dim.evidence.isNotEmpty() && kept.isEmpty()) {
                newlyNotAssessable.add(dim.key)
            } else {
                keptDimensions.add(dim.copy(evidence = kept))
            }
        }

        return report.copy(
            dimensions = keptDimensions,
            notAssessable = report.notAssessable + newlyNotAssessable,
            strengths = report.strengths.filter { verbatim(it.evidence) },
            problems = report.problems.filter { verbatim(it.evidence) },
            improvedExample = report.improvedExample?.takeIf { verbatim(it.original) }
        )
    }

    /** The rewrite is an extra: one that fails its rules is removed, never a reason to lose the scores. */
    private fun dropUnusableImprovedExample(report: EvaluationReport, userAnswer: String): EvaluationReport {
        val answerText = AnswerText(normalizeForEvidenceMatching(userAnswer))
        return report.copy(
            improvedExample = report.improvedExample?.takeIf { improvedExampleErrors(it, answerText).isEmpty() }
        )
    }

    fun validate(
        report: EvaluationReport,
        userAnswer: String,
        allowedDimensionKeys: Set<String>,
        allowedExerciseIds: Set<String>
    ): EvaluationValidationResult {
        val errors = mutableListOf<EvaluationValidationError>()
        val normalizedAnswer = normalizeForEvidenceMatching(userAnswer)
        val answerText = AnswerText(normalizedAnswer)

        // 1. Dimensions check
        val seenDimensions = mutableSetOf<String>()
        report.dimensions.forEachIndexed { index, dim ->
            val prefix = "dimensions[$index]"
            if (dim.key.isBlank()) {
                errors.add(EvaluationValidationError("$prefix.key", "Dimension key cannot be blank"))
            } else if (!allowedDimensionKeys.contains(dim.key)) {
                errors.add(EvaluationValidationError("$prefix.key", "Unknown dimension key '${dim.key}'. Allowed: $allowedDimensionKeys"))
            } else if (!seenDimensions.add(dim.key)) {
                errors.add(EvaluationValidationError("$prefix.key", "Duplicate dimension key '${dim.key}' in evaluation report"))
            }

            // Band check (1 to 5 per Amendment A5)
            if (dim.band !in 1..5) {
                errors.add(EvaluationValidationError("$prefix.band", "Band score for '${dim.key}' must be an integer between 1 and 5, was ${dim.band}"))
            }

            // Check evidence quotes for dimension
            dim.evidence.forEachIndexed { evIndex, quote ->
                validateEvidenceQuote("$prefix.evidence[$evIndex]", quote, answerText, errors)
            }

            // Check psychological terms in rationale
            checkForbiddenPsychologicalTerms("$prefix.rationale", dim.rationale, errors)
        }

        // 2. Not assessable check
        val seenNotAssessable = mutableSetOf<String>()
        report.notAssessable.forEachIndexed { index, key ->
            val prefix = "not_assessable[$index]"
            if (key.isBlank()) {
                errors.add(EvaluationValidationError(prefix, "Not assessable dimension key cannot be blank"))
            } else if (!allowedDimensionKeys.contains(key)) {
                errors.add(EvaluationValidationError(prefix, "Unknown not assessable dimension key '$key'. Allowed: $allowedDimensionKeys"))
            } else if (!seenNotAssessable.add(key)) {
                errors.add(EvaluationValidationError(prefix, "Duplicate not assessable dimension key '$key'"))
            } else if (seenDimensions.contains(key)) {
                errors.add(EvaluationValidationError(prefix, "Dimension '$key' cannot be both scored and marked not_assessable"))
            }
        }

        // 2b. Coverage check (decision 10): every rubric dimension must be scored or marked
        // not_assessable. A model that just omits a dimension produces a report that cannot be
        // compared against the rubric at all, and must be retried rather than silently accepted.
        val missingCoverage = (allowedDimensionKeys - seenDimensions - seenNotAssessable).sorted()
        if (missingCoverage.isNotEmpty()) {
            errors.add(
                EvaluationValidationError(
                    "dimensions",
                    "Missing coverage for rubric dimension(s): ${missingCoverage.joinToString(", ")}. " +
                        "Every dimension must appear either scored in 'dimensions' or listed in 'not_assessable'."
                )
            )
        }

        // 3. Exercise ID check
        if (report.exerciseId.isNullOrBlank()) {
            errors.add(EvaluationValidationError("exercise_id", "Exercise id must not be null or blank"))
        } else if (!allowedExerciseIds.contains(report.exerciseId)) {
            errors.add(EvaluationValidationError("exercise_id", "Unknown exercise id '${report.exerciseId}'. Allowed: $allowedExerciseIds"))
        }

        // 4. Strengths check
        report.strengths.forEachIndexed { index, strength ->
            val prefix = "strengths[$index]"
            if (strength.point.isBlank()) {
                errors.add(EvaluationValidationError("$prefix.point", "Strength point cannot be blank"))
            }
            checkForbiddenPsychologicalTerms("$prefix.point", strength.point, errors)
            validateEvidenceQuote("$prefix.evidence", strength.evidence, answerText, errors)
        }

        // 5. Problems check
        report.problems.forEachIndexed { index, problem ->
            val prefix = "problems[$index]"
            if (problem.point.isBlank()) {
                errors.add(EvaluationValidationError("$prefix.point", "Problem point cannot be blank"))
            }
            if (problem.impact.isBlank()) {
                errors.add(EvaluationValidationError("$prefix.impact", "Problem impact cannot be blank"))
            }
            if (problem.suggestion.isBlank()) {
                errors.add(EvaluationValidationError("$prefix.suggestion", "Problem suggestion cannot be blank"))
            }
            checkForbiddenPsychologicalTerms("$prefix.point", problem.point, errors)
            checkForbiddenPsychologicalTerms("$prefix.impact", problem.impact, errors)
            checkForbiddenPsychologicalTerms("$prefix.suggestion", problem.suggestion, errors)
            validateEvidenceQuote("$prefix.evidence", problem.evidence, answerText, errors)
        }

        // 6. Improved Example single passage rewrite check (F4.3)
        report.improvedExample?.let { errors.addAll(improvedExampleErrors(it, answerText)) }

        return if (errors.isEmpty()) {
            EvaluationValidationResult.Valid(report)
        } else {
            EvaluationValidationResult.Invalid(errors)
        }
    }

    private fun improvedExampleErrors(example: ImprovedExample, answerText: AnswerText): List<EvaluationValidationError> {
        val errors = mutableListOf<EvaluationValidationError>()
        val normalizedAnswer = answerText.normalized
        val answerWordCount = tokenizeWords(normalizedAnswer).size

        if (example.original.isBlank()) {
            errors.add(EvaluationValidationError("improved_example.original", "Original passage cannot be blank"))
        } else {
            validateEvidenceQuote("improved_example.original", example.original, answerText, errors)

            val normalizedOriginal = normalizeForEvidenceMatching(example.original)
            val originalWords = tokenizeWords(normalizedOriginal)
            val originalWordCount = originalWords.size

            // Check whole-answer rewrite:
            // If answer has >= 15 words and original covers all or >= 85% of words, or equals normalized answer
            if (answerWordCount >= 15 && (normalizedOriginal == normalizedAnswer || originalWordCount >= 0.85 * answerWordCount)) {
                errors.add(
                    EvaluationValidationError(
                        "improved_example",
                        "Improved example rewrites the entire answer ($originalWordCount/$answerWordCount words) rather than a single passage (F4.3)"
                    )
                )
            } else if (normalizedOriginal == normalizedAnswer && answerWordCount > 5) {
                errors.add(
                    EvaluationValidationError(
                        "improved_example",
                        "Improved example rewrites the entire answer rather than a single passage (F4.3)"
                    )
                )
            }
        }

        if (example.improved.isBlank()) {
            errors.add(EvaluationValidationError("improved_example.improved", "Improved passage cannot be blank"))
        } else if (normalizeForEvidenceMatching(example.improved) == normalizeForEvidenceMatching(example.original)) {
            errors.add(EvaluationValidationError("improved_example.improved", "Improved passage must differ from original"))
        }
        checkForbiddenPsychologicalTerms("improved_example.improved", example.improved, errors)
        return errors
    }

    /**
     * Extracts all cited verbatim evidence quotes across dimensions, strengths, problems, and improved example.
     */
    fun extractAllEvidence(report: EvaluationReport): List<String> {
        val evidenceList = mutableListOf<String>()
        report.dimensions.forEach { dim ->
            evidenceList.addAll(dim.evidence.filter { it.isNotBlank() })
        }
        report.strengths.forEach { str ->
            if (str.evidence.isNotBlank()) evidenceList.add(str.evidence)
        }
        report.problems.forEach { prob ->
            if (prob.evidence.isNotBlank()) evidenceList.add(prob.evidence)
        }
        report.improvedExample?.let { ex ->
            if (ex.original.isNotBlank()) evidenceList.add(ex.original)
        }
        return evidenceList.distinct()
    }

    private fun validateEvidenceQuote(
        field: String,
        quote: String,
        answer: AnswerText,
        errors: MutableList<EvaluationValidationError>
    ) {
        if (quote.isBlank()) {
            errors.add(EvaluationValidationError(field, "Quoted evidence cannot be blank"))
            return
        }

        val cleanedQuote = cleanQuote(quote)
        val normalizedQuote = normalizeForEvidenceMatching(cleanedQuote)

        if (normalizedQuote.isBlank()) {
            errors.add(EvaluationValidationError(field, "Quoted evidence cannot be blank after normalization"))
            return
        }

        val directMatch = answer.normalized.contains(normalizedQuote)
        if (!directMatch) {
            val strippedQuote = normalizePunctuation(normalizedQuote)
            if (strippedQuote.isBlank() || !answer.withoutPunctuation.contains(strippedQuote)) {
                errors.add(
                    EvaluationValidationError(
                        field,
                        "Fabricated quote: '$quote' was not found verbatim in user answer"
                    )
                )
            }
        }
    }

    /** The answer normalised once per validation pass; the punctuation-free form only when needed. */
    private class AnswerText(val normalized: String) {
        val withoutPunctuation: String by lazy { normalizePunctuation(normalized) }
    }

    // Compiled once, not per call (PRAGMA_FINDINGS O5).
    private val punctuationExceptApostrophe = Regex("[\\p{Punct}&&[^']]")
    private val whitespaceRun = Regex("\\s+")
    private val wordSeparators = Regex("[\\s\\p{Punct}]+")

    private fun normalizePunctuation(text: String): String {
        return text.replace(punctuationExceptApostrophe, " ").replace(whitespaceRun, " ").trim()
    }

    private fun checkForbiddenPsychologicalTerms(
        field: String,
        text: String,
        errors: MutableList<EvaluationValidationError>
    ) {
        val term = PsychologicalLanguage.firstTermIn(text) ?: return
        errors.add(
            EvaluationValidationError(
                field,
                "Evaluation contains forbidden psychological/personality term: '$term' (Hard Rule 7, F6.9)"
            )
        )
    }

    private fun cleanQuote(quote: String): String {
        var trimmed = quote.trim()
        if ((trimmed.startsWith("\"") && trimmed.endsWith("\"")) ||
            (trimmed.startsWith("'") && trimmed.endsWith("'")) ||
            (trimmed.startsWith("“") && trimmed.endsWith("”"))
        ) {
            if (trimmed.length >= 2) {
                trimmed = trimmed.substring(1, trimmed.length - 1).trim()
            }
        }
        return trimmed
    }

    fun normalizeForEvidenceMatching(text: String): String {
        return text.replace(whitespaceRun, " ").trim().lowercase()
    }

    private fun tokenizeWords(text: String): List<String> {
        return text.split(wordSeparators).filter { it.isNotBlank() }
    }
}
