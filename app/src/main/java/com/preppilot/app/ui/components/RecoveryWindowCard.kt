package com.preppilot.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.RecoveryPolicy
import com.preppilot.app.domain.RecoveryWindowMode
import com.preppilot.app.domain.RecoveryWindows
import kotlin.math.ceil

/**
 * Shared control for the weekly recovery window.
 *
 * It is used verbatim by the setup wizard and the Availability screen so the
 * wording, ranges and live math can never drift apart. The card owns no state:
 * the caller keeps the policy and persists it.
 */
@Composable
fun RecoveryWindowCard(
    policy: RecoveryPolicy,
    weeklyUsableMinutes: Int,
    onPolicyChange: (RecoveryPolicy) -> Unit,
    modifier: Modifier = Modifier,
    remainingContentMinutes: Int? = null,
    enabled: Boolean = true,
    showImpact: Boolean = true,
) {
    val reserve = if (policy.active) {
        RecoveryWindows.reserveFor(weeklyUsableMinutes, policy)
    } else {
        0
    }
    val weeklyContent = (weeklyUsableMinutes - reserve).coerceAtLeast(0)

    SectionCard(
        title = "Weekly recovery window",
        subtitle = "A small gap each week keeps a bad day from becoming a lost month.",
        modifier = modifier,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Keep time free to catch up", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Unfinished topics move into this window instead of piling up.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = policy.enabled,
                onCheckedChange = { on ->
                    onPolicyChange(
                        if (on) {
                            policy.copy(
                                enabled = true,
                                mode = if (policy.mode == RecoveryWindowMode.NONE) {
                                    RecoveryWindowMode.WEEKEND
                                } else {
                                    policy.mode
                                },
                                reservePct = policy.reservePct.coerceAtLeast(5.0),
                            ).normalised()
                        } else {
                            policy.copy(enabled = false).normalised()
                        },
                    )
                },
                enabled = enabled,
                modifier = Modifier.semantics {
                    contentDescription = "Weekly recovery window"
                    stateDescription = if (policy.enabled) "On" else "Off"
                },
            )
        }

        if (!policy.enabled) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Recovery is off. Missed blocks stay overdue and new content still uses the whole week.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }

        Spacer(Modifier.height(10.dp))
        Text("When should the window open?", style = MaterialTheme.typography.labelMedium)
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RecoveryWindowMode.entries
                .filter { it != RecoveryWindowMode.NONE }
                .forEach { mode ->
                    FilterChip(
                        selected = policy.mode == mode,
                        onClick = { onPolicyChange(policy.copy(mode = mode).normalised()) },
                        label = { Text(mode.label) },
                        enabled = enabled && policy.enabled,
                    )
                }
        }

        if (policy.mode == RecoveryWindowMode.OFF_DAY) {
            Spacer(Modifier.height(8.dp))
            Text("Which day?", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DayNames.forEachIndexed { index, name ->
                    val dow = index + 1
                    FilterChip(
                        selected = policy.dayOfWeek == dow,
                        onClick = { onPolicyChange(policy.copy(dayOfWeek = dow).normalised()) },
                        label = { Text(name) },
                        enabled = enabled && policy.enabled,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Keep free each week", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Between 5% and 25% of your study time",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ReserveStepper(
                percent = policy.pctLabel(),
                enabled = enabled && policy.enabled,
                onChange = { pct ->
                    onPolicyChange(policy.copy(reservePct = pct.toDouble()).normalised())
                },
            )
        }

        Spacer(Modifier.height(6.dp))
        if (weeklyUsableMinutes < RecoveryPolicy.MIN_WEEKLY_MINUTES) {
            InfoBanner(
                "Your configured week is too small for a recovery window. Recovery will start once the week has at least 2 h of study time.",
                BannerTone.WARNING,
            )
        } else if (reserve == 0) {
            InfoBanner(
                "At this size the reserve is smaller than one study block, so nothing is held this week.",
                BannerTone.INFO,
            )
        }

        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Kept free: ${Dates.formatMinutes(reserve)} each week.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (showImpact) {
                    Text(
                        "New content: ${Dates.formatMinutes(weeklyContent)} a week " +
                            "(was ${Dates.formatMinutes(weeklyUsableMinutes)}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (remainingContentMinutes != null) {
                        val withWeeks = weeksNeeded(remainingContentMinutes, weeklyContent)
                        val withoutWeeks = weeksNeeded(remainingContentMinutes, weeklyUsableMinutes)
                        val extra = (withWeeks - withoutWeeks).coerceAtLeast(0)
                        if (extra > 0) {
                            Text(
                                "At your remaining workload this adds about $extra extra week" +
                                    (if (extra == 1) "" else "s") + " to the plan.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text(
                    recoveryWindowSummary(policy, reserve),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "Finishing a week as planned may earn a shield, up to 3. Using a shield keeps your clean-week streak. " +
                "Recovery is part of the plan, not a failure.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReserveStepper(percent: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
            onClick = { onChange((percent - 1).coerceAtLeast(5)) },
            enabled = enabled && percent > 5,
            shape = CircleShape,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            modifier = Modifier
                .size(40.dp)
                .semantics { contentDescription = "Decrease recovery reserve" },
        ) {
            Text("−", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            "$percent%",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .width(52.dp)
                .semantics { stateDescription = "Reserve $percent percent of each week" },
        )
        OutlinedButton(
            onClick = { onChange((percent + 1).coerceAtMost(RecoveryPolicy.MAX_PCT.toInt())) },
            enabled = enabled && percent < RecoveryPolicy.MAX_PCT,
            shape = CircleShape,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            modifier = Modifier
                .size(40.dp)
                .semantics { contentDescription = "Increase recovery reserve" },
        ) {
            Text("+", style = MaterialTheme.typography.titleMedium)
        }
    }
}

private val DayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

private fun weeksNeeded(minutes: Int, perWeek: Int): Int {
    if (minutes <= 0) return 0
    if (perWeek <= 0) return Int.MAX_VALUE / 2
    return ceil(minutes.toDouble() / perWeek).toInt()
}

private fun recoveryWindowSummary(policy: RecoveryPolicy, reserve: Int): String = when (policy.mode) {
    RecoveryWindowMode.WEEKEND -> "This week's window: the last two days of the week · ${Dates.formatMinutes(reserve)}."
    RecoveryWindowMode.OFF_DAY -> "This week's window: ${DayNames.getOrElse((policy.dayOfWeek - 1).coerceIn(0, 6)) { "one day" }} · ${Dates.formatMinutes(reserve)}."
    RecoveryWindowMode.BALANCED -> "This week's window: spread over the days with free time · ${Dates.formatMinutes(reserve)}."
    RecoveryWindowMode.NONE -> "No recovery window."
}
