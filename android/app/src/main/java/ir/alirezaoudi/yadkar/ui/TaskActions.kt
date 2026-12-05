package ir.alirezaoudi.yadkar.ui

import android.content.Context
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.Recurrence
import ir.alirezaoudi.yadkar.data.SyncEngine
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler

/**
 * Write-side helpers shared by every screen. Kept in one place so a checkbox behaves
 * exactly like the notification action in [ir.alirezaoudi.yadkar.reminder.ReminderReceiver]
 * (complete → cancel alarm → spawn next occurrence of a repeating task).
 */
object TaskActions {

    const val INBOX = "Inbox"

    /** Marks [task] done/undone. Returns the id of the recurring copy created, or 0. */
    fun setDone(ctx: Context, task: Task, done: Boolean, now: Long = System.currentTimeMillis()): Long {
        val db = Db(ctx)
        var nextId = 0L
        try {
            if (done) {
                db.updateTask(task.copy(done = true, doneAt = now))
                if (task.recurrence() != null && task.dueMillis != null) {
                    val (next, _) = Recurrence.onComplete(task, now)
                    if (next != null) nextId = db.insertTask(next)
                }
                ReminderScheduler.cancel(ctx, task.id)
                ReminderScheduler.cancelNotification(ctx, task.id)
                if (nextId > 0L) {
                    db.getTask(nextId)?.let { created ->
                        if (created.remindMillis != null) ReminderScheduler.schedule(ctx, created)
                    }
                }
            } else {
                db.updateTask(task.copy(done = false, doneAt = null))
                if (task.remindMillis != null && task.remindMillis > now) {
                    ReminderScheduler.schedule(ctx, task.copy(done = false))
                }
            }
        } finally {
            db.close()
        }
        SyncEngine.pushAsync(ctx)
        return nextId
    }

    /** Reverts a completion, including the recurring copy it created. */
    fun undoDone(ctx: Context, task: Task, nextId: Long, now: Long = System.currentTimeMillis()) {
        val db = Db(ctx)
        try {
            db.updateTask(task.copy(done = false, doneAt = null))
            if (nextId > 0L) {
                db.getTask(nextId)?.let { db.updateTask(it.copy(deleted = true)) }
                ReminderScheduler.cancel(ctx, nextId)
            }
            if (task.remindMillis != null && task.remindMillis > now) {
                ReminderScheduler.schedule(ctx, task.copy(done = false))
            }
        } finally {
            db.close()
        }
        SyncEngine.pushAsync(ctx)
    }

    /** Brings a soft-deleted task back, including its reminder if it is still in the future. */
    fun undoDelete(ctx: Context, task: Task, now: Long = System.currentTimeMillis()) {
        val db = Db(ctx)
        try {
            db.restoreTask(task.id)
            if (!task.done && task.remindMillis != null && task.remindMillis > now) {
                ReminderScheduler.schedule(ctx, task)
            }
        } finally {
            db.close()
        }
        SyncEngine.pushAsync(ctx)
    }

    fun togglePinned(ctx: Context, task: Task) {
        val db = Db(ctx)
        try {
            db.updateTask(task.copy(pinned = !task.pinned))
        } finally {
            db.close()
        }
        SyncEngine.pushAsync(ctx)
    }
}
