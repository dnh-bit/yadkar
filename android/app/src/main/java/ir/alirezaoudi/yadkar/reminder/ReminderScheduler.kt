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

    fun schedule(ctx: Context, task: Task) {
        val at = task.remindMillis ?: return
        if (at <= System.currentTimeMillis()) return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = Intent(ctx, ReminderReceiver::class.java).let {
            it.putExtra("taskId", task.id)
            PendingIntent.getBroadcast(ctx, task.id.toInt(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(ctx: Context, taskId: Long) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = Intent(ctx, ReminderReceiver::class.java).let {
            it.putExtra("taskId", taskId)
            PendingIntent.getBroadcast(ctx, taskId.toInt(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        am.cancel(pi)
    }

    fun rescheduleAll(ctx: Context) {
        val db = Db(ctx)
        val now = System.currentTimeMillis()
        db.query("deleted=0 AND done=0 AND remindMillis>$now").forEach { schedule(ctx, it) }
    }

    fun notifyNow(ctx: Context, task: Task) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val fullIntent = PendingIntent.getActivity(
            ctx, task.id.toInt(),
            Intent(ctx, Class.forName("ir.alirezaoudi.yadkar.MainActivity")).apply { putExtra("taskId", task.id) },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_yadkar)
            .setContentTitle(ctx.getString(R.string.notif_title))
            .setContentText(task.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(task.title))
            .setContentIntent(fullIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        NotificationManagerCompat.from(ctx).notify(task.id.toInt(), notif)
    }
}
