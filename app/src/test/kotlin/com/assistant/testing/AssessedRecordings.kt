package com.assistant.testing

import com.assistant.domain.evaluation.EvaluationRepository
import kotlinx.coroutines.flow.MutableStateFlow

/** No assessments to read, but the set of recordings with AI feedback can be changed (PLAN.md U2c). */
class AssessedRecordings(initial: Set<String> = emptySet()) : EvaluationRepository by NoEvaluations {
    val ids = MutableStateFlow(initial)
    override fun observeAssessedRecordingIds() = ids
}
