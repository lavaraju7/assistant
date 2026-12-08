package com.assistant.domain.session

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
}
