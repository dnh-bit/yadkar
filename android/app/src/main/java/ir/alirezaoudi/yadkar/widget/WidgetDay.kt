package ir.alirezaoudi.yadkar.widget

import ir.alirezaoudi.yadkar.data.Digits
import ir.alirezaoudi.yadkar.data.Stats
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.data.dueOrder
import ir.alirezaoudi.yadkar.ui.Format

/** One local-day snapshot. Completion belongs to the same due-date cohort as the rows. */
data class WidgetDay(val date: String, val rows: List<Row>, val total: Int, val digits: Digits) {
    data class Row(val task: Task, val time: String?, val overdue: Boolean)
    val done = total - rows.size
    val percent = if (total == 0) 0 else done * 100 / total

    companion object {
        fun nextMidnight(now: Long) = Stats.dayEnd(now) + 1L

        fun from(tasks: List<Task>, now: Long, digits: Digits): WidgetDay {
            val day = Stats.dayStart(now) until nextMidnight(now)
            val today = tasks.filter { !it.deleted && !it.archived && it.dueMillis?.let(day::contains) == true }
            val rows = today.filterNot { it.done }.sortedWith(dueOrder).map { task ->
                val due = requireNotNull(task.dueMillis)
                val clock = if (task.hasTime) due else task.remindMillis
                Row(task, clock?.let { Format.clockWithMinutes(it, digits) }, due < now)
            }
            return WidgetDay(Format.jalaliLong(now, digits), rows, today.size, digits)
        }
    }
}
