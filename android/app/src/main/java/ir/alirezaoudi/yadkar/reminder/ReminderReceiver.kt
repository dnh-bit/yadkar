package ir.alirezaoudi.yadkar.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.Recurrence
import ir.alirezaoudi.yadkar.data.SyncEngine

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra(ReminderLogic.EXTRA_TASK_ID, Long.MIN_VALUE)
        if (id == Long.MIN_VALUE) return
        val now = System.currentTimeMillis()

        if (id == ReminderLogic.TEST_TASK_ID) {
            when (intent.action) {
                ReminderLogic.ACTION_DONE, ReminderLogic.ACTION_SNOOZE ->
                    ReminderScheduler.cancelNotification(ctx, ReminderLogic.TEST_TASK_ID)
                else -> ReminderScheduler.notifyNow(ctx, ReminderLogic.testTask(now, 0))
            }
            return
        }

        val db = Db(ctx)
        val task = try {
            db.getTask(id)
        } finally {
            db.close()
        }
        if (task == null) {
            ReminderScheduler.cancel(ctx, id)
            return
        }

        when (intent.action) {
            ReminderLogic.ACTION_DONE -> {
                if (!task.done) {
                    val doneTask = task.copy(done = true, doneAt = now)
                    val db2 = Db(ctx)
                    try {
                        db2.updateTask(doneTask)
                        if (task.recurrence() != null && task.dueMillis != null) {
                            val (next, _) = Recurrence.onComplete(task, now)
                            if (next != null) {
                                val nextId = db2.insertTask(next)
                                if (next.remindMillis != null) {
                                    ReminderScheduler.schedule(ctx, next.copy(id = nextId))
                                }
                            }
                        }
                    } finally {
                        db2.close()
                    }
                }
                ReminderScheduler.cancel(ctx, id)
                ReminderScheduler.cancelNotification(ctx, id)
                // Completing from the notification is a local write like any other.
                SyncEngine.pushAsync(ctx)
            }
            ReminderLogic.ACTION_SNOOZE -> {
                if (task.done || task.deleted) {
                    ReminderScheduler.cancelNotification(ctx, id)
                    return
                }
                val minutes = intent.getIntExtra(ReminderLogic.EXTRA_SNOOZE_MIN, 10)
                val at = ReminderLogic.snoozeTarget(now, minutes)
                val db2 = Db(ctx)
                try {
                    db2.updateTask(task.copy(remindMillis = at))
                } finally {
                    db2.close()
                }
                ReminderScheduler.scheduleAt(ctx, id, at)
                ReminderScheduler.cancelNotification(ctx, id)
                SyncEngine.pushAsync(ctx)
            }
            else -> {
                // A stale alarm (reminder cleared, task completed/deleted or rescheduled) must not notify.
                if (!ReminderLogic.shouldFire(task, now)) return
                ReminderScheduler.notifyNow(ctx, task)
            }
        }
    }
}
