package com.assistant.domain.learning

import com.assistant.domain.common.LearningObjective
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.adaptive.ContextWeakness
import com.assistant.domain.learning.adaptive.contextKey
import com.assistant.domain.model.ModelRole
import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType

/**
 * Why an activity was chosen. Typed so the screen can word it from string resources; every value
 * comes from stored data (SPEC.md H2). [WeakSkill] is an AI rating and must be labelled as one.
 */
sealed interface RecommendationReason {
    data class ReviewDue(val skillId: String, val skillName: String, val daysOverdue: Int) : RecommendationReason
    data class WeakSkill(val skillId: String, val skillName: String, val level: Double, val sessionCount: Int) :
        RecommendationReason
    data class FocusObjective(val objective: LearningObjective) : RecommendationReason
    data class AreaPriority(val area: FocusArea, val weightPercent: Int) : RecommendationReason
    data class NotPractisedRecently(val days: Int) : RecommendationReason
    data object NewActivity : RecommendationReason
    /** An established skill this activity trains has slipped recently (P2.4, decision 60). AI rating. */
    data class RecentSlip(val skillId: String, val skillName: String) : RecommendationReason
    /** A skill is weaker in this activity's situation than elsewhere (P2.4, AL1). AI rating. */
    data class WeakInContext(val skillId: String, val skillName: String, val contextMean: Double, val sessions: Int) :
        RecommendationReason
    /** The first activity in a focus area the user has not practised yet (SPEC.md H4, decision 24). */
    data class StartingPoint(val area: FocusArea) : RecommendationReason
    /**
     * This activity trains an open weakness plan item (P3.4, WP4). [measured] is true for a
     * measured item (fillers, pace) and false for an AI-judged skill, which must be labelled so.
     */
    data class PlanItem(val itemKey: String, val measured: Boolean) : RecommendationReason
}

/**
 * An open weakness plan item as the ranker sees it (P3.4, WP4). [gap] is how far the user still is
 * from the target, as a share of how far they were at baseline (0 reached, 1 no progress or no
 * data). The plan itself lives in `domain.plan`; this is all the ranker needs.
 */
data class PlanFocus(val itemKey: String, val targetSkills: Set<String>, val gap: Double, val measured: Boolean)

/** One recommended activity with everything SPEC.md H3 asks for. */
data class ActivityRecommendation(
    val activity: PracticeActivity,
    val targetSkillId: String?,
    val reason: RecommendationReason,
    val score: Double,
    val computedAt: Long
) {
    val area: FocusArea get() = activity.area
    val estimatedMinutes: Int get() = activity.estimatedMinutes
    val requiredModelRoles: Set<ModelRole> get() = activity.requiredModelRoles
    val requiredPackId: String? get() = activity.requiredPackId
}

/** An activity that would have ranked first but cannot run because a model is missing. */
data class BlockedActivity(val activity: PracticeActivity, val missingRoles: Set<ModelRole>)

sealed interface RecommendationResult {
    /**
     * [blocked] is set when a better-ranked activity needs a model that is not installed, so Home
     * can name the missing model next to the alternative (SPEC.md H4).
     */
    data class Recommended(val recommendation: ActivityRecommendation, val blocked: BlockedActivity? = null) :
        RecommendationResult

    /** Nothing can run. [missingRoles] is empty when the cause is not a missing model. */
    data class NothingEligible(val missingRoles: Set<ModelRole>) : RecommendationResult
}

/** What the ranker reads. All lists come from storage; nothing here is model output. */
data class RankingInput(
    val preferences: LearningPreferences,
    val activities: List<PracticeActivity>,
    val skills: List<Skill>,
    val reviewCards: List<ReviewCard>,
    val exerciseAttempts: List<ExerciseAttempt>,
    val sessions: List<Session>,
    val installedRoles: Set<ModelRole>,
    val nowMs: Long,
    /** Weak spots by situation (P2.4); empty when not computed. */
    val contextWeaknesses: List<ContextWeakness> = emptyList(),
    /** Open weakness plan items (P3.4); empty without a baseline. */
    val planFocus: List<PlanFocus> = emptyList()
)

