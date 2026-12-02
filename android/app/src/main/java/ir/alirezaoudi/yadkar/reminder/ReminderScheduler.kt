package ir.alirezaoudi.yadkar.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.Task

object ReminderScheduler {
    const val CHANNEL_ID = "yadkar_reminders"

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL_ID, ctx.getString(R.string.notification_channel), NotificationManager.IMPORTANCE_HIGH)
        ch.description = ctx.getString(R.string.notification_channel_desc)
        nm.createNotificationChannel(ch)
    }

    private fun alarmPi(ctx: Context, taskId: Long): PendingIntent =
        Intent(ctx, ReminderReceiver::class.java).let {
            it.putExtra(ReminderLogic.EXTRA_TASK_ID, taskId)
            PendingIntent.getBroadcast(ctx, taskId.toInt(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

    fun canPostNotifications(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun canExactAlarms(ctx: Context): Boolean {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    }

    fun schedule(ctx: Context, task: Task) {
        val at = task.remindMillis ?: return
        if (at <= System.currentTimeMillis()) return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = alarmPi(ctx, task.id)
        if (canExactAlarms(ctx)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            // Fallback: inexact but still wakes; user is guided to grant exact alarm.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun scheduleAt(ctx: Context, taskId: Long, at: Long) {
        if (at <= System.currentTimeMillis()) return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = alarmPi(ctx, taskId)
        if (canExactAlarms(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun cancel(ctx: Context, taskId: Long) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(alarmPi(ctx, taskId))
    }

    fun rescheduleAll(ctx: Context) {
        val db = Db(ctx)
        val now = System.currentTimeMillis()
        db.query("deleted=0 AND done=0 AND remindMillis IS NOT NULL").forEach { t ->
            val at = t.remindMillis ?: return@forEach
            if (at > now) schedule(ctx, t)
            else if (!t.done) {
                // Overdue nudge: schedule once for next morning rather than firing burst on boot.
                scheduleAt(ctx, t.id, ReminderLogic.overdueNudgeAt(now))
            }
        }
    }

    private fun actionPi(ctx: Context, taskId: Long, action: String, req: Int): PendingIntent =
        Intent(ctx, ReminderReceiver::class.java).let {
            it.action = action
            it.putExtra(ReminderLogic.EXTRA_TASK_ID, taskId)
            if (action == ReminderLogic.ACTION_SNOOZE) it.putExtra(ReminderLogic.EXTRA_SNOOZE_MIN, 10)
            PendingIntent.getBroadcast(ctx, req, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

    fun notifyNow(ctx: Context, task: Task) {
        if (!canPostNotifications(ctx)) return
        val fullIntent = PendingIntent.getActivity(
            ctx, task.id.toInt(),
            Intent(ctx, Class.forName("ir.alirezaoudi.yadkar.MainActivity")).apply { putExtra("taskId", task.id) },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val donePi = actionPi(ctx, task.id, ReminderLogic.ACTION_DONE, task.id.toInt() * 10 + 1)
        val snoozePi = actionPi(ctx, task.id, ReminderLogic.ACTION_SNOOZE, task.id.toInt() * 10 + 2)
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_yadkar)
            .setContentTitle(ctx.getString(R.string.notif_title))
            .setContentText(task.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(task.title))
            .setContentIntent(fullIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, ctx.getString(R.string.notif_action_done), donePi)
            .addAction(0, ctx.getString(R.string.notif_action_snooze), snoozePi)
            .build()
        NotificationManagerCompat.from(ctx).notify(task.id.toInt(), notif)
    }
}
