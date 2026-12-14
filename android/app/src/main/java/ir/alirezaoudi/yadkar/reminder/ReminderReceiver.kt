package ir.alirezaoudi.yadkar.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.ui.TaskActions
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
        if (task == null || task.done || task.archived || task.deleted || task.remindMillis == null) {
            ReminderScheduler.cancel(ctx, id)
            ReminderScheduler.cancelNotification(ctx, id)
            return
        }
        // Legacy alarms lack the occurrence extra. Never apply a new action to an edited reminder.
        if (intent.getLongExtra(ReminderScheduler.ORIGINAL, task.remindMillis) != task.remindMillis) return

        when (intent.action) {
            ReminderLogic.ACTION_DONE -> TaskActions.apply(ctx, setOf(id), TaskActions.Action.COMPLETE)
            ReminderLogic.ACTION_SNOOZE -> {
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
            else -> ReminderScheduler.deliver(ctx, task, intent, now)
        }
    }
}
