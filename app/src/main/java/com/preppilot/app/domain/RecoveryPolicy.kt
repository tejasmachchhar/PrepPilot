package com.preppilot.app.domain

import com.preppilot.app.data.db.AvailabilityProfileEntity
import kotlin.math.roundToInt

/**
 * Weekly recovery policy: a named slice of the week kept free for catching up.
 *
 * The policy lives on the availability profile and is normalised both in the UI
 * and in the repository, so a hand-edited or migrated row can never produce an
 * invalid reserve.
 */
enum class RecoveryWindowMode(val label: String) {
    /** Last two days of the configured week (default). */
    WEEKEND("Weekend (last 2 days)"),

    /** One chosen weekday. */
    OFF_DAY("An off day"),

    /** Every day with capacity, proportional. */
    BALANCED("Spread evenly"),

    /** No window at all. */
    NONE("No window");

    companion object {
        fun from(value: String?): RecoveryWindowMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: WEEKEND
    }
}

data class RecoveryPolicy(
    val enabled: Boolean = true,
    val mode: RecoveryWindowMode = RecoveryWindowMode.WEEKEND,
    val reservePct: Double = DEFAULT_PCT,
    /** 0 = last two days of the week; 1 = Monday ... 7 = Sunday. */
    val dayOfWeek: Int = 0,
) {
    /** True when the policy actually reserves time. */
    val active: Boolean
        get() = enabled && mode != RecoveryWindowMode.NONE && reservePct > 0.0

    /** Clamp to the supported ranges and keep the fields mutually consistent. */
    fun normalised(): RecoveryPolicy {
        val pct = reservePct.coerceIn(0.0, MAX_PCT)
        val day = if (dayOfWeek in 1..7) dayOfWeek else 0
        val effectiveMode = mode
        return copy(
            enabled = enabled && effectiveMode != RecoveryWindowMode.NONE && pct > 0.0,
            mode = effectiveMode,
            reservePct = pct,
            dayOfWeek = day,
        )
    }

    /** Whole-percent value used by sliders and summaries. */
    fun pctLabel(): Int = reservePct.roundToInt()

    companion object {
        const val MAX_PCT = 25.0
        const val MIN_PCT = 0.0
        const val DEFAULT_PCT = 10.0
        const val STEP_PCT = 1.0

        /** Weeks below this usable size never reserve anything. */
        const val MIN_WEEKLY_MINUTES = 120

        /** A window never takes more than this share of a single day. */
        const val MAX_DAY_SHARE = 0.60

        fun from(profile: AvailabilityProfileEntity?): RecoveryPolicy {
            if (profile == null) return disabled
            return RecoveryPolicy(
                enabled = profile.recoveryEnabled,
                mode = RecoveryWindowMode.from(profile.recoveryMode),
                reservePct = profile.recoveryReservePct,
                dayOfWeek = profile.recoveryDayOfWeek,
            ).normalised()
        }

        val disabled = RecoveryPolicy(
            enabled = false,
            mode = RecoveryWindowMode.NONE,
            reservePct = 0.0,
            dayOfWeek = 0,
        )

        /** New projects start with a visible, modest window. */
        val default = RecoveryPolicy()

        fun from(mode: RecoveryWindowMode, pct: Double, dayOfWeek: Int = 0): RecoveryPolicy =
            RecoveryPolicy(
                enabled = mode != RecoveryWindowMode.NONE,
                mode = mode,
                reservePct = pct,
                dayOfWeek = dayOfWeek,
            ).normalised()
    }
}

/** Writes the policy onto an availability profile without touching other fields. */
fun AvailabilityProfileEntity.withPolicy(policy: RecoveryPolicy): AvailabilityProfileEntity {
    val normalised = policy.normalised()
    return copy(
        recoveryEnabled = normalised.enabled,
        recoveryMode = normalised.mode.name,
        recoveryReservePct = normalised.reservePct,
        recoveryDayOfWeek = normalised.dayOfWeek,
    )
}
