package com.preppilot.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "preppilot_prefs")

/** Lightweight UI state that is not part of the domain database. */
class AppPreferences(private val context: Context) {

    private val selectedProjectKey = longPreferencesKey("selected_project_id")

    val selectedProjectId: Flow<Long?> = context.dataStore.data.map { prefs ->
        prefs[selectedProjectKey]?.takeIf { it > 0 }
    }

    suspend fun setSelectedProject(id: Long) {
        context.dataStore.edit { it[selectedProjectKey] = id }
    }

    suspend fun clearSelectedProject() {
        context.dataStore.edit { it.remove(selectedProjectKey) }
    }
}
