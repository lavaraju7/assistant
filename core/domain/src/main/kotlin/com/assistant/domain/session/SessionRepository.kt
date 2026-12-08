package com.assistant.domain.session

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow

interface SessionRepository {
    fun getAllSessions(): Flow<List<Session>>
    fun getTurnsForSession(sessionId: String): Flow<List<Turn>>
    suspend fun getSession(id: String): Session?
    suspend fun getTurn(id: String): Turn?
    suspend fun saveSession(session: Session)
    suspend fun saveTurn(turn: Turn)
    suspend fun deleteTurn(id: String)
    suspend fun deleteSession(id: String)
    suspend fun clearAll()

    /**
     * The index the next turn of [sessionId] gets: its number of turns (PRAGMA_FINDINGS S2). The
     * default reads every turn; storage overrides it with a count.
     */
    suspend fun nextTurnIndex(sessionId: String): Int = getTurnsForSession(sessionId).first().size
}
