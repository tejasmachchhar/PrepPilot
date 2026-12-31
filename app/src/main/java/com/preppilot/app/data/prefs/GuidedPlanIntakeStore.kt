package com.preppilot.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.preppilot.app.domain.aiplan.GuidedPlanDraft
import com.preppilot.app.domain.aiplan.GuidedPlanDraftCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.guidedPlanDataStore by preferencesDataStore(name = "preppilot_guided_plan")

/** Testable seam for the Guided AI Plan draft store. */
interface GuidedPlanDraftStore {
    val draft: Flow<GuidedPlanDraft>
    suspend fun save(draft: GuidedPlanDraft)
    suspend fun clear()
}

/**
 * Dedicated DataStore file for the Guided AI Plan intake draft and last prompt.
 * It is intentionally separate from AppPreferences and the Room database.
 */
class GuidedPlanIntakeStore(private val context: Context) : GuidedPlanDraftStore {

    private val draftKey = stringPreferencesKey("guided_plan_draft_json")

    override val draft: Flow<GuidedPlanDraft> = context.guidedPlanDataStore.data.map { prefs ->
        GuidedPlanDraftCodec.decode(prefs[draftKey]) ?: GuidedPlanDraft()
    }

    override suspend fun save(draft: GuidedPlanDraft) {
        val encoded = GuidedPlanDraftCodec.encode(draft)
        context.guidedPlanDataStore.edit { prefs ->
            prefs[draftKey] = encoded
        }
    }

    override suspend fun clear() {
        context.guidedPlanDataStore.edit { prefs ->
            prefs.remove(draftKey)
        }
    }
}
