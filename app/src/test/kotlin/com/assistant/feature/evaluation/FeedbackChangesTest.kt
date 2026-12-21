package com.assistant.feature.evaluation

import com.assistant.R
import com.assistant.domain.attempt.Attempt
import com.assistant.domain.attempt.AttemptComparison
import com.assistant.domain.attempt.AttemptFacts
import com.assistant.domain.attempt.Direction
import com.assistant.domain.attempt.Measure
import com.assistant.domain.attempt.MeasuredChange
import com.assistant.domain.attempt.NotComparable
import com.assistant.domain.profile.SpeakingTargets
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.ui.UiText
import com.assistant.ui.components.Change
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedbackChangesTest {

    private val targets = SpeakingTargets(paceMinWpm = 120.0, paceMaxWpm = 160.0, fillersMaxPer100Words = 3.0)
    private val attempt = Attempt("r", "ex", 0L, 100, AttemptFacts(60.0, 130.0, 2.0, 5.0, MetricConfidence.HIGH), emptyMap())

    private fun comparable(vararg changes: MeasuredChange) =
        AttemptComparison.Comparable(attempt, attempt, changes.toList(), emptyList())

    @Test
    fun movingIntoThePaceTargetIsBetterAndTheArrowFollowsTheNumber() {
        val c = comparable(MeasuredChange(Measure.PACE, 172.0, 151.0, Direction.LOWER))
        assertEquals(
            Change.Better(UiText.of(R.string.feedback_change_lower_closer, "21"), up = false),
            FeedbackChanges.of(c, Measure.PACE, targets)
        )
        val slowToTarget = comparable(MeasuredChange(Measure.PACE, 100.0, 125.0, Direction.HIGHER))
        assertEquals(
            Change.Better(UiText.of(R.string.feedback_change_higher_closer, "25"), up = true),
            FeedbackChanges.of(slowToTarget, Measure.PACE, targets)
        )
    }

    @Test
    fun movingAwayFromTheTargetIsWorse() {
        val c = comparable(MeasuredChange(Measure.FILLERS, 2.5, 4.0, Direction.HIGHER))
        assertEquals(
            Change.Worse(UiText.of(R.string.feedback_change_higher_further, "1.5"), up = true),
            FeedbackChanges.of(c, Measure.FILLERS, targets)
        )
    }

    @Test
    fun aMoveInsideTheTargetIsDescribedNotJudged() {
        val c = comparable(MeasuredChange(Measure.PACE, 150.0, 130.0, Direction.LOWER))
        assertEquals(Change.Moved(UiText.of(R.string.feedback_change_lower, "20"), up = false), FeedbackChanges.of(c, Measure.PACE, targets))
    }

    @Test
    fun pausesHaveNoTargetSoTheyAreOnlyDescribed() {
        val c = comparable(MeasuredChange(Measure.PAUSES, 5.0, 8.0, Direction.HIGHER))
        assertEquals(Change.Moved(UiText.of(R.string.feedback_change_higher, "3.0"), up = true), FeedbackChanges.of(c, Measure.PAUSES, targets))
    }

    @Test
    fun aSmallDifferenceIsTheSame() {
        val c = comparable(MeasuredChange(Measure.PACE, 150.0, 152.0, Direction.SAME))
        assertEquals(Change.Same(UiText.of(R.string.feedback_change_same)), FeedbackChanges.of(c, Measure.PACE, targets))
    }

    @Test
    fun differentConditionsSayWhyInsteadOfAnArrow() {
        assertEquals(
            Change.NotComparable(UiText.of(R.string.feedback_nc_low_confidence)),
            FeedbackChanges.of(AttemptComparison.Refused(NotComparable.LOW_CONFIDENCE), Measure.PACE, targets)
        )
        assertEquals(
            Change.NotComparable(UiText.of(R.string.feedback_nc_different_length)),
            FeedbackChanges.of(AttemptComparison.Refused(NotComparable.DIFFERENT_LENGTH), Measure.FILLERS, targets)
        )
    }

    @Test
    fun noEarlierAttemptSaysNothing() {
        assertNull(FeedbackChanges.of(null, Measure.PACE, targets))
        assertNull(FeedbackChanges.of(AttemptComparison.Refused(NotComparable.NO_PREVIOUS), Measure.PACE, targets))
        assertNull(FeedbackChanges.of(AttemptComparison.Refused(NotComparable.NOT_AN_EXERCISE), Measure.PACE, targets))
    }

    @Test
    fun everyRefusalHasAnAnswer() {
        NotComparable.entries.forEach { FeedbackChanges.refusalReason(it) }
    }
}
