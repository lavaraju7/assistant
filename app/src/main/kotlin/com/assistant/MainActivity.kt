package com.assistant

import kotlinx.coroutines.CancellationException
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.assistant.domain.profile.ThemeChoice
import com.assistant.ui.theme.ThemeViewModel
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.assistant.domain.speech.RecordingRepository
import com.assistant.ui.navigation.AppNavHost
import com.assistant.ui.theme.AssistantTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val themeViewModel: ThemeViewModel by viewModels()

    @Inject
    lateinit var recordingRepository: RecordingRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Enforce audio recording retention policy at app startup (N4, ARCHITECTURE.md section 13 & 14)
        lifecycleScope.launch {
            try {
                recordingRepository.enforceRetentionPolicy()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Retention runs again at the next start; a failure must not block the app opening.
            }
        }

        setContent {
            val choice by themeViewModel.choice.collectAsStateWithLifecycle()
            AssistantTheme(
                darkTheme = when (choice) {
                    ThemeChoice.SYSTEM -> isSystemInDarkTheme()
                    ThemeChoice.LIGHT -> false
                    ThemeChoice.DARK -> true
                }
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNavHost()
                }
            }
        }
    }
}
