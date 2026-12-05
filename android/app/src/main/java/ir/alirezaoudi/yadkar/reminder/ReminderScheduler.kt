package ir.alirezaoudi.yadkar.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ir.alirezaoudi.yadkar.MainActivity
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.Task

object ReminderScheduler {
    const val CHANNEL_ID = "yadkar_reminders"
    private const val PREFS = "yadkar"
    private const val KEY_NONE = ""

    private fun alarmManager(ctx: Context) = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Never overwrite an existing channel: the user may have customised sound/importance.
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val ch = NotificationChannel(
            CHANNEL_ID,
            ctx.getString(R.string.notification_channel),
            NotificationManager.IMPORTANCE_HIGH
        )
        ch.description = ctx.getString(R.string.notification_channel_desc)
        ch.enableVibration(true)
        ch.vibrationPattern = longArrayOf(0, 250, 200, 250)
        ch.enableLights(true)
        ch.lightColor = Color.parseColor("#7C5CFF")
        ch.lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        ch.setShowBadge(true)
        ch.setSound(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        nm.createNotificationChannel(ch)
    }

    fun channelEnabled(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 26) return true
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = nm.getNotificationChannel(CHANNEL_ID) ?: return false
        return ch.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun canPostNotifications(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Global notifications switch + runtime permission + the reminders channel itself. */
    fun notificationsEnabled(ctx: Context): Boolean =
        canPostNotifications(ctx) && NotificationManagerCompat.from(ctx).areNotificationsEnabled() && channelEnabled(ctx)

    fun canExactAlarms(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return alarmManager(ctx).canScheduleExactAlarms()
    }

    private fun intentFor(ctx: Context, taskId: Long, action: String?): Intent {
        val i = Intent(ctx, ReminderReceiver::class.java)
        if (action != null) i.action = action
        i.putExtra(ReminderLogic.EXTRA_TASK_ID, taskId)
        return i
    }

    private fun requestCode(taskId: Long): Int = taskId.toInt()

    private fun alarmPi(ctx: Context, taskId: Long): PendingIntent =
        PendingIntent.getBroadcast(
            ctx,
            requestCode(taskId),
            intentFor(ctx, taskId, ReminderLogic.ACTION_ALARM),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /**
     * Schedules (or replaces) the alarm for [task].
     * Returns what actually happened so the UI can tell the user instead of failing silently.
     */
    fun schedule(ctx: Context, task: Task): ReminderLogic.ScheduleOutcome {
        val now = System.currentTimeMillis()
        // Keep the old return value for a dead task: callers use it to pick the hint message,
        // and "nothing to schedule" is what they mean by NONE.
        if (task.done || task.deleted) {
            cancel(ctx, task.id)
            return ReminderLogic.ScheduleOutcome.NONE
        }
        val exact = canExactAlarms(ctx)
        val outcome = ReminderLogic.outcomeFor(task.remindMillis, now, exact)
        when (ReminderLogic.alarmAction(task, now, exact)) {
            // A cleared / already-past / completed reminder must not keep an old alarm armed:
            // otherwise the device wakes at a moment the user long ago replaced.
            ReminderLogic.AlarmAction.CANCEL -> cancel(ctx, task.id)
            ReminderLogic.AlarmAction.SCHEDULE_EXACT -> {
                val at = task.remindMillis ?: return outcome
                alarmManager(ctx).setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, at, alarmPi(ctx, task.id)
                )
            }
            ReminderLogic.AlarmAction.SCHEDULE_INEXACT -> {
                val at = task.remindMillis ?: return outcome
                alarmManager(ctx).setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, at, alarmPi(ctx, task.id)
                )
            }
        }
        return outcome
    }

