package com.assistant.domain.lens

import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.speech.TranscriptAligner

/**
 * A fixed text to read aloud that targets one sound tendency (PLAN.md P3.3, NL1b). The check is
 * which [targetWords] the speech recogniser heard as written: a proxy for being understood by a
 * listener, never a pronunciation score.
 */
data class ReadAloudExercise(
    val id: String,
    val title: String,
    val text: String,
    val targetWords: Set<String>,
    val targetDurationSec: Int
) {
    /** The text as a hidden practice exercise: run through the ordinary recording and analysis. */
    fun asExercise(): PracticeExercise = PracticeExercise(
        id = id,
        title = title,
        description = "Read the text aloud at your usual pace, as if to a colleague.",
        targetDurationSec = targetDurationSec,
        prompt = text
    )
}

/**
 * The curated read-aloud texts. Ids start with [ID_PREFIX]; they are not in the drill catalog and
 * open only from the lens screen. Each text ends with a few word pairs, so a merged sound can
 * show up as the recogniser hearing the other word of the pair.
 */
object ReadAloudExercises {
    const val ID_PREFIX = "read_aloud_"

    val ALL: List<ReadAloudExercise> = listOf(
        ReadAloudExercise(
            id = "read_aloud_th",
            title = "Read aloud: the th sound",
            text = "Thank you for the three thin threads. They think this path is better than the other one. " +
                "Now say: thin, then tin. Three, then tree.",
            targetWords = setOf("thank", "three", "thin", "threads", "they", "think", "this", "path", "than", "other"),
            targetDurationSec = 30
        ),
        ReadAloudExercise(
            id = "read_aloud_w_v",
            title = "Read aloud: w and v",
            text = "We value the view from the west wall. A very wet van went over the wide valley. " +
                "Now say: vine, then wine. Vest, then west.",
            targetWords = setOf(
                "we", "value", "view", "west", "wall", "very", "wet", "van", "went", "over", "wide", "valley",
                "vine", "wine", "vest"
            ),
            targetDurationSec = 30
        )
    )

    fun byId(id: String?): ReadAloudExercise? = ALL.firstOrNull { it.id == id }

    fun isReadAloudId(id: String?): Boolean = id != null && id.startsWith(ID_PREFIX)
}

/** One reading of a read-aloud text: target words in the text, how many were heard, which were not. */
data class ReadAloudResult(val targetCount: Int, val heardCount: Int, val notHeard: List<String>) {
    val heardShare: Double get() = if (targetCount == 0) 0.0 else heardCount.toDouble() / targetCount
}

object ReadAloudCheck {
    /**
     * Compares the recogniser's [heardWords] with the exercise text in order (longest common
     * subsequence of normalised words). Every occurrence of a target word counts. Null when
     * nothing was transcribed: no transcript is no evidence either way.
     */
    fun check(exercise: ReadAloudExercise, heardWords: List<String>): ReadAloudResult? {
        val heard = heardWords.map(TranscriptAligner::normalize).filter { it.isNotEmpty() }
        if (heard.isEmpty()) return null
        val expected = exercise.text.split(Regex("\\s+")).map(TranscriptAligner::normalize).filter { it.isNotEmpty() }
        val matches = TranscriptAligner.lcsMatches(expected, heard)
        val targets = expected.indices.filter { expected[it] in exercise.targetWords }
        val notHeard = targets.filter { matches[it] == null }.map { expected[it] }
        return ReadAloudResult(targetCount = targets.size, heardCount = targets.size - notHeard.size, notHeard = notHeard)
    }
}
