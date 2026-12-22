package com.preppilot.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.preppilot.app.PrepPilotApp
import com.preppilot.app.R
import com.preppilot.app.data.db.NotificationRecordEntity
import com.preppilot.app.domain.Dates
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * Local-only daily reminder. No cloud connection is involved. The worker sends
 * at most one summary notification per day to avoid nagging.
 */
class ReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PrepPilotApp ?: return Result.success()
        val db = app.container.database
        val settings = runCatching { db.settingsDao().getSettings() }.getOrNull() ?: return Result.success()
        if (!settings.notificationsEnabled) return Result.success()

        val today = LocalDate.now()
        val projects = runCatching { db.projectDao().getAll() }.getOrElse { return Result.success() }
            .filter { !it.isArchived }
        if (projects.isEmpty()) return Result.success()

        val messages = mutableListOf<String>()
        projects.forEach { project ->
            if (settings.countdownReminders) {
                val phases = runCatching { db.projectDao().getPhases(project.id) }.getOrDefault(emptyList())
                phases.mapNotNull { phase ->
                    Dates.parse(phase.examDate)?.let { date ->
                        val days = Dates.daysBetween(today, date)
                        if (days in 0..7) phase to days else null
                    }
                }.minByOrNull { it.second }?.let { (phase, days) ->
                    messages += if (days == 0L) "${phase.name} is today — ${project.name}"
                    else "${phase.name} in $days day(s) — ${project.name}"
                }
            }
            val blocks = runCatching {
                db.planDao().getBlocksInRange(project.id, Dates.format(today), Dates.format(today))
            }.getOrDefault(emptyList())
            val sessions = runCatching {
                db.sessionDao().getInRange(project.id, Dates.format(today), Dates.format(today))
            }.getOrDefault(emptyList())
            if (blocks.isNotEmpty() && sessions.none { it.actualMinutes > 0 }) {
                val minutes = blocks.filter { it.status == "PENDING" }.sumOf { it.plannedMinutes }
                if (minutes > 0) {
                    messages += "Today's plan: ${Dates.formatMinutes(minutes)} waiting in ${project.name}"
                }
            }
            if (settings.revisionReminders) {
                val dueRetests = runCatching { db.mockDao().getErrors(project.id) }.getOrDefault(emptyList())
                    .filter { it.status == "RETEST_PENDING" && it.plannedRetestDate == Dates.format(today) }
                if (dueRetests.isNotEmpty()) {
                    messages += "${dueRetests.size} error retest(s) due today — ${project.name}"
                }
            }
            val recovery = runCatching {
                app.container.repository.recoveryPreview(project.id, today)
            }.getOrNull()
            if (recovery != null && recovery.hasWork) {
                val topics = recovery.carryItems.map { it.topicId }.distinct().size
                recoveryReminderMessage(topics, project.name)?.let { messages += it }
            }
        }
        if (messages.isEmpty()) return Result.success()

        ensureChannel(applicationContext)
        post(applicationContext, messages.take(4))
        runCatching {
            db.settingsDao().insertNotification(
                NotificationRecordEntity(
                    projectId = projects.firstOrNull()?.id,
                    type = "DAILY",
                    title = "PrepPilot daily check-in",
                    message = messages.take(4).joinToString(" • "),
                    scheduledAt = System.currentTimeMillis(),
                    sentAt = System.currentTimeMillis(),
                ),
            )
        }
        return Result.success()
    }

    private fun post(context: Context, messages: List<String>) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("PrepPilot — stay on plan")
            .setContentText(messages.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(messages.joinToString("\n")))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }

    companion object {
        const val CHANNEL_ID = "preppilot_daily"
        const val NOTIFICATION_ID = 4101

        /** Daily reminder line for pending recovery, or null when there is none. */
        fun recoveryReminderMessage(pendingTopics: Int, projectName: String): String? =
            if (pendingTopics > 0) "$pendingTopics topic(s) pending recovery — $projectName" else null

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_reminders),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.notif_channel_reminders_desc)
            }
            manager.createNotificationChannel(channel)
        }
    }
}

object ReminderScheduler {

    private const val WORK_NAME = "preppilot-daily-reminder"

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    fun schedule(context: Context, hour: Int, minute: Int) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        if (!next.isAfter(now)) next = next.plusDays(1)
        val delay = Duration.between(now, next).toMillis().coerceAtLeast(60_000L)
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }
}
