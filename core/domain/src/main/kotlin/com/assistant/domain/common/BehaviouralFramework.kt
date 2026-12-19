package com.assistant.domain.common

/**
 * Story answer framework (STAR, CAR, SOAR). In the shared kernel because evaluation and
 * prompts use it (PRAGMA_FINDINGS S5). Adds one rubric dimension per framework element
 * when scoring a story answer (storytelling, P3.2); the dimension keys this
 * maps to are chosen by the active coaching pack's rubric, not hardcoded here.
 */
enum class BehaviouralFramework {
    STAR,
    CAR,
    SOAR
}
