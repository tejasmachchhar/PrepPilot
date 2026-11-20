package com.preppilot.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.timerDataStore by preferencesDataStore(name = "preppilot_timer")

/**
 * A study timer that survives process death. Elapsed time is derived from the
 * persisted wall-clock start instant plus accumulated paused time, so time is
 * never lost when Android kills the process.
 */
data class TimerState(
    val projectId: Long,
    val topicId: Long?,
    val activityTypeId: Long?,
    val blockId: Long?,
    val label: String,
    val plannedMinutes: Int,
    val accumulatedMs: Long,
    val startedAtMillis: Long?,
) {
    val isRunning: Boolean get() = startedAtMillis != null

    fun elapsedMs(nowMillis: Long = System.currentTimeMillis()): Long {
        val running = startedAtMillis?.let { (nowMillis - it).coerceAtLeast(0) } ?: 0L
        return accumulatedMs + running
    }

    fun elapsedMinutes(nowMillis: Long = System.currentTimeMillis()): Int =
        (elapsedMs(nowMillis) / 60_000.0).toInt()
}

class TimerStore(private val context: Context) {

    private val projectKey = longPreferencesKey("timer_project")
    private val topicKey = longPreferencesKey("timer_topic")
    private val activityKey = longPreferencesKey("timer_activity")
    private val blockKey = longPreferencesKey("timer_block")
    private val labelKey = stringPreferencesKey("timer_label")
    private val plannedKey = intPreferencesKey("timer_planned")
    private val accumulatedKey = longPreferencesKey("timer_accumulated")
    private val startedKey = longPreferencesKey("timer_started")
    private val pausedKey = booleanPreferencesKey("timer_paused")
    private val presentKey = booleanPreferencesKey("timer_present")

    val state: Flow<TimerState?> = context.timerDataStore.data.map { prefs ->
        if (prefs[presentKey] != true) return@map null
        TimerState(
            projectId = prefs[projectKey] ?: 0L,
            topicId = prefs[topicKey],
            activityTypeId = prefs[activityKey],
            blockId = prefs[blockKey],
            label = prefs[labelKey].orEmpty(),
            plannedMinutes = prefs[plannedKey] ?: 0,
            accumulatedMs = prefs[accumulatedKey] ?: 0L,
            startedAtMillis = prefs[startedKey],
        )
    }

    suspend fun start(
        projectId: Long,
        topicId: Long?,
        activityTypeId: Long?,
        blockId: Long?,
        label: String,
        plannedMinutes: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        context.timerDataStore.edit { prefs ->
            prefs[presentKey] = true
            prefs[projectKey] = projectId
            if (topicId != null) prefs[topicKey] = topicId else prefs.remove(topicKey)
            if (activityTypeId != null) prefs[activityKey] = activityTypeId else prefs.remove(activityKey)
            if (blockId != null) prefs[blockKey] = blockId else prefs.remove(blockKey)
            prefs[labelKey] = label
            prefs[plannedKey] = plannedMinutes
            prefs[accumulatedKey] = 0L
            prefs[startedKey] = nowMillis
            prefs[pausedKey] = false
        }
    }

    suspend fun pause(nowMillis: Long = System.currentTimeMillis()) {
        context.timerDataStore.edit { prefs ->
            if (prefs[presentKey] != true) return@edit
            val started = prefs[startedKey] ?: return@edit
            val accumulated = prefs[accumulatedKey] ?: 0L
            prefs[accumulatedKey] = accumulated + (nowMillis - started).coerceAtLeast(0)
            prefs.remove(startedKey)
            prefs[pausedKey] = true
        }
    }

    suspend fun resume(nowMillis: Long = System.currentTimeMillis()) {
        context.timerDataStore.edit { prefs ->
            if (prefs[presentKey] != true) return@edit
            if (prefs[startedKey] != null) return@edit
            prefs[startedKey] = nowMillis
            prefs[pausedKey] = false
        }
    }

    suspend fun clear() {
        context.timerDataStore.edit { prefs ->
            prefs.clear()
        }
    }

    suspend fun updateLabel(label: String) {
        context.timerDataStore.edit { prefs ->
            if (prefs[presentKey] == true) prefs[labelKey] = label
        }
    }
}
