package com.assistant.feature.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.R
import com.assistant.ui.components.GradientTopBar
import com.assistant.ui.components.readableContentWidth

/** "About your English", opened from Profile (P3.1). Changes save as they are made. */
@Composable
fun CommunicationProfileScreen(viewModel: CommunicationProfileViewModel, onNavigateBack: () -> Unit) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { GradientTopBar(title = stringResource(R.string.about_title), onBack = onNavigateBack) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .readableContentWidth()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.about_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            CommunicationProfileEditor(profile = profile, actions = viewModel)
            Spacer(Modifier.height(24.dp))
        }
    }
}
