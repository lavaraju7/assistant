package com.assistant.domain.common

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.MainCoroutineDispatcher

/**
 * The dispatchers the app runs work on, injected everywhere instead of naming `Dispatchers.*`
 * (PRAGMA_FINDINGS G6), so there is one place that decides them and tests can substitute their own.
 *
 * - [io]: blocking file, database and network calls.
 * - [default]: CPU work (signal processing, rebuilding screen state).
 * - [main]: the UI thread; use `main.immediate` to run at once when already on it.
 */
class AppDispatchers(
    val io: CoroutineDispatcher,
    val default: CoroutineDispatcher,
    val main: MainCoroutineDispatcher
) {
    /**
     * A dispatcher of its own for one native engine (AGENTS.md: native calls on a dedicated
     * dispatcher): one thread at a time, borrowed from [io], so calls into a library that is not
     * thread-safe never overlap and never block other IO work. Call once per engine and keep it.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun newNativeEngineDispatcher(): CoroutineDispatcher = io.limitedParallelism(1)

    companion object {
        /** The production set. Hilt provides this; device tests that build classes by hand use it too. */
        fun platform(): AppDispatchers = AppDispatchers(
            io = Dispatchers.IO,
            default = Dispatchers.Default,
            main = Dispatchers.Main
        )
    }
}
