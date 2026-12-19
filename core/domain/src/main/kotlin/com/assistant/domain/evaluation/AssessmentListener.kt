package com.assistant.domain.evaluation

/**
 * Told about each stored assessment, so evaluation can feed learning without depending on it
 * (PRAGMA_FINDINGS S5). Learning's skill intake implements it.
 */
fun interface AssessmentListener {
    /**
     * @param dimensionNames display name per rubric dimension key.
     */
    suspend fun onAssessmentStored(
        assessment: AssessmentRecord,
        sessionId: String,
        dimensionNames: Map<String, String>
    )
}
