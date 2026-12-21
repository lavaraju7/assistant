package com.assistant

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType
import com.assistant.domain.session.Turn
import com.assistant.domain.session.TurnRole
import com.assistant.feature.conversation.ConversationContent
import com.assistant.feature.conversation.ConversationUiState
import com.assistant.feature.settings.SettingsContent
import com.assistant.feature.settings.SettingsUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class DeviceM3VisualTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    private fun saveScreenshot(name: String, rootIndex: Int = 0) {
        val roots = composeTestRule.onAllNodes(isRoot())
        val count = roots.fetchSemanticsNodes().size
        val node = if (count > 1 && rootIndex < count) {
            roots[rootIndex]
        } else {
            roots[0]
        }
        val bitmap: Bitmap = node.captureToImage().asAndroidBitmap()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "$name.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun testRenderConversationScreen() {
        val dummySession = Session(
            id = "sess-1",
            type = SessionType.CHAT,
            mode = "general_chat",
            startedAt = System.currentTimeMillis()
        )
        val dummyTurns = listOf(
            Turn(
                id = "turn-0",
                sessionId = "sess-1",
                turnIndex = 0,
                role = TurnRole.USER,
                text = "What is an inverted index in search engines?",
                createdAt = System.currentTimeMillis() - 60000
            ),
            Turn(
                id = "turn-1",
                sessionId = "sess-1",
                turnIndex = 1,
                role = TurnRole.ASSISTANT,
                text = "An inverted index is a database index data structure mapping words or terms to their exact location in documents. Instead of scanning all documents, queries lookup terms directly in the dictionary.",
                sourceLabel = "Model knowledge",
                createdAt = System.currentTimeMillis() - 40000
            ),
            Turn(
                id = "turn-2",
                sessionId = "sess-1",
                turnIndex = 2,
                role = TurnRole.USER,
                text = "How does postings list compression work?",
                createdAt = System.currentTimeMillis() - 20000
            ),
            Turn(
                id = "turn-3",
                sessionId = "sess-1",
                turnIndex = 3,
                role = TurnRole.ASSISTANT,
                text = "Postings lists store document IDs in ascending order. Compression schemes use delta encoding (computing gap between successive IDs) paired with Variable-Byte, Elias-Fano, or SIMD-BP128 bit-packing algorithms.",
                sourceLabel = "Model knowledge",
                createdAt = System.currentTimeMillis()
            )
        )

        val state = ConversationUiState(
            session = dummySession,
            turns = dummyTurns,
            hasChatModel = true,
            activeModelName = "Gemma 4 E2B Instruct"
        )

        composeTestRule.setContent {
            MaterialTheme {
                ConversationContent(
                    uiState = state,
                    onSendMessage = {},
                    onStop = {},
                    onRetry = {},
                    onNewChat = {},
                    onShowDebugPrompt = {},
                    onHideDebugPrompt = {},
                    onNavigateBack = {},
                    onNavigateToModels = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        saveScreenshot("m3_conversation_screen")
    }

    @Test
    fun testRenderConversationDebugPromptDialog() {
        val dummySession = Session(
            id = "sess-2",
            type = SessionType.CHAT,
            mode = "general_chat",
            startedAt = System.currentTimeMillis()
        )
        val dummyTurns = listOf(
            Turn(
                id = "turn-0",
                sessionId = "sess-2",
                turnIndex = 0,
                role = TurnRole.USER,
                text = "Explain the Raft consensus algorithm.",
                createdAt = System.currentTimeMillis() - 30000
            ),
            Turn(
                id = "turn-1",
                sessionId = "sess-2",
                turnIndex = 1,
                role = TurnRole.ASSISTANT,
                text = "Raft achieves consensus via leader election, log replication, and safety guarantees.",
                sourceLabel = "Model knowledge",
                createdAt = System.currentTimeMillis()
            )
        )

        val debugPromptText = """
=== SYSTEM ===
You are an offline personal AI coach. Role: Technical mentor.
<coaching_policy>
- Be concise and factual.
- Clearly attribute all answers.
</coaching_policy>
<user_profile>
Name: Systems Engineer. Primary goals: Concurrency and distributed systems mastery.
</user_profile>
=== TURNS (2 included, 0 pruned) ===
[USER] Explain the Raft consensus algorithm.
[ASSISTANT] Raft achieves consensus via leader election, log replication, and safety guarantees.
        """.trimIndent()

        val state = ConversationUiState(
            session = dummySession,
            turns = dummyTurns,
            hasChatModel = true,
            activeModelName = "Gemma 4 E2B Instruct",
            isDebugPromptVisible = true,
            debugPrompt = debugPromptText
        )

        composeTestRule.setContent {
            MaterialTheme {
                ConversationContent(
                    uiState = state,
                    onSendMessage = {},
                    onStop = {},
                    onRetry = {},
                    onNewChat = {},
                    onShowDebugPrompt = {},
                    onHideDebugPrompt = {},
                    onNavigateBack = {},
                    onNavigateToModels = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        saveScreenshot("m3_debug_prompt_dialog", rootIndex = 1)
    }

    @Test
    fun testRenderSettingsGenerationParameters() {
        val state = SettingsUiState(
            name = "Systems Engineer",
            goals = "Concurrency, distributed algorithms, low-latency architectures",
            temperature = 0.70f,
            contextLength = 4096,
            isSaved = true
        )

        composeTestRule.setContent {
            MaterialTheme {
                SettingsContent(
                    uiState = state,
                    onNameChanged = {},
                    onGoalsChanged = {},
                    onTemperatureChanged = {},
                    onContextLengthChanged = {},
                    onSaveProfile = {},
                    onResetAllData = {},
                    onNavigateBack = {},
                    onNavigateToModels = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        saveScreenshot("m3_settings_screen")
    }
}
