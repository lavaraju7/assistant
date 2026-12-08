package com.assistant.domain.interview

import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.EvaluationRepository

/**
 * The stored content assessment of an interview question. Assessments are saved against the
 * question's last turn ([InterviewQuestionRecord.questionTurnId]), as the report reads them;
 * [InterviewQuestionRecord.contentAssessmentId] is used when set.
 */
suspend fun EvaluationRepository.contentAssessmentFor(record: InterviewQuestionRecord): AssessmentRecord? =
    record.contentAssessmentId?.let { getAssessment(it) }?.takeIf { it.kind == AssessmentKind.CONTENT }
        ?: getAssessmentsForTurn(record.questionTurnId).firstOrNull { it.kind == AssessmentKind.CONTENT }
