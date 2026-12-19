package com.assistant.data.learning

import com.assistant.data.db.dao.RecommendationChoiceDao
import com.assistant.data.db.entity.RecommendationChoiceEntity
import com.assistant.domain.learning.ChoiceKind
import com.assistant.domain.learning.RecommendationChoice
import com.assistant.domain.learning.RecommendationChoiceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RecommendationChoiceRepositoryImpl @Inject constructor(
    private val dao: RecommendationChoiceDao
) : RecommendationChoiceRepository {

    /** A stored kind this version does not know is left out rather than guessed at. */
    override fun observe(): Flow<List<RecommendationChoice>> = dao.observeAll().map { rows ->
        rows.mapNotNull { row ->
            val kind = ChoiceKind.entries.firstOrNull { it.name == row.kind } ?: return@mapNotNull null
            RecommendationChoice(row.id, row.activityId, kind, row.at, row.reasonKey)
        }
    }

    override suspend fun record(choice: RecommendationChoice) {
        dao.upsert(RecommendationChoiceEntity(choice.id, choice.activityId, choice.kind.name, choice.at, choice.reasonKey))
    }

    override suspend fun remove(id: String) = dao.remove(id)

    override suspend fun clearAll() = dao.clearAll()
}
