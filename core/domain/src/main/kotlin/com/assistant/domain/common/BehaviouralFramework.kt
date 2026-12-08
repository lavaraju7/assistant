package com.assistant.domain.common

/**
 * Behavioural answer framework (F7.2). In the shared kernel because evaluation, interview and
 * prompts all use it (PRAGMA_FINDINGS S5). Adds one rubric dimension per framework element
 * when scoring a behavioural answer (ARCHITECTURE.md section 9); the dimension keys this
 * maps to are chosen by the active coaching pack's rubric, not hardcoded here.
 */
enum class BehaviouralFramework {
    STAR,
    CAR,
    SOAR
}
