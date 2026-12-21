package com.assistant.ui.navigation

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import com.assistant.ui.theme.VaagmiTokens
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.navigation.compose.currentBackStackEntryAsState
import com.assistant.R
import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType
import com.assistant.feature.practicehub.PracticeHubScreen
import com.assistant.feature.practicehub.PracticeHubViewModel
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
    const val SETUP = "setup"
    const val SETTINGS = "settings"
    const val HISTORY = "history"
    const val PRACTICE = "practice?exerciseId={exerciseId}&storyId={storyId}&interruptedTake={interruptedTake}&topic={topic}"
    const val RECOMMENDATIONS = "recommendations"
    const val PLAN = "plan"
    const val RECORDINGS = "recordings"
    const val KNOWLEDGE = "knowledge"
    const val PACKS = "packs"
    const val PROFILE = "profile"
    const val LEARNING_PRIORITIES = "learning_priorities"
    const val COMMUNICATION_PROFILE = "communication_profile"
    const val BASELINE = "baseline"
    const val PRACTICE_HUB = "practice_hub"
    const val STORIES = "stories"
    const val STORY = "story/{storyId}"
    const val LENS = "lens"
    const val HOW_IT_GOING = "how_it_is_going"

    fun storyRoute(storyId: String): String = "story/${android.net.Uri.encode(storyId)}"
    const val AREA_PROGRESS = "area_progress/{area}"

    fun areaProgressRoute(area: com.assistant.domain.common.FocusArea): String = "area_progress/${area.name}"

    /** The four destinations, Home, Learn, Practice, Improve (decisions 28 and 122). */
    val TOP_LEVEL get() = TopLevelTabs.ROUTES
    const val PROGRESS = "progress"
    const val ANALYTICS = "analytics/{recordingId}"
    const val REPLAY = "replay/{recordingId}"
    const val CHAT = "chat?sessionId={sessionId}"
    const val EVALUATION = "evaluation?recordingId={recordingId}&turnId={turnId}"

    /**
     * Where first-time setup ends (PLAN.md U1e): Home, the starting check, or the shortest exercise of
     * the built-in communication pack.
     */
    fun afterSetupRoute(next: com.assistant.domain.setup.AfterSetup): String = when (next) {
        com.assistant.domain.setup.AfterSetup.HOME -> HOME
        com.assistant.domain.setup.AfterSetup.BASELINE -> BASELINE
        com.assistant.domain.setup.AfterSetup.FIRST_EXERCISE -> practiceRoute(
            com.assistant.domain.setup.FirstPractice.shortestExercise(
                com.assistant.domain.evaluation.BuiltInPacks.COMMUNICATION_MASTERY_PACK.exercises
            )?.id
        )
    }

    /** With [storyId] the recording is a telling of that story (P3.2). */
    /** Practice with a recording whose analysis the app being killed cut short (PLAN.md U2d). */
    fun interruptedTakeRoute(audioFileName: String): String = "practice?interruptedTake=${android.net.Uri.encode(audioFileName)}"

    /** Explaining something from the library (DESIGN-SPEC.md 6.6): [topic] is only shown, never sent to a model. */
    fun practiceTopicRoute(topic: String): String =
        "practice?exerciseId=explain_60s&topic=${android.net.Uri.encode(topic)}"

    fun practiceRoute(exerciseId: String? = null, storyId: String? = null): String = when {
        exerciseId.isNullOrBlank() -> "practice"
        storyId.isNullOrBlank() -> "practice?exerciseId=$exerciseId"
        else -> "practice?exerciseId=$exerciseId&storyId=${android.net.Uri.encode(storyId)}"
    }

    /**
     * Where a stored session opens, for History and Continue learning: chat in Chat (an old
     * interview opens there too, read-only: SPEC.md CC3), practice at its analytics.
     */
    fun sessionRoute(session: Session): String = when (session.type) {
        SessionType.CHAT, SessionType.INTERVIEW -> chatRoute(session.id)
        SessionType.PRACTICE ->
            PracticeSessions.recordingIdFor(session.id)?.let { analyticsRoute(it) } ?: RECORDINGS
    }

    /** Where Home's "Start" opens a recommended activity. */
    fun activityRoute(activity: PracticeActivity): String = when (activity.type) {
        ActivityType.DRILL -> practiceRoute(activity.exerciseId)
        ActivityType.CONVERSATION -> chatRoute()
    }

    fun analyticsRoute(recordingId: String): String = "analytics/$recordingId"

    fun replayRoute(recordingId: String): String = "replay/$recordingId"

    fun chatRoute(sessionId: String? = null): String =
        if (sessionId != null) "chat?sessionId=$sessionId" else "chat"

    /**
     * Ids only: the evaluation screen loads the answer itself, so long answers never sit in the
     * back stack's saved state (S9). Exactly one id must be given.
     */
    fun evaluationRoute(recordingId: String? = null, turnId: String? = null): String {
        require(recordingId.isNullOrBlank() != turnId.isNullOrBlank()) { "Evaluate either a recording or a turn" }
        return if (!recordingId.isNullOrBlank()) {
            "evaluation?recordingId=${android.net.Uri.encode(recordingId)}"
        } else {
            "evaluation?turnId=${android.net.Uri.encode(turnId)}"
        }
    }
}