    /** Low-level scheduling used by the boot rescheduler and the 1-minute test button. */
    fun scheduleAt(ctx: Context, taskId: Long, at: Long): ReminderLogic.ScheduleOutcome {
        val now = System.currentTimeMillis()
        val outcome = ReminderLogic.outcomeFor(at, now, canExactAlarms(ctx))
        if (outcome == ReminderLogic.ScheduleOutcome.PAST) {
            // Same rule as [schedule]: a moment that has already passed cannot be armed, and a
            // stale alarm left behind would fire with the wrong task title.
            cancel(ctx, taskId)
            return outcome
        }
        if (outcome == ReminderLogic.ScheduleOutcome.NONE) return outcome
        val pi = alarmPi(ctx, taskId)
        if (outcome == ReminderLogic.ScheduleOutcome.EXACT) {
            alarmManager(ctx).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            alarmManager(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
        return outcome
    }

    fun cancel(ctx: Context, taskId: Long) {
        val am = alarmManager(ctx)
        // Current intent (with explicit action).
        PendingIntent.getBroadcast(
            ctx, requestCode(taskId), intentFor(ctx, taskId, ReminderLogic.ACTION_ALARM),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let { am.cancel(it); it.cancel() }
        // Legacy intent from pre-reset builds (no action) — clears alarms left behind by an in-place update.
        PendingIntent.getBroadcast(
            ctx, requestCode(taskId), intentFor(ctx, taskId, null),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let { am.cancel(it); it.cancel() }
    }

    private fun actionPi(ctx: Context, taskId: Long, action: String, req: Int): PendingIntent {
        val i = intentFor(ctx, taskId, action)
        if (action == ReminderLogic.ACTION_SNOOZE) i.putExtra(ReminderLogic.EXTRA_SNOOZE_MIN, 10)
        return PendingIntent.getBroadcast(
            ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun notifyNow(ctx: Context, task: Task): Boolean {
        if (!canPostNotifications(ctx)) return false
        createChannel(ctx)
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return false
        val openIntent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(ReminderLogic.EXTRA_TASK_ID, task.id)
        }
        val openPi = PendingIntent.getActivity(
            ctx, requestCode(task.id), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val donePi = actionPi(ctx, task.id, ReminderLogic.ACTION_DONE, requestCode(task.id) * 10 + 1)
        val snoozePi = actionPi(ctx, task.id, ReminderLogic.ACTION_SNOOZE, requestCode(task.id) * 10 + 2)
        val body = task.notes.ifBlank { task.project }
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_yadkar)
            .setContentTitle(task.title)
            .setContentText(body)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(if (task.notes.isBlank()) task.title else task.title + "\n" + task.notes)
            )
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(ContextCompat.getColor(ctx, R.color.md_primary))
            .setWhen(task.dueMillis ?: System.currentTimeMillis())
            .setShowWhen(task.dueMillis != null)
            .addAction(R.drawable.ic_check, ctx.getString(R.string.notif_action_done), donePi)
            .addAction(R.drawable.ic_clock, ctx.getString(R.string.notif_action_snooze), snoozePi)
            .build()
        return try {
            NotificationManagerCompat.from(ctx).notify(ReminderLogic.notificationId(task.id), notif)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun cancelNotification(ctx: Context, taskId: Long) {
        NotificationManagerCompat.from(ctx).cancel(ReminderLogic.notificationId(taskId))
    }

    /**
     * Rebuilds every alarm: boot, package update, clock/timezone change and exact-alarm grant.
     * Cancels all known alarms first so cleared reminders cannot fire from a stale PendingIntent.
     */
    fun rescheduleAll(ctx: Context) {
        createChannel(ctx)
        val db = Db(ctx)
        val all = try {
            db.query("1=1", null, "id ASC")
        } finally {
            db.close()
        }
        val now = System.currentTimeMillis()
        all.forEach { cancel(ctx, it.id) }
        ReminderLogic.upcomingAlarms(all, now).forEach { schedule(ctx, it) }
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = ReminderLogic.dayKey(now)
        ReminderLogic.overdueTasks(all, now).forEach { task ->
            val key = ReminderLogic.nudgeStampKey(task.id)
            if (prefs.getString(key, KEY_NONE) != today) {
                val at = ReminderLogic.overdueNudgeAt(now)
                scheduleAt(ctx, task.id, at)
                prefs.edit().putString(key, today).apply()
            }
        }
    }
}
