package com.assistant.domain.common

/**
 * Common domain result wrapper for operations that can fail with typed errors.
 */
sealed interface DomainResult<out T> {
    data class Success<out T>(val data: T) : DomainResult<T>
    data class Failure(val message: String, val cause: Throwable? = null) : DomainResult<Nothing>
}