/**
 * Picks today's practice (M10 Task 4, ARCHITECTURE.md section 11 "Activity ranking", decision 22).
 *
 * Deterministic: the same input always gives the same result; ties break by activity id. No LLM
 * call. Provisional skills are ignored, so a single response never changes the ranking (Hard Rule 6).
 */
object ActivityRanker {

    // Factor weights. Ordered so the brief's precedence holds when signals are comparable:
    // due review > weakness > user priority > balance > exploration.
    const val DUE_REVIEW = 40.0
    const val DUE_REVIEW_PER_DAY_OVERDUE = 2.0
    const val DUE_REVIEW_OVERDUE_CAP_DAYS = 5
    const val WEAKNESS_PER_BAND_BELOW_TOP = 8.0
    const val AREA_PRIORITY = 30.0
    const val FOCUS_OBJECTIVE = 10.0
    const val BALANCE_PER_DAY = 1.0
    const val BALANCE_CAP_DAYS = 7
    const val EXPLORATION = 6.0
    const val FITS_PREFERRED_DURATION = 3.0

    /** Most a plan item adds (P3.4, WP4): the weight of a skill four bands below the top. */
    const val PLAN_ITEM_MAX = 32.0

    /** An item close to its target still adds this share, to keep the habit going. */
    const val PLAN_ITEM_MIN_SHARE = 0.25

    private const val TOP_BAND = 5.0

    fun recommend(input: RankingInput): RecommendationResult {
        val eligible = input.activities.filter { input.preferences.forArea(it.area).enabled }
        if (eligible.isEmpty()) return RecommendationResult.NothingEligible(emptySet())

        val history = PracticeHistory(input.exerciseAttempts, input.sessions)
        startingPoint(input, eligible, history)?.let { return RecommendationResult.Recommended(it) }

        val ranked = rank(input, eligible, history)
        val best = ranked.firstOrNull { it.activity.isAvailableWith(input.installedRoles) }
            ?: return RecommendationResult.NothingEligible(
                eligible.flatMap { it.missingRoles(input.installedRoles) }.toSet()
            )
        val top = ranked.first()
        val blocked = if (top !== best) {
            BlockedActivity(top.activity, top.activity.missingRoles(input.installedRoles))
        } else {
            null
        }
        return RecommendationResult.Recommended(best, blocked)
    }

    /** Every activity in an enabled area, best first, ignoring model availability. */
    fun rank(input: RankingInput): List<ActivityRecommendation> {
        val eligible = input.activities.filter { input.preferences.forArea(it.area).enabled }
        return rank(input, eligible, PracticeHistory(input.exerciseAttempts, input.sessions))
    }

    private fun rank(
        input: RankingInput,
        eligible: List<PracticeActivity>,
        history: PracticeHistory
    ): List<ActivityRecommendation> =
        eligible.map { score(it, input, history) }
            .sortedWith(compareByDescending<ActivityRecommendation> { it.score }.thenBy { it.activity.id })

    /**
     * Each enabled area, in priority order (the earlier in the list on a tie), with no practice
     * history gets its starting activity, one at a time, if that activity can run.
     */
    private fun startingPoint(
        input: RankingInput,
        eligible: List<PracticeActivity>,
        history: PracticeHistory
    ): ActivityRecommendation? {
        val areas = input.preferences.areas
            .filter { it.enabled }
            .sortedWith(compareByDescending<AreaPreference> { it.weightPercent }.thenBy { it.area.ordinal })
        for (pref in areas) {
            val areaActivities = eligible.filter { it.area == pref.area }
            if (areaActivities.any { history.lastPractised(it) != null }) continue
            val start = areaActivities.firstOrNull { it.id == startingActivityId(pref.area) } ?: continue
            if (!start.isAvailableWith(input.installedRoles)) continue
            return ActivityRecommendation(
                activity = start,
                targetSkillId = start.targetSkills.firstOrNull(),
                reason = RecommendationReason.StartingPoint(pref.area),
                score = 0.0,
                computedAt = input.nowMs
            )
        }
        return null
    }

