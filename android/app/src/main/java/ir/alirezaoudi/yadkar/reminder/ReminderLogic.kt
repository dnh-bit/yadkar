package ir.alirezaoudi.yadkar.reminder

import ir.alirezaoudi.yadkar.data.Task
import java.util.Calendar

/**
 * Pure reminder policy: no Android dependencies so it can be unit tested on the JVM.
 * Anything the scheduler/receiver decides (when to fire, what to reschedule, what to skip)
 * must live here instead of inside the Android glue code.
 */
object ReminderLogic {
    const val ACTION_ALARM = "ir.alirezaoudi.yadkar.ACTION_ALARM"
    const val ACTION_DONE = "ir.alirezaoudi.yadkar.ACTION_DONE"
    const val ACTION_SNOOZE = "ir.alirezaoudi.yadkar.ACTION_SNOOZE"
    const val EXTRA_TASK_ID = "taskId"
    const val EXTRA_SNOOZE_MIN = "snoozeMin"

    const val ACTION_BOOT = "android.intent.action.BOOT_COMPLETED"
    const val ACTION_PACKAGE_REPLACED = "android.intent.action.MY_PACKAGE_REPLACED"
    const val ACTION_TIME_SET = "android.intent.action.TIME_SET"
    const val ACTION_TIMEZONE_CHANGED = "android.intent.action.TIMEZONE_CHANGED"
    const val ACTION_EXACT_ALARM_STATE = "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"

    /** Synthetic id used by the "test reminder" button; never written to the database. */
    const val TEST_TASK_ID = -2L
    const val TEST_NOTIFICATION_ID = -2

    /**
     * How early a fired alarm is still considered "the reminder we scheduled".
     * Inexact delivery drifts *late* (always accepted); this only absorbs a small early window
     * so a reminder that was moved forward by minutes is not re-fired from a stale alarm.
     */
    const val FIRE_SLACK_MILLIS = 60_000L

    enum class ScheduleOutcome { EXACT, INEXACT, PAST, NONE }

    fun canScheduleExact(sdkInt: Int, canExact: Boolean): Boolean = sdkInt < 31 || canExact

    fun shouldRescheduleOnBoot(action: String?): Boolean = action == ACTION_BOOT ||
        action == ACTION_PACKAGE_REPLACED ||
        action == ACTION_TIME_SET ||
        action == ACTION_TIMEZONE_CHANGED ||
        action == ACTION_EXACT_ALARM_STATE

    fun snoozeTarget(nowMillis: Long, minutes: Int): Long = nowMillis + minutes.coerceAtLeast(1) * 60_000L

    /**
     * Reminder timestamp for a task being saved.
     * - with a due date: "N minutes before due"
     * - without a due date: "in N minutes from now" (previously this silently saved no reminder)
     */
    fun computeRemindAt(dueMillis: Long?, offsetMinutes: Int?, fromNow: Boolean, nowMillis: Long): Long? {
        val offset = offsetMinutes ?: return null
        val delta = offset.coerceAtLeast(0).toLong() * 60_000L
        return if (fromNow || dueMillis == null) nowMillis + delta else dueMillis - delta
    }

    fun outcomeFor(atMillis: Long?, nowMillis: Long, exactAllowed: Boolean): ScheduleOutcome = when {
        atMillis == null -> ScheduleOutcome.NONE
        atMillis <= nowMillis -> ScheduleOutcome.PAST
        exactAllowed -> ScheduleOutcome.EXACT
        else -> ScheduleOutcome.INEXACT
    }

    /** What the scheduler should actually do with the system alarm for one task. */
    enum class AlarmAction { SCHEDULE_EXACT, SCHEDULE_INEXACT, CANCEL }

    /**
     * Decide the system alarm independently of the message shown in the UI.
     *
     * The important case is PAST: a reminder that has already passed used to leave whatever
     * alarm was previously armed for that task sitting in AlarmManager. Editing "remind me in
     * three days" into a past time therefore still woke the device three days later, and
     * [shouldFire] then saw a past remindMillis and posted a notification for an old moment.
     * Anything that no longer has a future instant behind it must cancel instead.
     */
    fun alarmAction(task: Task, nowMillis: Long, exactAllowed: Boolean): AlarmAction {
        if (task.done || task.deleted || task.archived) return AlarmAction.CANCEL
        val at = task.remindMillis ?: return AlarmAction.CANCEL
        if (at <= nowMillis) return AlarmAction.CANCEL
        return if (exactAllowed) AlarmAction.SCHEDULE_EXACT else AlarmAction.SCHEDULE_INEXACT
    }

