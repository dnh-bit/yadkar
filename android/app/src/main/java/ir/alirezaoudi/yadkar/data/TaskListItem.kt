package ir.alirezaoudi.yadkar.data

import java.util.Calendar
import java.util.TimeZone

/** The visual sections used by the task list. Completed work is deliberately kept together. */
enum class TaskSection {
    TODAY,
    TOMORROW,
    FUTURE,
    PAST,
    NO_DATE,
    DONE,
}

sealed interface TaskListItem {
    data class Header(val section: TaskSection, val count: Int) : TaskListItem
    data class TaskRow(val task: Task) : TaskListItem
}

/**
 * Groups already-filtered tasks without touching Android APIs. The optional [timeZone] makes the
 * local-calendar boundary explicit and keeps midnight/DST behavior testable on the JVM.
 */
object TaskGrouping {
    private data class Day(val year: Int, val month: Int, val day: Int)

    fun sectionOf(task: Task, now: Long, timeZone: TimeZone = TimeZone.getDefault()): TaskSection {
        if (task.done) return TaskSection.DONE
        val due = task.dueMillis ?: return TaskSection.NO_DATE
        val today = dayOf(now, timeZone)
        val dueDay = dayOf(due, timeZone)
        return when {
            dueDay == today -> TaskSection.TODAY
            dueDay == shift(today, 1, timeZone) -> TaskSection.TOMORROW
            compareDays(dueDay, today) > 0 -> TaskSection.FUTURE
            else -> TaskSection.PAST
        }
    }

    private fun compareDays(a: Day, b: Day): Int =
        compareValuesBy(a, b, Day::year, Day::month, Day::day)

    /** Preserves the caller's ordering within each section. */
    fun grouped(
        tasks: List<Task>,
        now: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): List<TaskListItem> {
        val sections = TaskSection.values().associateWith { mutableListOf<Task>() }
        tasks.forEach { task -> sections.getValue(sectionOf(task, now, timeZone)).add(task) }
        return buildList {
            for (section in TaskSection.values()) {
                val rows = sections.getValue(section)
                if (rows.isNotEmpty()) {
                    add(TaskListItem.Header(section, rows.size))
                    rows.forEach { add(TaskListItem.TaskRow(it)) }
                }
            }
        }
    }

    private fun dayOf(ms: Long, timeZone: TimeZone): Day {
        val c = Calendar.getInstance(timeZone).apply { timeInMillis = ms }
        return Day(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
    }

    private fun shift(day: Day, amount: Int, timeZone: TimeZone): Day {
        // Noon avoids the rare midnight transition while still using the device's local calendar.
        val c = Calendar.getInstance(timeZone).apply {
            clear()
            set(day.year, day.month, day.day, 12, 0, 0)
            add(Calendar.DAY_OF_YEAR, amount)
        }
        return Day(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
    }
}
