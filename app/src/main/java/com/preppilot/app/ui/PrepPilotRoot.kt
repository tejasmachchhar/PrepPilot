package com.preppilot.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.preppilot.app.data.repo.NewProjectDraft
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.syllabusimport.ImportMode
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.viewModelFactory
import com.preppilot.app.ui.screens.AvailabilityScreen
import com.preppilot.app.ui.screens.BackupScreen
import com.preppilot.app.ui.screens.HomeScreen
import com.preppilot.app.ui.screens.GuidedPlanIntakeScreen
import com.preppilot.app.ui.screens.GuidedPlanIntakeViewModel
import com.preppilot.app.ui.screens.GuidedPlanScreen
import com.preppilot.app.ui.screens.GuidedTrackerScreen
import com.preppilot.app.ui.screens.InsightsScreen
import com.preppilot.app.ui.screens.IntegrityScreen
import com.preppilot.app.ui.screens.PlannerScreen
import com.preppilot.app.ui.screens.RecoveryScreen
import com.preppilot.app.ui.screens.SettingsScreen
import com.preppilot.app.ui.screens.StudyScreen
import com.preppilot.app.ui.screens.ImportWizardScreen
import com.preppilot.app.ui.screens.SyllabusScreen
import com.preppilot.app.ui.screens.TopicScreen
import com.preppilot.app.ui.screens.WelcomeScreen
import com.preppilot.app.ui.screens.WizardScreen
import com.preppilot.app.ui.screens.WizardViewModel
import kotlinx.coroutines.launch

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("home", "Home", Icons.Filled.Home),
    Tab("planner", "Planner", Icons.Filled.CalendarMonth),
    Tab("study", "Study", Icons.Filled.Timer),
    Tab("syllabus", "Syllabus", Icons.Filled.MenuBook),
    Tab("insights", "Insights", Icons.Filled.Insights),
)

