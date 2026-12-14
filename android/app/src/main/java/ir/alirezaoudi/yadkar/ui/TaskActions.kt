package ir.alirezaoudi.yadkar.ui

import android.content.Context
import androidx.core.database.sqlite.transaction
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.SyncEngine
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.data.nextOccurrence
import ir.alirezaoudi.yadkar.data.snoozed
import ir.alirezaoudi.yadkar.data.withTag
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler

/** One transaction and one sync request per gesture, including Select all and Undo. */
object TaskActions {
    enum class Action { COMPLETE, REOPEN, DELETE, PIN, SNOOZE, MOVE, TAG }
    data class Change(val before: Task, val after: Task, val spawned: Task? = null)

    /** Read fresh rows inside the transaction: a recycled card is not a write snapshot. */
    fun apply(ctx: Context, ids: Set<Long>, action: Action, value: String = "",
              expectedStamp: Long? = null): List<Change> {
        val now = System.currentTimeMillis()
        val changes = Db(ctx).use { db ->
            db.writableDatabase.transaction {
                ids.mapNotNull { id ->
                    val task = db.getTask(id)?.takeUnless { it.deleted || it.archived } ?: return@mapNotNull null
                    // A launcher may retain a row across edits, midnight, or a double tap.
                    if (expectedStamp != null && (task.updatedAt != expectedStamp ||
                            task.dueMillis?.let { !Format.isSameDay(it, now) } != false)) return@mapNotNull null
                    val after = when (action) {
                        Action.COMPLETE -> if (task.done) task else task.copy(done = true, doneAt = now)
                        Action.REOPEN -> if (task.done) task.copy(done = false, doneAt = null) else task
                        Action.DELETE -> task.copy(deleted = true)
                        Action.PIN -> task.copy(pinned = !task.pinned)
                        Action.SNOOZE -> task.snoozed(now)
                        Action.MOVE -> task.copy(project = value)
                        Action.TAG -> task.withTag(value)
                    }
                    if (after == task) return@mapNotNull null
                    if (action == Action.DELETE) db.softDeleteTask(id) else db.updateTask(after)
                    val spawned = if (action == Action.COMPLETE) {
                        task.nextOccurrence(now)?.let { it.copy(id = db.insertTask(it)) }
                    } else null
                    Change(task, after, spawned)
                }
            }
        }
        if (changes.isEmpty()) return changes
        SyncEngine.pushAsync(ctx)
        for ((_, task, next) in changes) {
            when (action) {
                Action.COMPLETE, Action.DELETE -> {
                    cancel(ctx, task.id)
                    if (next?.remindMillis != null) ReminderScheduler.schedule(ctx, next)
                }
                Action.SNOOZE, Action.REOPEN -> {
                    ReminderScheduler.cancelNotification(ctx, task.id)
                    ReminderScheduler.schedule(ctx, task)
                }
                else -> Unit
            }
        }
        return changes
    }

    private fun cancel(ctx: Context, id: Long) {
        ReminderScheduler.cancel(ctx, id)
        ReminderScheduler.cancelNotification(ctx, id)
    }

    /** Restore just the affected fields, not a stale copy of notes, tags or subtasks. */
    fun undo(ctx: Context, action: Action, changes: List<Change>) {
        val cancelled = mutableListOf<Long>()
        val restored = Db(ctx).use { db ->
            db.writableDatabase.transaction {
                changes.mapNotNull { (before, after, next) ->
                    val row = db.getTask(before.id) ?: return@mapNotNull null
                    when (action) {
                        Action.DELETE -> {
                            if (!row.deleted) return@mapNotNull null
                            db.restoreTask(row.id)
                            row.copy(deleted = false)
                        }
                        Action.COMPLETE -> {
                            if (row.deleted || row.doneAt != after.doneAt) return@mapNotNull null
                            next?.let {
                                db.softDeleteTask(it.id)
                                cancelled.add(it.id)
                            }
                            row.copy(done = false, doneAt = null).also(db::updateTask)
                        }
                        Action.SNOOZE -> {
                            if (row.deleted || row.remindMillis != after.remindMillis) return@mapNotNull null
                            val restoreDue = before.remindMillis == null && row.dueMillis == after.dueMillis
                            row.copy(
                                remindMillis = before.remindMillis,
                                dueMillis = if (restoreDue) before.dueMillis else row.dueMillis,
                                hasTime = if (restoreDue) before.hasTime else row.hasTime,
                            ).also(db::updateTask)
                        }
                        else -> null
                    }
                }
            }
        }
        if (restored.isEmpty()) return
        SyncEngine.pushAsync(ctx)
        cancelled.forEach { cancel(ctx, it) }
        restored.forEach { ReminderScheduler.schedule(ctx, it) }
    }

    fun undoDelete(ctx: Context, task: Task) =
        undo(ctx, Action.DELETE, listOf(Change(task, task.copy(deleted = true))))
}
