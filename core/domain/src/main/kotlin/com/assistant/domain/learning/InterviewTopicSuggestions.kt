package com.assistant.domain.learning

/**
 * Interview topics weighted toward due review cards, then the weakest measured skills (F7.7).
 * Moved out of the interview engine (PRAGMA_FINDINGS S2, S5): it reads only learning data.
 */
object InterviewTopicSuggestions {

    /** Due cards' topics and skills first, then non-provisional skills from weakest up; no repeats. */
    fun suggest(dueCards: List<ReviewCard>, skills: List<Skill>): List<String> {
        val topics = LinkedHashSet<String>()
        dueCards.forEach { card ->
            card.topic?.takeIf { it.isNotBlank() }?.let(topics::add)
            topics.add(card.skillId.replace('_', ' '))
        }
        skills.filter { !it.isProvisional && it.level != null }
            .sortedBy { it.level }
            .forEach { skill -> topics.add(skill.name.ifBlank { skill.id.replace('_', ' ') }) }
        return topics.toList()
    }
}
