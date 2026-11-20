package com.preppilot.app.domain

/**
 * Transparent workload estimation for imported syllabus topics.
 *
 * The estimator is pure and deterministic. It never treats AI-provided data as an
 * authoritative exam fact; every result is an editable estimate.
 */
object WorkloadEstimator {

    data class Config(
        val minutesPerQuestion: Double = 2.0,
        val baseWorkloadHours: Double = 6.0,
        val paceMultiplier: Double = 1.0,
        val minTopicHours: Double = 0.5,
        val maxTopicHours: Double = 40.0,
        val prerequisiteFactor: Double = 0.1,
        val easyHours: Double = 4.0,
        val mediumHours: Double = 6.0,
        val hardHours: Double = 8.0,
    )

    data class Input(
        val difficulty: String? = null,
        val targetQuestionCount: Int? = null,
        val weightagePercent: Double? = null,
        val subtopicCount: Int = 0,
        val prerequisiteCount: Int = 0,
    )

    fun estimate(input: Input, config: Config = Config()): Double {
        val baseMinutes = when {
            input.targetQuestionCount != null && input.targetQuestionCount > 0 ->
                input.targetQuestionCount * config.minutesPerQuestion

            input.weightagePercent != null && input.weightagePercent > 0.0 ->
                config.baseWorkloadHours * 60.0 * (input.weightagePercent / 100.0)

            else -> difficultyHours(input.difficulty, config) * 60.0
        }

        val prerequisiteMultiplier = 1.0 + (input.prerequisiteCount.coerceAtLeast(0) * config.prerequisiteFactor)
        val pacedMinutes = baseMinutes * prerequisiteMultiplier * config.paceMultiplier.coerceAtLeast(0.1)
        val hours = (pacedMinutes / 60.0).coerceIn(config.minTopicHours, config.maxTopicHours)
        return (kotlin.math.round(hours * 4.0) / 4.0).coerceAtLeast(config.minTopicHours)
    }

    fun distributeSubtopics(totalHours: Double, subtopicCount: Int, config: Config = Config()): List<Double> {
        if (subtopicCount <= 0) return emptyList()
        val perTopic = (kotlin.math.round((totalHours / subtopicCount) * 4.0) / 4.0)
            .coerceAtLeast(config.minTopicHours)
        return List(subtopicCount) { perTopic }
    }

    private fun difficultyHours(difficulty: String?, config: Config): Double =
        when (difficulty?.trim()?.lowercase()) {
            "easy" -> config.easyHours
            "hard" -> config.hardHours
            else -> config.mediumHours
        }
}