@Composable
fun PrepPilotRoot(appVm: AppViewModel) {
    val projects by appVm.projects.collectAsStateWithLifecycle()
    val nav = rememberNavController()

    var showWizard by rememberSaveable { mutableStateOf(false) }
    var wizardProjectId by rememberSaveable { mutableLongStateOf(0L) }
    var wizardStep by rememberSaveable { mutableIntStateOf(1) }
    var showStandaloneBackup by rememberSaveable { mutableStateOf(false) }
    var showGuidedPlan by rememberSaveable { mutableStateOf(false) }
    /** Import/wizard flows can finish before the NavHost exists. */
    var pendingDestination by rememberSaveable { mutableStateOf<String?>(null) }
    /** Project created from Welcome so the AI reply has somewhere to land. */
    var aiShellProjectId by rememberSaveable { mutableLongStateOf(0L) }
    var showAiImport by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val openNewProject = {
        wizardProjectId = 0L
        wizardStep = 1
        showWizard = true
    }
    val continueSetup: (Long) -> Unit = { id ->
        val step = projects.firstOrNull { it.id == id }?.onboardingStep ?: 1
        wizardProjectId = id
        wizardStep = step.coerceIn(0, 6)
        showWizard = true
    }
    val editSetup: (Long) -> Unit = { id ->
        wizardProjectId = id
        wizardStep = 1
        showWizard = true
    }

    val finishAiImport: (Boolean) -> Unit = { openPlanner ->
        val id = aiShellProjectId
        showAiImport = false
        aiShellProjectId = 0L
        if (id > 0L) {
            scope.launch {
                val discarded = appVm.repository.discardImportShell(id)
                if (!discarded) {
                    appVm.selectProject(id)
                    pendingDestination = if (openPlanner) "planner" else "home"
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (projects.isEmpty()) {
            WelcomeScreen(
                onStartSetup = openNewProject,
                onRestoreBackup = { showStandaloneBackup = true },
                onCreateAiPlan = { showGuidedPlan = true },
                onImportWithAi = { examName, examDate ->
                    val today = Dates.today()
                    val name = examName.trim().ifBlank { "My exam" }
                    appVm.createProject(
                        NewProjectDraft(
                            name = name,
                            examName = name,
                            startDate = today,
                            endDate = if (examDate.isBefore(today)) today.plusWeeks(12) else examDate,
                            onboardingStep = 0,
                        ),
                    ) { id ->
                        aiShellProjectId = id
                        showAiImport = true
                    }
                },
            )
        } else {
            MainScaffold(
                appVm = appVm,
                nav = nav,
                pendingDestination = pendingDestination,
                onDestinationHandled = { pendingDestination = null },
                onNewProject = openNewProject,
                onContinueSetup = continueSetup,
                onEditSetup = editSetup,
            )
        }

        if (showStandaloneBackup) {
            BackupScreen(
                appVm = appVm,
                onBack = { showStandaloneBackup = false },
            )
        }

        if (showGuidedPlan) {
            val guidedPlanVm: GuidedPlanIntakeViewModel = viewModel(
                key = "guided-plan-intake",
                factory = viewModelFactory {
                    GuidedPlanIntakeViewModel(
                        store = appVm.guidedPlanIntakeStore,
                        importer = appVm.repository,
                    )
                },
            )
            GuidedPlanIntakeScreen(
                vm = guidedPlanVm,
                onBack = { showGuidedPlan = false },
                onImported = { projectId ->
                    showGuidedPlan = false
                    appVm.selectProject(projectId)
                    pendingDestination = "guided-plan?imported=true"
                },
            )
        }

        if (showAiImport && aiShellProjectId > 0L) {
            ImportWizardScreen(
                appVm = appVm,
                projectId = aiShellProjectId,
                modeArg = ImportMode.INITIAL.name,
                sessionIdArg = null,
                onBack = { finishAiImport(false) },
                onOpenPlanner = { finishAiImport(true) },
            )
        }

        if (showWizard) {
            val wizardVm: WizardViewModel = viewModel(
                key = "wizard-$wizardProjectId",
                factory = viewModelFactory { WizardViewModel(appVm.repository, wizardProjectId) },
            )
            WizardScreen(
                vm = wizardVm,
                startStep = wizardStep,
                onExit = { showWizard = false },
                onFinished = {
                    showWizard = false
                    wizardVm.projectId.value?.let { id ->
                        appVm.selectProject(id)
                        pendingDestination = "home"
                    }
                },
            )
        }
    }
}

/** Keeps the NavHost composed while the selected project is still resolving. */
@Composable
private fun ProjectGate(projectId: Long?, content: @Composable (Long) -> Unit) {
    if (projectId == null) {
        Box(Modifier.fillMaxSize()) { LoadingState() }
    } else {
        content(projectId)
    }
}

@Composable
private fun MainScaffold(
    appVm: AppViewModel,
    nav: NavHostController,
    pendingDestination: String?,
    onDestinationHandled: () -> Unit,
    onNewProject: () -> Unit,
    onContinueSetup: (Long) -> Unit,
    onEditSetup: (Long) -> Unit,
) {
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val graphReady = backStack != null
    val selected by appVm.selectedProject.collectAsStateWithLifecycle()
    val projectId = selected?.id
    val showBar = graphReady && projectId != null && TABS.any { it.route == route }

    LaunchedEffect(pendingDestination, projectId, graphReady) {
        val destination = pendingDestination ?: return@LaunchedEffect
        if (projectId == null || !graphReady) return@LaunchedEffect
        nav.navigate(destination) {
            popUpTo("home") { inclusive = false }
            launchSingleTop = true
        }
        onDestinationHandled()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBar) {
                NavigationBar(modifier = Modifier.imePadding()) {
                    TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            composable("home") {
                ProjectGate(projectId) { id ->
                    HomeScreen(
                        appVm = appVm,
                        projectId = id,
                        onOpenSettings = { nav.navigate("settings") },
                        onOpenPlanner = { nav.navigate("planner") },
                        onOpenStudy = { nav.navigate("study") },
                        onOpenSyllabus = { nav.navigate("syllabus") },
                        onOpenInsights = { nav.navigate("insights") },
                        onOpenTopic = { nav.navigate("topic/$it") },
                        onContinueSetup = onContinueSetup,
                        onNewProject = onNewProject,
                        onOpenRecovery = { nav.navigate("recovery") },
                        onAddMaterials = {
                            nav.navigate("import/$id?mode=MATERIALS_ONLY&sessionId=-1")
                        },
                        onOpenGuidedPlan = { nav.navigate("guided-plan") },
                        onOpenGuidedTracker = { nav.navigate("guided-tracker") },
                    )
                }
            }
            composable("planner") {
                ProjectGate(projectId) { id ->
                    PlannerScreen(
                        appVm = appVm,
                        projectId = id,
                        onOpenRecovery = { nav.navigate("recovery") },
                    )
                }
            }
            composable("study") {
                ProjectGate(projectId) { id ->
                    StudyScreen(
                        appVm = appVm,
                        projectId = id,
                        onOpenPlanner = { nav.navigate("planner") },
                    )
                }
            }
            composable("syllabus") {
                ProjectGate(projectId) { id ->
                    SyllabusScreen(
                        appVm = appVm,
                        projectId = id,
                        onOpenTopic = { nav.navigate("topic/$it") },
                        onImportSyllabus = { mode ->
                            nav.navigate("import/$id?mode=$mode")
                        },
                    )
                }
            }
            composable(
                route = "import/{projectId}?mode={mode}&sessionId={sessionId}",
                arguments = listOf(
                    navArgument("projectId") { type = NavType.LongType },
                    navArgument("mode") {
                        type = NavType.StringType
                        defaultValue = "INITIAL"
                    },
                    navArgument("sessionId") {
                        type = NavType.StringType
                        defaultValue = "-1"
                    },
                ),
            ) { entry ->
                val importProjectId = entry.arguments?.getLong("projectId")
                    ?.takeIf { it > 0 }
                    ?: projectId
                ProjectGate(importProjectId) { id ->
                    ImportWizardScreen(
                        appVm = appVm,
                        projectId = id,
                        modeArg = entry.arguments?.getString("mode"),
                        sessionIdArg = entry.arguments?.getString("sessionId"),
                        onBack = { nav.popBackStack() },
                        onOpenPlanner = { nav.navigate("planner") },
                        onAddMaterials = {
                            nav.navigate(
                                "import/$id?mode=MATERIALS_ONLY&sessionId=-1",
                            ) {
                                popUpTo("import/{projectId}?mode={mode}&sessionId={sessionId}") {
                                    inclusive = true
                                }
                            }
                        },
                    )
                }
            }
            composable("insights") {
                ProjectGate(projectId) { id ->
                    InsightsScreen(appVm = appVm, projectId = id)
                }
            }
            composable("settings") {
                ProjectGate(projectId) { id ->
                    SettingsScreen(
                        appVm = appVm,
                        projectId = id,
                        onBack = { nav.popBackStack() },
                        onOpenBackup = { nav.navigate("backup") },
                        onOpenAvailability = { nav.navigate("availability") },
                        onOpenIntegrity = { nav.navigate("integrity") },
                        onOpenPlanner = { nav.navigate("planner") },
                        onEditSetup = { onEditSetup(id) },
                    )
                }
            }
            composable("backup") {
                BackupScreen(appVm = appVm, onBack = { nav.popBackStack() })
            }
            composable("integrity") {
                ProjectGate(projectId) { id ->
                    IntegrityScreen(
                        appVm = appVm,
                        projectId = id,
                        onBack = { nav.popBackStack() },
                    )
                }
            }
            composable("availability") {
                ProjectGate(projectId) { id ->
                    AvailabilityScreen(
                        appVm = appVm,
                        projectId = id,
                        onBack = { nav.popBackStack() },
                    )
                }
            }
            composable(
                route = "guided-plan?imported={imported}",
                arguments = listOf(
                    navArgument("imported") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                ),
            ) { entry ->
                val justImported = entry.arguments?.getBoolean("imported") == true
                ProjectGate(projectId) { id ->
                    GuidedPlanScreen(
                        appVm = appVm,
                        projectId = id,
                        onBack = { nav.popBackStack() },
                        justImported = justImported,
                        onOpenTracker = { nav.navigate("guided-tracker") },
                    )
                }
            }
            composable("guided-tracker") {
                ProjectGate(projectId) { id ->
                    GuidedTrackerScreen(
                        appVm = appVm,
                        projectId = id,
                        onBack = { nav.popBackStack() },
                        onOpenPlan = { nav.navigate("guided-plan") },
                    )
                }
            }
            composable("recovery") {
                ProjectGate(projectId) { id ->
                    RecoveryScreen(
                        appVm = appVm,
                        projectId = id,
                        onBack = { nav.popBackStack() },
                        onOpenPlanner = { nav.navigate("planner") },
                    )
                }
            }
            composable("topic/{topicId}") { entry ->
                val topicId = entry.arguments?.getString("topicId")?.toLongOrNull() ?: 0L
                ProjectGate(projectId) { id ->
                    TopicScreen(
                        appVm = appVm,
                        projectId = id,
                        topicId = topicId,
                        onBack = { nav.popBackStack() },
                        onDeleted = { nav.popBackStack() },
                    )
                }
            }
        }
    }
}
