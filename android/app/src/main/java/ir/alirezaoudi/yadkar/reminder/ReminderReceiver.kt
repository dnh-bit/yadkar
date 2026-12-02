package ir.alirezaoudi.yadkar.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ir.alirezaoudi.yadkar.data.Db

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra(ReminderLogic.EXTRA_TASK_ID, -1L)
        if (id == -1L) return
        val db = Db(ctx)
        val task = db.getTask(id) ?: return
        when (intent.action) {
            ReminderLogic.ACTION_DONE -> {
                val nt = task.copy(done = true, doneAt = System.currentTimeMillis())
                db.updateTask(nt)
                ReminderScheduler.cancel(ctx, id)
                androidx.core.app.NotificationManagerCompat.from(ctx).cancel(id.toInt())
                // recurrence: spawn next
                if (task.recurrence() != null && task.dueMillis != null) {
                    val (next, _) = ir.alirezaoudi.yadkar.data.Recurrence.onComplete(task, System.currentTimeMillis())
                    if (next != null) {
                        val nid = db.insertTask(next)
                        if (next.remindMillis != null) ReminderScheduler.schedule(ctx, next.copy(id = nid))
                    }
                }
            }
            ReminderLogic.ACTION_SNOOZE -> {
                val min = intent.getIntExtra(ReminderLogic.EXTRA_SNOOZE_MIN, 10)
                val at = ReminderLogic.snoozeTarget(System.currentTimeMillis(), min)
                db.updateTask(task.copy(remindMillis = at))
                ReminderScheduler.scheduleAt(ctx, id, at)
                androidx.core.app.NotificationManagerCompat.from(ctx).cancel(id.toInt())
            }
            else -> {
                if (task.done || task.deleted) return
                ReminderScheduler.notifyNow(ctx, task)
            }
        }
    }
}
