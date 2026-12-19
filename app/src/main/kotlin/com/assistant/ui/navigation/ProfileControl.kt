package com.assistant.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.assistant.R
import com.assistant.ui.theme.AssistantTheme
import com.assistant.ui.theme.VaagmiTokens

/**
 * Profile, Settings and Models behind one control: the user's initial in a 40 dp circle at the
 * bottom of the rail (DESIGN-SPEC.md 3.1). It is not a fifth destination.
 */
@Composable
fun ProfileControl(initial: Char?, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(R.string.nav_profile_control)
    Box(modifier.padding(bottom = VaagmiTokens.Space5)) {
        IconButton(
            onClick = { open = true },
            modifier = Modifier.size(VaagmiTokens.MinTouchTarget).semantics { contentDescription = label }
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(VaagmiTokens.BorderWidth, VaagmiTokens.colors.buttonOutline),
                modifier = Modifier.size(VaagmiTokens.ProfileControl)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (initial != null) {
                        Text(initial.toString(), style = MaterialTheme.typography.titleMedium)
                    } else {
                        Icon(Icons.Outlined.Person, contentDescription = null, modifier = Modifier.size(VaagmiTokens.IconInline))
                    }
                }
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ProfileMenuItem(R.string.resource_profile) { open = false; onOpen(Destinations.PROFILE) }
            ProfileMenuItem(R.string.settings_title) { open = false; onOpen(Destinations.SETTINGS) }
            ProfileMenuItem(R.string.models_title) { open = false; onOpen(Destinations.MODELS) }
        }
    }
}

@Composable
private fun ProfileMenuItem(label: Int, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = onClick)
}

@Preview(name = "Light")
@Composable
private fun ProfileControlPreview() = AssistantTheme(darkTheme = false) { ProfileControl(initial = 'T', onOpen = {}) }

@Preview(name = "Dark")
@Composable
private fun ProfileControlDarkPreview() = AssistantTheme(darkTheme = true) { ProfileControl(initial = null, onOpen = {}) }
