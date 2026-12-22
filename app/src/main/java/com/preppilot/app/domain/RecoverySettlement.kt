package com.preppilot.app.domain

import com.preppilot.app.data.db.WeeklyReviewEntity
import java.time.LocalDate

/** Result of one accepted recovery review. */
data class RecoverySettlement(
    val review: WeeklyReviewEntity,
    val placedMinutes: Int,
    val overflowMinutes: Int,
    val shieldSpent: Boolean,
    val shieldEarned: Boolean,
    val streakAfter: Int,
) {
    companion object {
        fun fromReview(review: WeeklyReviewEntity): RecoverySettlement = RecoverySettlement(
            review = review,
            placedMinutes = review.placedMinutes,
            overflowMinutes = review.overflowMinutes,
            shieldSpent = review.shieldSpent,
            shieldEarned = review.shieldEarned,
            streakAfter = review.streakAfter,
        )
    }
}

/**
 * Recovery needs a shield and the caller has not confirmed recovering anyway.
 * The UI turns this into the "Recover without a shield" confirmation.
 */
class ShieldRequiredException(
    val targetWeekStart: LocalDate,
) : IllegalStateException(
    "A recovery shield is needed for the week of ${Dates.pretty(targetWeekStart)}. " +
        "Confirm to recover without one and restart the streak.",
)

/** Nothing in the window can take the selected carry-over work. */
class RecoveryWindowFullException(
    val overflowMinutes: Int,
) : IllegalStateException(
    "The recovery window is full. ${Dates.formatMinutes(overflowMinutes)} does not fit this week.",
)
