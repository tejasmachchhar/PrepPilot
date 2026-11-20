package com.preppilot.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.viewModelFactory
import com.preppilot.app.ui.screens.AvailabilityScreen
import com.preppilot.app.ui.screens.BackupScreen
import com.preppilot.app.ui.screens.HomeScreen
import com.preppilot.app.ui.screens.InsightsScreen
import com.preppilot.app.ui.screens.IntegrityScreen
import com.preppilot.app.ui.screens.PlannerScreen
import com.preppilot.app.ui.screens.SettingsScreen
import com.preppilot.app.ui.screens.StudyScreen
import com.preppilot.app.ui.screens.SyllabusImportScreen
import com.preppilot.app.ui.screens.SyllabusScreen
import com.preppilot.app.ui.screens.TopicScreen
import com.preppilot.app.ui.screens.WelcomeScreen
import com.preppilot.app.ui.screens.WizardScreen
import com.preppilot.app.ui.screens.WizardViewModel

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

    Box(Modifier.fillMaxSize()) {
        if (projects.isEmpty()) {
            WelcomeScreen(
                onStartSetup = openNewProject,
                onRestoreBackup = { showStandaloneBackup = true },
            )
        } else {
            MainScaffold(
                appVm = appVm,
                nav = nav,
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
                    wizardVm.projectId.value?.let { id -> appVm.selectProject(id) }
                    nav.navigate("home") {
                        popUpTo(nav.graph.findStartDestination().id) { inclusive = false }
                        launchSingleTop = true
                    }
                },
            )
        }
    }
}

@Composable
private fun MainScaffold(
    appVm: AppViewModel,
    nav: NavHostController,
    onNewProject: () -> Unit,
    onContinueSetup: (Long) -> Unit,
    onEditSetup: (Long) -> Unit,
) {
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = TABS.any { it.route == route }
    val selected by appVm.selectedProject.collectAsStateWithLifecycle()
    val projectId = selected?.id

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBar) {
                NavigationBar {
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
        if (projectId == null) {
            Box(Modifier.fillMaxSize().padding(padding)) { LoadingState() }
            return@Scaffold
        }
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            composable("home") {
                HomeScreen(
                    appVm = appVm,
                    projectId = projectId,
                    onOpenSettings = { nav.navigate("settings") },
                    onOpenPlanner = { nav.navigate("planner") },
                    onOpenStudy = { nav.navigate("study") },
                    onOpenSyllabus = { nav.navigate("syllabus") },
                    onOpenInsights = { nav.navigate("insights") },
                    onOpenTopic = { nav.navigate("topic/$it") },
                    onContinueSetup = onContinueSetup,
                    onNewProject = onNewProject,
                )
            }
            composable("planner") {
                PlannerScreen(appVm = appVm, projectId = projectId)
            }
            composable("study") {
                StudyScreen(appVm = appVm, projectId = projectId, onOpenPlanner = { nav.navigate("planner") })
            }
            composable("syllabus") {
                SyllabusScreen(
                    appVm = appVm,
                    projectId = projectId,
                    onOpenTopic = { nav.navigate("topic/$it") },
                    onImportSyllabus = { nav.navigate("syllabusImport/$projectId") },
                )
            }
            composable("syllabusImport/{projectId}") { entry ->
                val importProjectId = entry.arguments?.getString("projectId")?.toLongOrNull() ?: projectId
                SyllabusImportScreen(
                    appVm = appVm,
                    projectId = importProjectId,
                    onBack = { nav.popBackStack() },
                    onOpenPlanner = { nav.navigate("planner") },
                )
            }
            composable("insights") {
                InsightsScreen(appVm = appVm, projectId = projectId)
            }
            composable("settings") {
                SettingsScreen(
                    appVm = appVm,
                    projectId = projectId,
                    onBack = { nav.popBackStack() },
                    onOpenBackup = { nav.navigate("backup") },
                    onOpenAvailability = { nav.navigate("availability") },
                    onOpenIntegrity = { nav.navigate("integrity") },
                    onOpenPlanner = { nav.navigate("planner") },
                    onEditSetup = { onEditSetup(projectId) },
                )
            }
            composable("backup") {
                BackupScreen(appVm = appVm, onBack = { nav.popBackStack() })
            }
            composable("integrity") {
                IntegrityScreen(
                    appVm = appVm,
                    projectId = projectId,
                    onBack = { nav.popBackStack() },
                )
            }
            composable("availability") {
                AvailabilityScreen(
                    appVm = appVm,
                    projectId = projectId,
                    onBack = { nav.popBackStack() },
                )
            }
            composable("topic/{topicId}") { entry ->
                val topicId = entry.arguments?.getString("topicId")?.toLongOrNull() ?: 0L
                TopicScreen(
                    appVm = appVm,
                    projectId = projectId,
                    topicId = topicId,
                    onBack = { nav.popBackStack() },
                    onDeleted = { nav.popBackStack() },
                )
            }
        }
    }
}
