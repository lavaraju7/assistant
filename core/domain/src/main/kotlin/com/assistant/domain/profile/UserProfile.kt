package com.assistant.domain.profile

data class UserProfile(
    val id: Int = 1,
    val name: String,
    val goals: String,
    val preferencesJson: String = "{}",
    val isOnboarded: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