    fun startingActivityId(area: FocusArea): String = when (area) {
        FocusArea.CLARITY_STRUCTURE -> "drill:explain_60s"
        FocusArea.STORYTELLING -> "drill:star_story"
        FocusArea.DELIVERY -> "drill:no_fillers"
        FocusArea.LANGUAGE -> "drill:full_sentences"
    }

    /** [reason] is null for a factor that is never shown as the reason (duration fit). */
    private data class Contribution(val points: Double, val reason: RecommendationReason?, val skillId: String? = null)

    private fun score(activity: PracticeActivity, input: RankingInput, history: PracticeHistory): ActivityRecommendation {
        val pref = input.preferences.forArea(activity.area)
        // A dismissed skill steers nothing: no weakness, slip or due-review reason (PLAN.md U5c).
        val dismissed = input.skills.filter { it.isDismissed }.map { it.id }.toSet()
        val skillsById = input.skills.filterNot { it.isDismissed }.associateBy { it.id }
        val contributions = mutableListOf<Contribution>()

        // Due review cards for a skill this activity trains.
        input.reviewCards
            .filter { it.nextReviewDue <= input.nowMs && it.skillId in activity.targetSkills && it.skillId !in dismissed }
            .maxByOrNull { input.nowMs - it.nextReviewDue }
            ?.let { card ->
                val daysOverdue = ((input.nowMs - card.nextReviewDue) / ReviewCard.DAY_MS).toInt()
                val points = DUE_REVIEW + DUE_REVIEW_PER_DAY_OVERDUE * minOf(daysOverdue, DUE_REVIEW_OVERDUE_CAP_DAYS)
                val name = skillsById[card.skillId]?.name ?: card.skillId
                contributions += Contribution(points, RecommendationReason.ReviewDue(card.skillId, name, daysOverdue), card.skillId)
            }

        // A slipping established skill this activity trains weighs like a due review (decision 60).
        activity.targetSkills
            .mapNotNull { skillsById[it] }
            .filter { !it.isProvisional && it.trend == SkillTrend.REGRESSING && it.category != SkillCategory.SPEECH }
            .minByOrNull { it.id }
            ?.let { skill ->
                contributions += Contribution(DUE_REVIEW, RecommendationReason.RecentSlip(skill.id, skill.name), skill.id)
            }

        // A weak spot in this activity's situation adds the weakness weight (decision 60).
        input.contextWeaknesses
            .filter { it.context.key == activity.contextKey }
            .minByOrNull { it.contextMean }
            ?.let { weak ->
                contributions += Contribution(
                    WEAKNESS_PER_BAND_BELOW_TOP * (TOP_BAND - weak.contextMean).coerceAtLeast(0.0),
                    RecommendationReason.WeakInContext(weak.skillId, weak.skillName, weak.contextMean, weak.contextSessions),
                    weak.skillId
                )
            }

        // An open weakness plan item this activity trains (P3.4, WP4): the one furthest from target.
        input.planFocus
            .filter { focus -> activity.targetSkills.any { it in focus.targetSkills } }
            .maxByOrNull { it.gap }
            ?.let { focus ->
                contributions += Contribution(
                    PLAN_ITEM_MAX * focus.gap.coerceIn(PLAN_ITEM_MIN_SHARE, 1.0),
                    RecommendationReason.PlanItem(focus.itemKey, focus.measured)
                )
            }

        // The weakest established skill this activity trains.
        activity.targetSkills
            .mapNotNull { skillsById[it] }
            .filter { !it.isProvisional && it.level != null }
            .minByOrNull { it.level!! }
            ?.let { skill ->
                val level = skill.level!!
                val points = WEAKNESS_PER_BAND_BELOW_TOP * (TOP_BAND - level).coerceAtLeast(0.0)
                if (points > 0.0) {
                    contributions += Contribution(
                        points,
                        RecommendationReason.WeakSkill(skill.id, skill.name, level, skill.sessionCount),
                        skill.id
                    )
                }
            }

        contributions += Contribution(
            AREA_PRIORITY * pref.weightPercent / LearningPreferences.MAX_WEIGHT,
            RecommendationReason.AreaPriority(activity.area, pref.weightPercent)
        )

        activity.objectives.firstOrNull { it in pref.objectives }?.let {
            contributions += Contribution(FOCUS_OBJECTIVE, RecommendationReason.FocusObjective(it))
        }

        val lastActivity = history.lastPractised(activity)
        if (lastActivity == null) {
            contributions += Contribution(EXPLORATION, RecommendationReason.NewActivity)
        } else {
            val activityDays = daysBetween(lastActivity, input.nowMs)
            val areaDays = history.lastPractisedArea(activity.area, input.activities)?.let { daysBetween(it, input.nowMs) }
                ?: BALANCE_CAP_DAYS
            val points = BALANCE_PER_DAY * (minOf(activityDays, BALANCE_CAP_DAYS) + minOf(areaDays, BALANCE_CAP_DAYS))
            if (points > 0.0) {
                contributions += Contribution(points, RecommendationReason.NotPractisedRecently(activityDays))
            }
        }

        if (activity.estimatedMinutes <= pref.preferredMinutes) {
            contributions += Contribution(FITS_PREFERRED_DURATION, reason = null)
        }

        return ActivityRecommendation(
            activity = activity,
            targetSkillId = contributions.firstNotNullOfOrNull { it.skillId } ?: activity.targetSkills.firstOrNull(),
            reason = reasonFor(contributions.mapNotNull { it.reason }, activity.area, input.preferences),
            score = contributions.sumOf { it.points },
            computedAt = input.nowMs
        )
    }

