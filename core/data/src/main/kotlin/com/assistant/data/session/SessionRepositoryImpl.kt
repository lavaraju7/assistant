package com.assistant.data.session

import com.assistant.data.db.dao.SessionDao
import com.assistant.data.db.dao.TurnDao
import com.assistant.data.db.entity.SessionEntity
import com.assistant.data.db.entity.TurnEntity
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.session.Turn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionRepositoryImpl @Inject constructor(
    private val sessionDao: SessionDao,
    private val turnDao: TurnDao
) : SessionRepository {

    override fun getAllSessions(): Flow<List<Session>> =
        sessionDao.getAllSessionsFlow().map { list -> list.map { it.toDomain() } }

    override fun getTurnsForSession(sessionId: String): Flow<List<Turn>> =
        turnDao.getTurnsForSessionFlow(sessionId).map { list -> list.map { it.toDomain() } }

    override suspend fun getSession(id: String): Session? =
        sessionDao.getSession(id)?.toDomain()

    override suspend fun getTurn(id: String): Turn? =
        turnDao.getTurn(id)?.toDomain()

    override suspend fun saveSession(session: Session) {
        sessionDao.upsertSession(SessionEntity.fromDomain(session))
    }

    override suspend fun saveTurn(turn: Turn) {
        turnDao.insertTurn(TurnEntity.fromDomain(turn))
    }

    override suspend fun deleteTurn(id: String) {
        turnDao.deleteTurn(id)
    }

    override suspend fun deleteSession(id: String) {
        turnDao.deleteTurnsForSession(id)
        sessionDao.deleteSession(id)
    }

    override suspend fun clearAll() {
        sessionDao.deleteAll()
    }

    override suspend fun nextTurnIndex(sessionId: String): Int = turnDao.countTurnsForSession(sessionId)
}