/** Switches tabs without stacking them: one copy of each tab, state kept (decision 28). */
fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(Destinations.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Opens a screen on top of the current one, once. A second tap on the same control while the
 * screen is still opening would otherwise stack a duplicate that Back has to step through.
 */
fun NavHostController.open(route: String) {
    navigate(route) { launchSingleTop = true }
}

@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // Home shows onboarding until it is finished; no bar over onboarding.
    val onboarding: OnboardingViewModel = hiltViewModel()
    val onboarded by onboarding.uiState.collectAsStateWithLifecycle()
    val showBar = currentRoute in Destinations.TOP_LEVEL && onboarded.isComplete

    // Wide windows (a tablet, or a phone in landscape) get a side rail instead of a bottom bar,
    // so the bar does not take a quarter of the height (found on device, M11 Task 11).
    val useRail = showBar && NavigationLayout.useRail(LocalConfiguration.current.screenWidthDp)

    androidx.compose.foundation.layout.Row(modifier) {
    if (useRail) {
        AppNavigationRail(
            currentRoute = currentRoute,
            profileInitial = onboarded.name.trim().firstOrNull()?.uppercaseChar(),
            onSelect = { navController.navigateToTab(it) },
            onOpen = { navController.open(it) }
        )
    }
    Scaffold(
        modifier = Modifier.weight(1f),
        // Screens handle the status bar themselves; the scaffold only reserves the bar's space.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = { if (showBar && !useRail) AppBottomBar(currentRoute) { navController.navigateToTab(it) } }
    ) { innerPadding ->
    androidx.compose.runtime.CompositionLocalProvider(
        com.assistant.ui.components.LocalOpenProfile provides
            if (useRail) null else ({ navController.open(Destinations.PROFILE) })
    ) {
    NavHost(
        navController = navController,
        startDestination = Destinations.HOME,
        modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding())
    ) {
        composable(Destinations.ONBOARDING) {
            val viewModel: OnboardingViewModel = hiltViewModel()
            OnboardingScreen(
                viewModel = viewModel,
                onFinished = { next ->
                    navController.navigate(Destinations.afterSetupRoute(next)) {
                        popUpTo(Destinations.ONBOARDING) { inclusive = true }
                    }
                }
            )
        }

        composable(Destinations.HOME) {
            val homeViewModel: HomeViewModel = hiltViewModel()
            val onboardingViewModel: OnboardingViewModel = hiltViewModel()
            val onboardingState by onboardingViewModel.uiState.collectAsStateWithLifecycle()

            if (!onboardingState.isComplete) {
                // If not onboarded yet, redirect to Onboarding
                OnboardingScreen(
                    viewModel = onboardingViewModel,
                    onFinished = { next ->
                        navController.navigate(Destinations.afterSetupRoute(next)) {
                            popUpTo(Destinations.ONBOARDING) { inclusive = true }
                        }
                    }
                )
            } else {
                HomeScreen(
                    viewModel = homeViewModel,
                    engagement = { com.assistant.feature.home.EngagementCards(hiltViewModel()) },
                    // The missing-model line opens setup, which installs what is missing (PLAN.md U1e).
                    onNavigateToModels = { navController.open(Destinations.SETUP) },
                    onNavigateToSettings = { navController.open(Destinations.SETTINGS) },
                    onNavigateToProfile = { navController.open(Destinations.PROFILE) },
                    onNavigateToProgress = { navController.navigateToTab(Destinations.PROGRESS) },
                    onOpenPriorities = { navController.open(Destinations.LEARNING_PRIORITIES) },
                    onOpenPlan = { navController.open(Destinations.PLAN) },
                    onOpenBaseline = { navController.open(Destinations.BASELINE) },
                    onOpenStories = { navController.open(Destinations.STORIES) },
                    onStartActivity = { activity -> navController.open(Destinations.activityRoute(activity)) },
                    onContinueSession = { session -> navController.open(Destinations.sessionRoute(session)) },
                    onAnalyseInterruptedTake = { name -> navController.open(Destinations.interruptedTakeRoute(name)) },
                    onOpenFeedback = { recordingId -> navController.open(Destinations.evaluationRoute(recordingId = recordingId)) }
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
                },
                navArgument("storyId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("topic") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("interruptedTake") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val exerciseId = backStackEntry.arguments?.getString("exerciseId")
            val storyId = backStackEntry.arguments?.getString("storyId")
            val interruptedTake = backStackEntry.arguments?.getString("interruptedTake")
            val topic = backStackEntry.arguments?.getString("topic")
            val viewModel: PracticeViewModel = hiltViewModel()
            androidx.compose.runtime.LaunchedEffect(exerciseId, storyId, interruptedTake) {
                if (!exerciseId.isNullOrBlank()) {
                    viewModel.selectExerciseById(exerciseId, storyId, topic)
                }
                if (!interruptedTake.isNullOrBlank()) {
                    viewModel.restoreInterruptedTake(interruptedTake)
                }
            }
            PracticeScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToAnalytics = { recordingId ->
                    navController.open(Destinations.analyticsRoute(recordingId))
                }
            )
        }

        composable(Destinations.PLAN) {
            val viewModel: com.assistant.feature.plan.PlanViewModel = hiltViewModel()
            com.assistant.feature.plan.PlanScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onStartActivity = { activity -> navController.open(Destinations.activityRoute(activity)) },
                onOpenBaseline = { navController.open(Destinations.BASELINE) }
            )
        }

        composable(Destinations.RECOMMENDATIONS) {
            val viewModel: RecommendationsViewModel = hiltViewModel()
            RecommendationsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onStartActivity = { activity -> navController.open(Destinations.activityRoute(activity)) },
                // "Set up" opens setup, which installs what is missing (PLAN.md U1e).
                onOpenModels = { navController.open(Destinations.SETUP) }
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
                onNavigateToModels = { navController.open(Destinations.SETUP) },
                onNavigateToEvaluation = { turnId ->
                    navController.open(Destinations.evaluationRoute(turnId = turnId))
                },
                onPractise = { exerciseId -> navController.open(Destinations.practiceRoute(exerciseId)) }
            )
        }

        composable(Destinations.SETUP) {
            com.assistant.feature.setup.SetupScreen(
                onNavigateBack = { navController.popBackStack() },
                onOpenModelManager = { navController.open(Destinations.MODELS) }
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
                onNavigateToModels = { navController.open(Destinations.MODELS) },
                onNavigateToRecordings = { navController.open(Destinations.RECORDINGS) },
                onNavigateToPacks = { navController.open(Destinations.PACKS) },
                onNavigateToProfile = { navController.open(Destinations.PROFILE) },
                onNavigateToPriorities = { navController.open(Destinations.LEARNING_PRIORITIES) },
                onNavigateToProgress = { navController.navigateToTab(Destinations.PROGRESS) },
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
                onNavigateBack = { navController.popBackStack() },
                onOpenFeedback = { recordingId ->
                    navController.open(Destinations.evaluationRoute(recordingId = recordingId))
                }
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
                    navController.open(Destinations.evaluationRoute(recordingId = recordingId))
                },
                onOpenReplay = { recordingId -> navController.open(Destinations.replayRoute(recordingId)) }
            )
        }

        composable(
            route = Destinations.REPLAY,
            arguments = listOf(navArgument("recordingId") { type = NavType.StringType })
        ) {
            val viewModel: com.assistant.feature.replay.ReplayViewModel = hiltViewModel()
            com.assistant.feature.replay.ReplayScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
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
                }
            )
        ) {
            val viewModel: EvaluationViewModel = hiltViewModel()
            EvaluationScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onPractise = { exerciseId -> navController.open(Destinations.practiceRoute(exerciseId)) },
                onReplay = { recordingId -> navController.open(Destinations.replayRoute(recordingId)) }
            )
        }

        composable(Destinations.KNOWLEDGE) {
            val viewModel: KnowledgeLibraryViewModel = hiltViewModel()
            KnowledgeLibraryScreen(
                viewModel = viewModel,
                onOpenPacks = { navController.open(Destinations.PACKS) },
                onPractise = { topic -> navController.open(Destinations.practiceTopicRoute(topic)) }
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
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            ProfileScreen(
                uiState = state,
                onNavigateBack = { navController.popBackStack() },
                onUpdateGoals = viewModel::updateGoals,
                onUpdateItemStatus = viewModel::updateItemStatus,
                onDismissSkill = viewModel::dismissSkill,
                onRestoreSkill = viewModel::restoreSkill,
                onDeleteSkill = viewModel::deleteSkill,
                onAddMemoryItem = viewModel::addMemoryItem,
                onEditMemoryItem = viewModel::editMemoryItem,
                onDeleteMemoryItem = viewModel::deleteMemoryItem,
                onSelectForEvidence = viewModel::selectItemForEvidence,
                onSetEditingItem = viewModel::setEditingItem,
                onSetShowAddDialog = viewModel::setShowAddDialog,
                onSetShowClearAllDialog = viewModel::setShowClearAllDialog,
                onClearAllMemory = viewModel::clearAllPersonalMemory,
                onClearErrorMessage = viewModel::clearErrorMessage,
                onOpenLearningPriorities = { navController.open(Destinations.LEARNING_PRIORITIES) },
                onOpenCommunicationProfile = { navController.open(Destinations.COMMUNICATION_PROFILE) },
                onOpenLens = { navController.open(Destinations.LENS) },
                onStartActivity = { activity -> navController.open(Destinations.activityRoute(activity)) }
            )
        }

        composable(Destinations.LENS) {
            val viewModel: com.assistant.feature.lens.LensViewModel = hiltViewModel()
            com.assistant.feature.lens.LensScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onPractise = { exerciseId -> navController.open(Destinations.practiceRoute(exerciseId)) }
            )
        }

        composable(Destinations.COMMUNICATION_PROFILE) {
            val viewModel: com.assistant.feature.profile.CommunicationProfileViewModel = hiltViewModel()
            com.assistant.feature.profile.CommunicationProfileScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Destinations.BASELINE) {
            val viewModel: com.assistant.feature.baseline.BaselineViewModel = hiltViewModel()
            com.assistant.feature.baseline.BaselineScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onStartTask = { taskId -> navController.open(Destinations.practiceRoute(taskId)) },
                onOpenEvaluation = { recordingId -> navController.open(Destinations.evaluationRoute(recordingId = recordingId)) }
            )
        }

        composable(Destinations.LEARNING_PRIORITIES) {
            val viewModel: com.assistant.feature.goals.LearningPrioritiesViewModel = hiltViewModel()
            com.assistant.feature.goals.LearningPrioritiesScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Destinations.HOW_IT_GOING) {
            val viewModel: com.assistant.feature.howitsgoing.HowItsGoingViewModel = hiltViewModel()
            com.assistant.feature.howitsgoing.HowItsGoingScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Destinations.PROGRESS) {
            val viewModel: ProgressViewModel = hiltViewModel()
            ProgressDashboardScreen(
                viewModel = viewModel,
                onOpenBaseline = { navController.open(Destinations.BASELINE) },
                onOpenHowItsGoing = { navController.open(Destinations.HOW_IT_GOING) },
                onOpenArea = { area -> navController.open(Destinations.areaProgressRoute(area)) },
                onOpenPlan = { navController.open(Destinations.PLAN) }
            )
        }

        composable(
            route = Destinations.AREA_PROGRESS,
            arguments = listOf(navArgument("area") { type = NavType.StringType })
        ) { backStackEntry ->
            // An unknown area is refused, not shown as another one (S9).
            val area = backStackEntry.arguments?.getString("area")
                ?.let { name -> com.assistant.domain.common.FocusArea.entries.firstOrNull { it.name == name } }
            if (area == null) {
                LaunchedEffect(Unit) { navController.popBackStack() }
                return@composable
            }
            // Shares the dashboard's ViewModel so Progress is computed once, not per screen (S4).
            // The area screen opens only from the dashboard; its own entry is a safe fallback.
            val owner = remember(backStackEntry) {
                runCatching { navController.getBackStackEntry(Destinations.PROGRESS) }.getOrDefault(backStackEntry)
            }
            val viewModel: ProgressViewModel = hiltViewModel(owner)
            com.assistant.feature.progress.AreaProgressScreen(
                area = area,
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Destinations.STORIES) {
            val viewModel: com.assistant.feature.story.StoryBankViewModel = hiltViewModel()
            com.assistant.feature.story.StoryBankScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenStory = { storyId -> navController.open(Destinations.storyRoute(storyId)) }
            )
        }

        composable(
            route = Destinations.STORY,
            arguments = listOf(navArgument("storyId") { type = NavType.StringType })
        ) {
            val viewModel: com.assistant.feature.story.StoryViewModel = hiltViewModel()
            com.assistant.feature.story.StoryScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onPractise = { exerciseId, storyId -> navController.open(Destinations.practiceRoute(exerciseId, storyId)) },
                onOpenAnalytics = { recordingId -> navController.open(Destinations.analyticsRoute(recordingId)) },
                onOpenEvaluation = { recordingId -> navController.open(Destinations.evaluationRoute(recordingId = recordingId)) }
            )
        }

        composable(Destinations.PRACTICE_HUB) {
            val viewModel: PracticeHubViewModel = hiltViewModel()
            PracticeHubScreen(
                viewModel = viewModel,
                onOpenChat = { navController.open(Destinations.chatRoute()) },
                onOpenSpeakingPractice = { navController.open(Destinations.practiceRoute(null)) },
                onOpenDrills = { navController.open(Destinations.RECOMMENDATIONS) },
                onOpenBaseline = { navController.open(Destinations.BASELINE) },
                onOpenStories = { navController.open(Destinations.STORIES) },
                onOpenLens = { navController.open(Destinations.LENS) },
                onOpenHistory = { navController.open(Destinations.HISTORY) },
                onStartActivity = { activity -> navController.open(Destinations.activityRoute(activity)) },
                onOpenModels = { navController.open(Destinations.SETUP) }
            )
        }

        composable(Destinations.HISTORY) {
            val viewModel: HistoryViewModel = hiltViewModel()
            HistoryScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onSessionClick = { session ->
                    navController.open(Destinations.sessionRoute(session))
                },
                onOpenFeedback = { recordingId ->
                    navController.open(Destinations.evaluationRoute(recordingId = recordingId))
                }
            )
        }
    }
    }
    }
    }
}

