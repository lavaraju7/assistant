package com.assistant.feature.knowledge

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.ui.components.PrimaryButton
import com.assistant.ui.components.QuietButton
import com.assistant.ui.components.SectionHeader
import com.assistant.ui.components.VCard
import com.assistant.ui.theme.VaagmiTokens

/**
 * The Library before the first document (DESIGN-SPEC.md 6.6, "Learn: library and document"): what
 * importing does and one primary Import button, the privacy promise in plain view, and the built-in
 * coaching packs that need no import. It replaces a list of empty folders. The packs shown are the
 * real built-in ones, read from the catalog, never a mock-up.
 */
@Composable
fun LibraryFirstUse(onImport: () -> Unit, onOpenPacks: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)
    ) {
        VCard(Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.library_empty_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() }
            )
            Text(stringResource(R.string.library_first_use_body), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.library_first_use_formats),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PrimaryButton(stringResource(R.string.library_import_a_document), onImport)
            Text(
                stringResource(R.string.library_first_use_folders, KNOWLEDGE_CATEGORIES.joinToString(" · ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        PrivacyPanel()

        Column(verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
            SectionHeader(stringResource(R.string.library_first_use_packs_title))
            Text(
                stringResource(R.string.library_first_use_packs_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            BuiltInPacks.ALL_BUILT_IN_PACKS.forEach { pack ->
                VCard(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpenPacks), compact = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space1)) {
                            Text(pack.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                pack.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            QuietButton(stringResource(R.string.library_see_packs), onOpenPacks)
        }
    }
}

/** The local-processing promise, in full: what stays on the device and the one thing that is downloaded. */
@Composable
fun PrivacyPanel(modifier: Modifier = Modifier) {
    VCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
            Icon(
                Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(VaagmiTokens.IconNav)
            )
            Text(
                stringResource(R.string.library_privacy_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
        }
        Text(stringResource(R.string.library_privacy_body), style = MaterialTheme.typography.bodyMedium)
    }
}

/** One line for when documents exist: the same promise, still in view above the folders. */
@Composable
fun PrivacyLine(modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(vertical = VaagmiTokens.Space1),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)
    ) {
        Icon(
            Icons.Outlined.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            stringResource(R.string.library_privacy_line),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