    /**
     * The reason shown follows the brief's precedence, not the largest score term: due review,
     * recent slip, weak spot in this situation, weak skill, chosen objective, then area priority, but only when it set this area apart
     * (another area is on and this one is weighted higher than all of them). Otherwise the gap since it was last practised,
     * or that it is new.
     */
    private fun reasonFor(
        reasons: List<RecommendationReason>,
        area: FocusArea,
        preferences: LearningPreferences
    ): RecommendationReason {
        reasons.firstOrNull { it is RecommendationReason.ReviewDue }?.let { return it }
        reasons.firstOrNull { it is RecommendationReason.RecentSlip }?.let { return it }
        reasons.firstOrNull { it is RecommendationReason.PlanItem }?.let { return it }
        reasons.firstOrNull { it is RecommendationReason.WeakInContext }?.let { return it }
        reasons.firstOrNull { it is RecommendationReason.WeakSkill }?.let { return it }
        reasons.firstOrNull { it is RecommendationReason.FocusObjective }?.let { return it }
        val own = preferences.forArea(area)
        val others = preferences.areas.filter { it.enabled && it.area != area }
        val priority = RecommendationReason.AreaPriority(area, own.weightPercent)
        if (others.isNotEmpty() && others.all { own.weightPercent > it.weightPercent }) return priority
        reasons.firstOrNull { it is RecommendationReason.NotPractisedRecently }?.let { return it }
        reasons.firstOrNull { it is RecommendationReason.NewActivity }?.let { return it }
        return priority
    }

    private fun daysBetween(fromMs: Long, toMs: Long): Int =
        ((toMs - fromMs).coerceAtLeast(0L) / ReviewCard.DAY_MS).toInt()

    /** When each activity was last practised, from exercise attempts and sessions. */
    private class PracticeHistory(attempts: List<ExerciseAttempt>, sessions: List<Session>) {
        private val lastAttemptByExercise: Map<String, Long> =
            attempts.groupBy { it.exerciseId }.mapValues { (_, list) -> list.maxOf { it.completedAt } }
        private val lastChat: Long? = sessions.filter { it.type == SessionType.CHAT }.maxOfOrNull { it.lastActivityAt() }

        fun lastPractised(activity: PracticeActivity): Long? = when (activity.type) {
            ActivityType.DRILL -> activity.exerciseId?.let { lastAttemptByExercise[it] }
            ActivityType.CONVERSATION -> lastChat
        }

        fun lastPractisedArea(area: FocusArea, catalog: List<PracticeActivity>): Long? =
            catalog.filter { it.area == area }.mapNotNull { lastPractised(it) }.maxOrNull()

        private fun Session.lastActivityAt(): Long = endedAt ?: startedAt
    }
}
