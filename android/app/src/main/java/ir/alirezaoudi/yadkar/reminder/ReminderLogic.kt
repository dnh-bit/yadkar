package ir.alirezaoudi.yadkar.reminder

import ir.alirezaoudi.yadkar.data.Task
import java.util.Calendar

object ReminderLogic {
    const val ACTION_DONE = "ir.alirezaoudi.yadkar.ACTION_DONE"
    const val ACTION_SNOOZE = "ir.alirezaoudi.yadkar.ACTION_SNOOZE"
    const val EXTRA_TASK_ID = "taskId"
    const val EXTRA_SNOOZE_MIN = "snoozeMin"

    fun canScheduleExact(sdkInt: Int, canExact: Boolean): Boolean = sdkInt < 31 || canExact

    fun shouldRescheduleOnBoot(action: String?): Boolean =
        action == "android.intent.action.BOOT_COMPLETED" || action == "android.intent.action.MY_PACKAGE_REPLACED"

    fun snoozeTarget(nowMillis: Long, minutes: Int): Long = nowMillis + minutes.coerceAtLeast(1) * 60_000L

    fun isOverdueUnnotified(task: Task, nowMillis: Long): Boolean =
        !task.done && !task.deleted && task.remindMillis != null && task.remindMillis <= nowMillis

    fun overdueNudgeAt(nowMillis: Long, hour: Int = 9, minute: Int = 0): Long {
        val c = Calendar.getInstance().apply { timeInMillis = nowMillis }
        c.set(Calendar.HOUR_OF_DAY, hour); c.set(Calendar.MINUTE, minute); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        if (c.timeInMillis <= nowMillis) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    fun tasksToReschedule(tasks: List<Task>, nowMillis: Long): List<Task> =
        tasks.filter { !it.done && !it.deleted && it.remindMillis != null && it.remindMillis > nowMillis }
}
