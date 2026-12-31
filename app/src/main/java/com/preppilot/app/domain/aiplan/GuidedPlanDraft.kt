package com.preppilot.app.domain.aiplan

import com.preppilot.app.domain.Dates
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Steps of the Guided AI Plan intake flow. */
enum class GuidedPlanStep {
    FORM,
    PROMPT,
    PASTE,
    REVIEW,
    COMMITTING,
    IMPORTED,
}

/** The persisted Guided AI Plan draft, including the last generated prompt. */
data class GuidedPlanDraft(
    val intake: GuidedPlanIntake = GuidedPlanIntake(),
    val showingPrompt: Boolean = false,
    val prompt: String? = null,
    val promptTemplateId: String? = null,
    val promptTemplateVersion: Int? = null,
    val step: GuidedPlanStep = GuidedPlanStep.FORM,
    val pastedReply: String = "",
    val reviewDocument: GuidedPlanDocument? = null,
    val parseWarnings: List<String> = emptyList(),
    val parseErrors: List<String> = emptyList(),
    val sourceFormat: String? = null,
)

/**
 * Pure JSON codec for the dedicated DataStore draft file. Kept free of Android
 * classes so round-trip behaviour can be tested on the JVM.
 */
object GuidedPlanDraftCodec {

    private const val FORMAT_VERSION = 1

    fun encode(draft: GuidedPlanDraft): String {
        val intake = draft.intake
        val intakeJson = JSONObject().apply {
            put("examName", intake.examName)
            put("conductingBody", intake.conductingBody)
            put("candidateBackground", intake.candidateBackground)
            put("examDateKnown", intake.examDateKnown)
            put("examDate", intake.examDate?.let(Dates::format) ?: JSONObject.NULL)
            put("planLengthDays", intake.planLengthDays)
            put("startDate", intake.startDate?.let(Dates::format) ?: JSONObject.NULL)
            put("studyHours", intake.studyHours.key)
            put("preparationLevel", intake.preparationLevel.key)
            put("preferredMethod", intake.preferredMethod.key)
            put("sourceText", intake.sourceText)
            put("sourceLink", intake.sourceLink)
        }
        return JSONObject().apply {
            put("formatVersion", FORMAT_VERSION)
            put("intake", intakeJson)
            put("showingPrompt", draft.showingPrompt)
            put("prompt", draft.prompt ?: JSONObject.NULL)
            put("promptTemplateId", draft.promptTemplateId ?: JSONObject.NULL)
            put("promptTemplateVersion", draft.promptTemplateVersion ?: JSONObject.NULL)
            put("step", draft.step.name)
            put("pastedReply", draft.pastedReply)
            put(
                "reviewDocumentJson",
                draft.reviewDocument?.let(GuidedPlanDocumentCodec::encode) ?: JSONObject.NULL,
            )
            put("parseWarnings", JSONArray(draft.parseWarnings))
            put("parseErrors", JSONArray(draft.parseErrors))
            put("sourceFormat", draft.sourceFormat ?: JSONObject.NULL)
        }.toString()
    }

    fun decode(raw: String?): GuidedPlanDraft? {
        if (raw.isNullOrBlank()) return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (root.optInt("formatVersion", 0) != FORMAT_VERSION) return null
        val intakeJson = root.optJSONObject("intake") ?: return null
        val intake = GuidedPlanIntake(
            examName = intakeJson.stringOrEmpty("examName"),
            conductingBody = intakeJson.stringOrEmpty("conductingBody"),
            candidateBackground = intakeJson.stringOrEmpty("candidateBackground"),
            examDateKnown = intakeJson.optBoolean("examDateKnown", false),
            examDate = intakeJson.stringOrNull("examDate")?.let(Dates::parse),
            planLengthDays = intakeJson.optInt(
                "planLengthDays",
                GuidedPlanIntake.DEFAULT_PLAN_LENGTH_DAYS,
            ),
            startDate = intakeJson.stringOrNull("startDate")?.let(Dates::parse),
            studyHours = StudyHours.fromKey(intakeJson.stringOrNull("studyHours")),
            preparationLevel = PreparationLevel.fromKey(
                intakeJson.stringOrNull("preparationLevel"),
            ),
            preferredMethod = PreferredMethod.fromKey(
                intakeJson.stringOrNull("preferredMethod"),
            ),
            sourceText = intakeJson.stringOrEmpty("sourceText"),
            sourceLink = intakeJson.stringOrEmpty("sourceLink"),
        )
        return GuidedPlanDraft(
            intake = intake,
            showingPrompt = root.optBoolean("showingPrompt", false),
            prompt = root.stringOrNull("prompt"),
            promptTemplateId = root.stringOrNull("promptTemplateId"),
            promptTemplateVersion = root.intOrNull("promptTemplateVersion"),
            step = root.stringOrNull("step")
                ?.let { name -> GuidedPlanStep.entries.firstOrNull { it.name == name } }
                ?: GuidedPlanStep.FORM,
            pastedReply = root.stringOrEmpty("pastedReply"),
            reviewDocument = root.stringOrNull("reviewDocumentJson")
                ?.let(GuidedPlanDocumentCodec::decode),
            parseWarnings = root.stringList("parseWarnings"),
            parseErrors = root.stringList("parseErrors"),
            sourceFormat = root.stringOrNull("sourceFormat"),
        )
    }

    private fun JSONObject.stringList(key: String): List<String> {
        val array = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            when (val value = array.opt(index)) {
                null, JSONObject.NULL -> null
                is String -> value
                is Number, is Boolean -> value.toString()
                else -> null
            }
        }
    }

    private fun JSONObject.stringOrEmpty(key: String): String =
        if (isNull(key)) "" else optString(key, "")

    private fun JSONObject.stringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key, "").takeIf { it.isNotEmpty() }

    private fun JSONObject.intOrNull(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)
}