    fun isOverdueUnnotified(task: Task, nowMillis: Long): Boolean =
        !task.done && !task.deleted && task.remindMillis != null && task.remindMillis <= nowMillis

    /** Alarms that must exist right now: not done, not deleted, reminder still in the future. */
    fun upcomingAlarms(tasks: List<Task>, nowMillis: Long): List<Task> =
        tasks.filter { !it.done && !it.deleted && !it.archived && it.remindMillis != null && it.remindMillis > nowMillis }
            .sortedBy { it.remindMillis }

    /** Overdue reminders that still deserve a nudge. Archived tasks are out of sight, so out of mind. */
    fun overdueTasks(tasks: List<Task>, nowMillis: Long): List<Task> =
        tasks.filter { !it.archived && isOverdueUnnotified(it, nowMillis) }

    /**
     * True when a fired alarm still belongs to a live reminder.
     * Guards against stale alarms after a reminder was cleared, the task was completed,
     * deleted, or rescheduled into the future.
     */
    fun shouldFire(task: Task, nowMillis: Long, slackMillis: Long = FIRE_SLACK_MILLIS): Boolean =
        !task.done && !task.deleted && !task.archived &&
            task.remindMillis != null &&
            task.remindMillis <= nowMillis + slackMillis

    fun notificationId(taskId: Long): Int = if (taskId == TEST_TASK_ID) TEST_NOTIFICATION_ID else (taskId % 100_000L).toInt()

    enum class RelativeUnit { MINUTES, HOURS, DAYS }
    data class RelativeDelay(val value: Int, val unit: RelativeUnit)

    /** Human label data for "the alarm fires in ..." shown in the reminder-health list. */
    fun relativeDelay(targetMillis: Long, nowMillis: Long): RelativeDelay {
        val minutes = ((targetMillis - nowMillis) / 60_000L).coerceAtLeast(1)
        return when {
            minutes < 60 -> RelativeDelay(minutes.toInt(), RelativeUnit.MINUTES)
            minutes < 24 * 60 -> RelativeDelay((minutes / 60).toInt(), RelativeUnit.HOURS)
            else -> RelativeDelay((minutes / (24 * 60)).toInt(), RelativeUnit.DAYS)
        }
    }

    fun overdueNudgeAt(nowMillis: Long, hour: Int = 9, minute: Int = 0): Long {
        val c = Calendar.getInstance().apply { timeInMillis = nowMillis }
        c.set(Calendar.HOUR_OF_DAY, hour); c.set(Calendar.MINUTE, minute); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        if (c.timeInMillis <= nowMillis) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    fun tasksToReschedule(tasks: List<Task>, nowMillis: Long): List<Task> = upcomingAlarms(tasks, nowMillis)

    /** Stable per-day key so an overdue task is nudged at most once a day (even across reboots). */
    fun dayKey(nowMillis: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val m = c.get(Calendar.MONTH) + 1
        val d = c.get(Calendar.DAY_OF_MONTH)
        return "${c.get(Calendar.YEAR)}-${if (m < 10) "0$m" else "$m"}-${if (d < 10) "0$d" else "$d"}"
    }

    fun nudgeStampKey(taskId: Long): String = "nudge_last_$taskId"

    fun testTask(nowMillis: Long, minutes: Int = 1): Task {
        val at = nowMillis + minutes.coerceAtLeast(1) * 60_000L
        return Task(
            id = TEST_TASK_ID,
            title = "یادآوری آزمایشی",
            notes = "اگر این اعلان را می‌بینی، مسیر یادآوری روی این گوشی سالم است.",
            dueMillis = at,
            hasTime = true,
            remindMillis = at,
            project = "آزمایش",
            createdAt = nowMillis,
            updatedAt = nowMillis,
        )
    }
}
