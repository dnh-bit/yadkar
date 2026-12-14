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
import ir.alirezaoudi.yadkar.data.PersianDisplay
import ir.alirezaoudi.yadkar.data.Task

object ReminderScheduler {
    const val CHANNEL_ID = "yadkar_reminders"
    private const val PREFS = "yadkar"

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

    internal const val ORIGINAL = "reminder_original"
    private const val NUMBER = "reminder_number"
    private const val OVERDUE = -1

    // All three kinds replace the same PendingIntent. Extras are delivery guards, not identity.
    private fun arm(ctx: Context, id: Long, original: Long, at: Long, number: Int = 0): ReminderLogic.ScheduleOutcome {
        val intent = intentFor(ctx, id, ReminderLogic.ACTION_ALARM)
            .putExtra(ORIGINAL, original).putExtra(NUMBER, number)
        val pi = PendingIntent.getBroadcast(ctx, requestCode(id), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val am = alarmManager(ctx)
        try {
            if (canExactAlarms(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                return ReminderLogic.ScheduleOutcome.EXACT
            }
        } catch (_: SecurityException) {
            // Access may have been revoked between the permission check and setExact.
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        return ReminderLogic.ScheduleOutcome.INEXACT
    }

    @Synchronized
    fun schedule(ctx: Context, task: Task): ReminderLogic.ScheduleOutcome {
        val now = System.currentTimeMillis()
        val cycle = NagStore(ctx).get(task.id)
        if (cycle != null && cycle.matches(task)) {
            // A title edit or an unrelated sync must not cancel a repeat or replay the original.
            return restoreCycle(ctx, task, cycle, NagSettings.load(ctx), now)
        }
        if (cycle != null || task.done || task.deleted || task.archived || task.remindMillis == null) {
            cancel(ctx, task.id)
            cancelNotification(ctx, task.id)
        }
        if (task.done || task.deleted || task.archived) return ReminderLogic.ScheduleOutcome.NONE
        val at = task.remindMillis ?: return ReminderLogic.ScheduleOutcome.NONE
        return scheduleAt(ctx, task.id, at)
    }

    /** A new reminder (including Snooze) starts at zero, even for an already notified task. */
    @Synchronized
    fun scheduleAt(ctx: Context, taskId: Long, at: Long): ReminderLogic.ScheduleOutcome {
        cancel(ctx, taskId)
        if (at <= System.currentTimeMillis()) return ReminderLogic.ScheduleOutcome.PAST
        return arm(ctx, taskId, at, at)
    }

    @Synchronized
    fun cancel(ctx: Context, taskId: Long) {
        NagStore(ctx).remove(taskId)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(ReminderLogic.nudgeStampKey(taskId)).apply()
        disarm(ctx, taskId)
    }

    private fun disarm(ctx: Context, taskId: Long) {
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

    private fun actionPi(ctx: Context, task: Task, action: String, req: Int): PendingIntent {
        val i = intentFor(ctx, task.id, action)
        task.remindMillis?.let { i.putExtra(ORIGINAL, it) }
        if (action == ReminderLogic.ACTION_SNOOZE) i.putExtra(ReminderLogic.EXTRA_SNOOZE_MIN, 10)
        return PendingIntent.getBroadcast(
            ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun notifyNow(ctx: Context, task: Task, repeatLabel: String? = null): Boolean {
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
        val donePi = actionPi(ctx, task, ReminderLogic.ACTION_DONE, requestCode(task.id) * 10 + 1)
        val snoozePi = actionPi(ctx, task, ReminderLogic.ACTION_SNOOZE, requestCode(task.id) * 10 + 2)
        val snoozeLabel = PersianDisplay.load(ctx).digits.format(ctx.getString(R.string.notif_action_snooze))
        val body = task.notes.ifBlank { task.project }
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_yadkar)
            .setOnlyAlertOnce(false)
            .setContentTitle(if (repeatLabel == null) task.title else "$repeatLabel — ${task.title}")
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
            .addAction(R.drawable.ic_clock, snoozeLabel, snoozePi)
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

    /** Restore the next single alarm without restarting a completed/disabled cycle. */
    private fun restoreCycle(ctx: Context, task: Task, cycle: NagCycle, settings: NagSettings,
                             now: Long): ReminderLogic.ScheduleOutcome {
        val next = cycle.restoreAt(task, settings, now)
        if (next != null) return arm(ctx, task.id, cycle.original, next, cycle.sent + 1)
        if (!cycle.closed) {
            NagStore(ctx).put(task.id, cycle.copy(closed = true))
            disarm(ctx, task.id)
        }
        return ReminderLogic.ScheduleOutcome.NONE
    }

    @Synchronized
    fun deliver(ctx: Context, task: Task, intent: Intent, now: Long) {
        if (!ReminderLogic.shouldFire(task, now)) return
        val original = task.remindMillis ?: return
        val number = intent.getIntExtra(NUMBER, 0)
        val store = NagStore(ctx)
        val cycle = store.get(task.id)?.takeIf { it.matches(task) }
        val settings = NagSettings.load(ctx)
        val updated = when {
            number > 0 -> {
                if (cycle == null || !cycle.accepts(task, settings, number, now)) return
                cycle.delivered(now, settings)
            }
            number == OVERDUE -> {
                if (cycle?.blocksOverdue(task, settings, now) == true) return
                // A missed original begins a cycle. A later daily nudge never refills it.
                cycle?.copy(last = now, closed = true) ?: NagCycle(original, now, 0, !settings.enabled)
            }
            cycle != null -> return // duplicate original
            else -> NagCycle(original, now, 0, !settings.enabled)
        }
        val label = if (number > 0) repeatLabel(ctx, number, settings.limit) else null
        notifyNow(ctx, task, label)
        store.put(task.id, updated)
        restoreCycle(ctx, task, updated, settings, now)
    }

    fun repeatLabel(ctx: Context, number: Int, limit: Int): String =
        PersianDisplay.load(ctx).digits.format(ctx.getString(R.string.nag_repeat, number.toString(), limit.toString()))

    fun pending(ctx: Context, tasks: List<Task>, now: Long): List<PendingReminder> {
        val store = NagStore(ctx)
        val settings = NagSettings.load(ctx)
        return tasks.mapNotNull { task ->
            val original = task.remindMillis ?: return@mapNotNull null
            if (task.done || task.deleted || task.archived) return@mapNotNull null
            val cycle = store.get(task.id)?.takeIf { it.matches(task) }
            if (cycle != null) cycle.next(task, settings)?.let { PendingReminder(task, it, cycle.sent + 1) }
            else if (original > now) PendingReminder(task, original) else null
        }.sortedBy { it.at }
    }

    /** Settings edits affect in-flight repeats only, not ordinary or overdue alarms. */
    fun updateNagSettings(ctx: Context, settings: NagSettings) {
        settings.save(ctx)
        val store = NagStore(ctx)
        Db(ctx).use { db ->
            for (id in store.ids()) {
                val task = db.getTask(id)
                synchronized(this) {
                    val cycle = store.get(id) ?: return@synchronized
                    if (task == null || !cycle.matches(task)) cancel(ctx, id)
                    else if (!cycle.closed) restoreCycle(ctx, task, cycle, settings, System.currentTimeMillis())
                }
            }
        }
    }

    /** Boot, package update, clock/timezone change and exact-alarm grant. */
    fun rescheduleAll(ctx: Context) {
        createChannel(ctx)
        val all = Db(ctx).use { it.query("1=1", null, "id ASC") }
        synchronized(this) {
            val now = System.currentTimeMillis()
            val settings = NagSettings.load(ctx)
            val store = NagStore(ctx)
            val ids = all.mapTo(hashSetOf()) { it.id }
            for (id in store.ids()) if (id !in ids) {
                cancel(ctx, id)
                cancelNotification(ctx, id)
            }
            for (task in all) {
                disarm(ctx, task.id)
                val cycle = store.get(task.id)
                if (cycle != null && cycle.matches(task)) {
                    restoreCycle(ctx, task, cycle, settings, now)
                    if (cycle.blocksOverdue(task, settings, now)) continue
                } else {
                    if (cycle != null) {
                        cancel(ctx, task.id)
                        cancelNotification(ctx, task.id)
                    }
                    if (task.done || task.deleted || task.archived) continue
                    val at = task.remindMillis ?: continue
                    if (at > now) {
                        arm(ctx, task.id, at, at)
                        continue
                    }
                }
                // Re-arm the next 09:00 even on a second reboot. The last delivery, rather
                // than the time of scheduling, guards against duplicates on the same day.
                if (ReminderLogic.shouldFire(task, now, 0)) {
                    arm(ctx, task.id, task.remindMillis ?: continue, ReminderLogic.overdueNudgeAt(now), OVERDUE)
                }
            }
        }
    }
}
