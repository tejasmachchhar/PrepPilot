package com.preppilot.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.preppilot.app.PrepPilotApp
import com.preppilot.app.data.db.AppSettingsEntity
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.prefs.GuidedPlanDraftStore
import com.preppilot.app.data.prefs.TimerStore
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppViewModel(application: Application) : AndroidViewModel(application) {
    val repository: PrepRepository = (application as PrepPilotApp).container.repository
    val timerStore: TimerStore = (application as PrepPilotApp).container.timerStore
    val guidedPlanIntakeStore: GuidedPlanDraftStore =
        (application as PrepPilotApp).container.guidedPlanIntakeStore

    val projects: StateFlow<List<ProjectEntity>> = repository.projects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<AppSettingsEntity> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettingsEntity())

    val selectedProjectId: StateFlow<Long?> = repository.selectedProjectId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val selectedProject: StateFlow<ProjectEntity?> = combine(projects, selectedProjectId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull { !it.isArchived } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    init {
        viewModelScope.launch {
            projects.collect { list ->
                _ready.value = true
                val current = selectedProjectId.value
                if (list.isNotEmpty() && (current == null || list.none { it.id == current })) {
                    val fallback = list.firstOrNull { !it.isArchived } ?: list.first()
                    repository.setSelectedProject(fallback.id)
                }
            }
        }
    }

    fun selectProject(id: Long) {
        viewModelScope.launch { repository.setSelectedProject(id) }
    }

    fun createProject(draft: com.preppilot.app.data.repo.NewProjectDraft, onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = repository.createProject(draft)
            onCreated(id)
        }
    }
}

inline fun <reified T : ViewModel> viewModelFactory(crossinline create: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = create() as VM
    }

fun AppSettingsEntity.isDark(systemDark: Boolean): Boolean = when (runCatching { ThemeMode.valueOf(themeMode) }.getOrDefault(ThemeMode.SYSTEM)) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> systemDark
}
