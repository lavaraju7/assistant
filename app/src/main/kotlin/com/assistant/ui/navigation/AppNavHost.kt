package com.assistant.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.assistant.feature.analytics.SpeechAnalyticsScreen
import com.assistant.feature.analytics.SpeechAnalyticsViewModel
import com.assistant.feature.conversation.ConversationScreen
import com.assistant.feature.conversation.ConversationViewModel
import com.assistant.feature.evaluation.EvaluationScreen
import com.assistant.feature.evaluation.EvaluationViewModel
import com.assistant.feature.history.HistoryScreen
import com.assistant.feature.history.HistoryViewModel
import com.assistant.feature.home.HomeScreen
import com.assistant.feature.home.HomeViewModel
import com.assistant.feature.interview.InterviewReportScreen
import com.assistant.feature.interview.InterviewReportViewModel
import com.assistant.feature.interview.InterviewScreen
import com.assistant.feature.interview.InterviewViewModel
import com.assistant.domain.interview.InterviewMode
import com.assistant.feature.knowledge.KnowledgeLibraryScreen
import com.assistant.feature.knowledge.KnowledgeLibraryViewModel
import com.assistant.feature.modelmanager.ModelManagerScreen
import com.assistant.feature.modelmanager.ModelManagerViewModel
import com.assistant.feature.onboarding.OnboardingScreen
import com.assistant.feature.onboarding.OnboardingViewModel
import com.assistant.feature.packs.CoachingPacksScreen
import com.assistant.feature.packs.CoachingPacksViewModel
import com.assistant.feature.practice.PracticeScreen
import com.assistant.feature.practice.PracticeViewModel
import com.assistant.feature.profile.ProfileScreen
import com.assistant.feature.profile.ProfileViewModel
import com.assistant.feature.progress.ProgressDashboardScreen
import com.assistant.feature.progress.ProgressViewModel
import com.assistant.feature.recommendations.RecommendationsScreen
import com.assistant.feature.recommendations.RecommendationsViewModel
import com.assistant.feature.recordings.RecordingStorageScreen
import com.assistant.feature.recordings.RecordingStorageViewModel
import com.assistant.feature.settings.SettingsScreen
import com.assistant.feature.settings.SettingsViewModel

object Destinations {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val MODELS = "models"
    const val SETTINGS = "settings"
    const val HISTORY = "history"
    const val PRACTICE = "practice?exerciseId={exerciseId}"
    const val RECOMMENDATIONS = "recommendations"
    const val RECORDINGS = "recordings"
    const val KNOWLEDGE = "knowledge"
    const val PACKS = "packs"
    const val PROFILE = "profile"
    const val PROGRESS = "progress"
    const val ANALYTICS = "analytics/{recordingId}"
    const val CHAT = "chat?sessionId={sessionId}"
    const val EVALUATION = "evaluation?recordingId={recordingId}&turnId={turnId}&answerText={answerText}"
    const val INTERVIEW = "interview?mode={mode}"
    const val INTERVIEW_REPORT = "interview_report/{sessionId}"

    fun practiceRoute(exerciseId: String? = null): String =
        if (!exerciseId.isNullOrBlank()) "practice?exerciseId=$exerciseId" else "practice"

    fun interviewRoute(mode: InterviewMode): String = "interview?mode=${mode.name}"

    fun interviewReportRoute(sessionId: String): String = "interview_report/$sessionId"

    fun analyticsRoute(recordingId: String): String = "analytics/$recordingId"

    fun chatRoute(sessionId: String? = null): String =
        if (sessionId != null) "chat?sessionId=$sessionId" else "chat"

    fun evaluationRoute(
        recordingId: String? = null,
        turnId: String? = null,
        answerText: String? = null
    ): String {
        val params = mutableListOf<String>()
        if (!recordingId.isNullOrBlank()) params.add("recordingId=$recordingId")
        if (!turnId.isNullOrBlank()) params.add("turnId=$turnId")
        if (!answerText.isNullOrBlank()) params.add("answerText=${android.net.Uri.encode(answerText)}")
        return if (params.isNotEmpty()) "evaluation?${params.joinToString("&")}" else "evaluation"
    }
}