/** The four tabs, shared by the bottom bar and the rail (decision 122, DESIGN-SPEC.md 3.1). */
private val TabItems = listOf(
    Triple(Destinations.HOME, Icons.Outlined.Home, R.string.nav_home),
    Triple(Destinations.KNOWLEDGE, Icons.AutoMirrored.Outlined.MenuBook, R.string.nav_learn),
    Triple(Destinations.PRACTICE_HUB, Icons.Outlined.Mic, R.string.nav_practice),
    Triple(Destinations.PROGRESS, Icons.AutoMirrored.Outlined.TrendingUp, R.string.nav_improve)
)

@Composable
private fun AppBottomBar(currentRoute: String?, onSelect: (String) -> Unit) {
    val selectedTab = TopLevelTabs.tabFor(currentRoute)
    NavigationBar(containerColor = VaagmiTokens.colors.rail) {
        for ((route, icon, label) in TabItems) {
            NavigationBarItem(
                selected = selectedTab == route,
                onClick = { if (currentRoute != route) onSelect(route) },
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(stringResource(label)) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    }
}

@Composable
private fun AppNavigationRail(
    currentRoute: String?,
    profileInitial: Char?,
    onSelect: (String) -> Unit,
    onOpen: (String) -> Unit
) {
    val selectedTab = TopLevelTabs.tabFor(currentRoute)
    androidx.compose.material3.NavigationRail(containerColor = VaagmiTokens.colors.rail) {
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        for ((route, icon, label) in TabItems) {
            androidx.compose.material3.NavigationRailItem(
                selected = selectedTab == route,
                onClick = { if (currentRoute != route) onSelect(route) },
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(stringResource(label)) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        ProfileControl(initial = profileInitial, onOpen = onOpen)
    }
}
