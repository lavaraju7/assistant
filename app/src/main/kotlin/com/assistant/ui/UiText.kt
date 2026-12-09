package com.assistant.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/**
 * A message a ViewModel puts in its UI state (PRAGMA_FINDINGS G1). Text the app writes is a string
 * resource, resolved only on screen; text that already arrives as words from a lower layer (a domain
 * failure or an exception message) is passed through as [Plain].
 */
sealed interface UiText {
    data class Resource(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    data class Plain(val text: String) : UiText

    companion object {
        fun of(@StringRes id: Int, vararg args: Any): UiText = Resource(id, args.toList())
    }
}

/** Resolves [this] for display; resource arguments that are themselves [UiText] are resolved too. */
@Composable
fun UiText.asString(): String = when (this) {
    is UiText.Plain -> text
    is UiText.Resource -> stringResource(id, *args.map { if (it is UiText) it.asString() else it }.toTypedArray())
}
