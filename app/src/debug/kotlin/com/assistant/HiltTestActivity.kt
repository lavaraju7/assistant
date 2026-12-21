package com.assistant

import androidx.activity.ComponentActivity
import dagger.hilt.android.AndroidEntryPoint

/**
 * An empty activity that device tests host Compose content in. It exists in debug builds only,
 * because screens that use `hiltViewModel()` (for example the dictation mic) need a Hilt-enabled
 * activity, and [MainActivity] sets its own content so a test rule cannot replace it.
 */
@AndroidEntryPoint
class HiltTestActivity : ComponentActivity()
