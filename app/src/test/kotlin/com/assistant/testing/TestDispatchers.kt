package com.assistant.testing

import com.assistant.domain.common.AppDispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Every dispatcher routed to [dispatcher]; main is `Dispatchers.Main`, so call `Dispatchers.setMain`
 * with the same test dispatcher before building the class under test.
 */
fun testAppDispatchers(dispatcher: CoroutineDispatcher) =
    AppDispatchers(io = dispatcher, default = dispatcher, main = Dispatchers.Main)