@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = Destinations.HOME,
        modifier = modifier
    ) {
        composable(Destinations.ONBOARDING) {
            val viewModel: OnboardingViewModel = hiltViewModel()
            OnboardingScreen(
                viewModel = viewModel,
                onFinished = {
                    navController.navigate(Destinations.HOME) {
                        popUpTo(Destinations.ONBOARDING) { inclusive = true }
                    }
                }
            )
        }

        composable(Destinations.HOME) {
            val homeViewModel: HomeViewModel = hiltViewModel()
            val onboardingViewModel: OnboardingViewModel = hiltViewModel()
            val onboardingState by onboardingViewModel.uiState.collectAsState()

            if (!onboardingState.isComplete) {
                // If not onboarded yet, redirect to Onboarding
                OnboardingScreen(
                    viewModel = onboardingViewModel,
                    onFinished = {
                        navController.navigate(Destinations.HOME) {
                            popUpTo(Destinations.ONBOARDING) { inclusive = true }
                        }
                    }
                )
            } else {
                HomeScreen(
                    viewModel = homeViewModel,
                    onNavigateToModels = { navController.navigate(Destinations.MODELS) },
                    onNavigateToSettings = { navController.navigate(Destinations.SETTINGS) },
                    onNavigateToHistory = { navController.navigate(Destinations.HISTORY) },
                    onNavigateToChat = { navController.navigate(Destinations.chatRoute()) },
                    onNavigateToPractice = { exerciseId -> navController.navigate(Destinations.practiceRoute(exerciseId)) },
                    onNavigateToInterview = { mode -> navController.navigate(Destinations.interviewRoute(mode)) },
                    onNavigateToKnowledgeLibrary = { navController.navigate(Destinations.KNOWLEDGE) },
                    onNavigateToCoachingPacks = { navController.navigate(Destinations.PACKS) },
                    onNavigateToProfile = { navController.navigate(Destinations.PROFILE) },
                    onNavigateToRecommendations = { navController.navigate(Destinations.RECOMMENDATIONS) },
                    onNavigateToProgress = { navController.navigate(Destinations.PROGRESS) }
                )
            }
        }

        composable(
            route = Destinations.PRACTICE,
            arguments = listOf(
                navArgument("exerciseId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val exerciseId = backStackEntry.arguments?.getString("exerciseId")
            val viewModel: PracticeViewModel = hiltViewModel()
            androidx.compose.runtime.LaunchedEffect(exerciseId) {
                if (!exerciseId.isNullOrBlank()) {
                    viewModel.selectExerciseById(exerciseId)
                }
            }
            PracticeScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToAnalytics = { recordingId ->
                    navController.navigate(Destinations.analyticsRoute(recordingId))
                }
            )
        }

        composable(Destinations.RECOMMENDATIONS) {
            val viewModel: RecommendationsViewModel = hiltViewModel()
            RecommendationsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onStartExercise = { exerciseId ->
                    navController.navigate(Destinations.practiceRoute(exerciseId))
                }
            )
        }

        composable(
            route = Destinations.CHAT,
            arguments = listOf(
                navArgument("sessionId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) {
            val viewModel: ConversationViewModel = hiltViewModel()
            ConversationScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToModels = { navController.navigate(Destinations.MODELS) },
                onNavigateToEvaluation = { turnId, text ->
                    navController.navigate(Destinations.evaluationRoute(turnId = turnId, answerText = text))
                }
            )
        }

        composable(Destinations.MODELS) {
            val viewModel: ModelManagerViewModel = hiltViewModel()
            ModelManagerScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Destinations.SETTINGS) {
            val viewModel: SettingsViewModel = hiltViewModel()
            SettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToModels = { navController.navigate(Destinations.MODELS) },
                onNavigateToRecordings = { navController.navigate(Destinations.RECORDINGS) },
                onNavigateToPacks = { navController.navigate(Destinations.PACKS) },
                onNavigateToProfile = { navController.navigate(Destinations.PROFILE) },
                onNavigateToProgress = { navController.navigate(Destinations.PROGRESS) },
                onResetCompleted = {
                    navController.navigate(Destinations.ONBOARDING) {
                        popUpTo(Destinations.HOME) { inclusive = true }
                    }
                }
            )
        }

        composable(Destinations.RECORDINGS) {
            val viewModel: RecordingStorageViewModel = hiltViewModel()
            RecordingStorageScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Destinations.ANALYTICS,
            arguments = listOf(navArgument("recordingId") { type = NavType.StringType })
        ) {
            val viewModel: SpeechAnalyticsViewModel = hiltViewModel()
            SpeechAnalyticsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToEvaluation = { recordingId ->
                    navController.navigate(Destinations.evaluationRoute(recordingId = recordingId))
                }
            )
        }

        composable(
            route = Destinations.EVALUATION,
            arguments = listOf(
                navArgument("recordingId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("turnId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("answerText") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) {
            val viewModel: EvaluationViewModel = hiltViewModel()
            EvaluationScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Destinations.INTERVIEW,
            arguments = listOf(
                navArgument("mode") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = InterviewMode.TECHNICAL.name
                }
            )
        ) {
            val viewModel: InterviewViewModel = hiltViewModel()
            InterviewScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToReport = { sessionId ->
                    navController.navigate(Destinations.interviewReportRoute(sessionId)) {
                        popUpTo(Destinations.HOME)
                    }
                }
            )
        }

        composable(
            route = Destinations.INTERVIEW_REPORT,
            arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
        ) {
            val viewModel: InterviewReportViewModel = hiltViewModel()
            InterviewReportScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack(Destinations.HOME, inclusive = false) }
            )
        }

        composable(Destinations.KNOWLEDGE) {
            val viewModel: KnowledgeLibraryViewModel = hiltViewModel()
            KnowledgeLibraryScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Destinations.PACKS) {
            val viewModel: CoachingPacksViewModel = hiltViewModel()
            CoachingPacksScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Destinations.PROFILE) {
            val viewModel: ProfileViewModel = hiltViewModel()
            val state by viewModel.uiState.collectAsState()
            ProfileScreen(
                uiState = state,
                onNavigateBack = { navController.popBackStack() },
                onUpdateGoals = viewModel::updateGoals,
                onUpdateItemStatus = viewModel::updateItemStatus,
                onAddMemoryItem = viewModel::addMemoryItem,
                onEditMemoryItem = viewModel::editMemoryItem,
                onDeleteMemoryItem = viewModel::deleteMemoryItem,
                onSelectForEvidence = viewModel::selectItemForEvidence,
                onSetEditingItem = viewModel::setEditingItem,
                onSetShowAddDialog = viewModel::setShowAddDialog,
                onSetShowClearAllDialog = viewModel::setShowClearAllDialog,
                onClearAllMemory = viewModel::clearAllPersonalMemory,
                onClearErrorMessage = viewModel::clearErrorMessage
            )
        }

        composable(Destinations.PROGRESS) {
            val viewModel: ProgressViewModel = hiltViewModel()
            ProgressDashboardScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Destinations.HISTORY) {
            val viewModel: HistoryViewModel = hiltViewModel()
            HistoryScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onSessionClick = { sessionId -> navController.navigate(Destinations.chatRoute(sessionId)) }
            )
        }
    }
}
