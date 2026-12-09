package com.assistant.domain.prompt

/**
 * The user's confirmed profile as a prompt section, or null when there is nothing to add
 * (PRAGMA_FINDINGS S5). Chats and interviews read the profile through this port, so neither
 * depends on the learning package; `learning.LearnedProfileSource` implements it.
 */
fun interface ProfileSource {
    suspend fun profileSection(): String?
}
