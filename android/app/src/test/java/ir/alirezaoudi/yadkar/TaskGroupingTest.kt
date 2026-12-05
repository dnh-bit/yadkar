package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.Subtask
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.data.TaskGrouping
import ir.alirezaoudi.yadkar.data.TaskListItem
import ir.alirezaoudi.yadkar.data.TaskSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TaskGroupingTest {
    private fun at(zone: TimeZone, year: Int, month: Int, day: Int, hour: Int = 12): Long =
        Calendar.getInstance(zone).apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
        }.timeInMillis

    @Test fun sections_are_local_calendar_days_and_done_is_a_separate_group() {
        val zone = TimeZone.getTimeZone("Asia/Tehran")
        val now = at(zone, 2026, 3, 21, 8)
        val tasks = listOf(
            Task(id = 1, title = "later", dueMillis = at(zone, 2026, 3, 25)),
            Task(id = 2, title = "tomorrow", dueMillis = at(zone, 2026, 3, 22, 1)),
            Task(id = 3, title = "today late", dueMillis = at(zone, 2026, 3, 21, 23)),
            Task(id = 4, title = "past", dueMillis = at(zone, 2026, 3, 20, 23)),
            Task(id = 5, title = "no date"),
            Task(id = 6, title = "done", dueMillis = at(zone, 2026, 3, 20), done = true),
        )
        assertEquals(TaskSection.FUTURE, TaskGrouping.sectionOf(tasks[0], now, zone))
        assertEquals(TaskSection.TOMORROW, TaskGrouping.sectionOf(tasks[1], now, zone))
        assertEquals(TaskSection.TODAY, TaskGrouping.sectionOf(tasks[2], now, zone))
        assertEquals(TaskSection.PAST, TaskGrouping.sectionOf(tasks[3], now, zone))
        assertEquals(TaskSection.NO_DATE, TaskGrouping.sectionOf(tasks[4], now, zone))
        assertEquals(TaskSection.DONE, TaskGrouping.sectionOf(tasks[5], now, zone))

        val grouped = TaskGrouping.grouped(tasks, now, zone)
        assertEquals(
            listOf(TaskSection.TODAY, TaskSection.TOMORROW, TaskSection.FUTURE, TaskSection.PAST, TaskSection.NO_DATE, TaskSection.DONE),
            grouped.filterIsInstance<TaskListItem.Header>().map { it.section },
        )
        assertEquals(1, (grouped.first() as TaskListItem.Header).count)
        assertTrue(grouped.filterIsInstance<TaskListItem.TaskRow>().map { it.task.id }.containsAll(tasks.map { it.id }))
    }

    @Test fun spring_dst_next_day_uses_calendar_not_a_24_hour_duration() {
        val zone = TimeZone.getTimeZone("America/New_York")
        val now = at(zone, 2026, 3, 8, 23)
        val tomorrowAfterShortDay = at(zone, 2026, 3, 9, 0)
        assertEquals(23 * 60 * 60 * 1000L, tomorrowAfterShortDay - at(zone, 2026, 3, 8, 0))
        assertEquals(TaskSection.TOMORROW, TaskGrouping.sectionOf(Task(title = "next", dueMillis = tomorrowAfterShortDay), now, zone))
    }

    @Test fun autumn_dst_next_day_uses_calendar_not_a_24_hour_duration() {
        val zone = TimeZone.getTimeZone("America/New_York")
        val now = at(zone, 2026, 11, 1, 23)
        val tomorrow = at(zone, 2026, 11, 2, 0)
        assertEquals(25 * 60 * 60 * 1000L, tomorrow - at(zone, 2026, 11, 1, 0))
        assertEquals(TaskSection.TOMORROW, TaskGrouping.sectionOf(Task(title = "next", dueMillis = tomorrow), now, zone))
    }

    @Test fun subtask_progress_is_available_for_adapter_card_and_empty_is_zero() {
        val task = Task(title = "list", subtasks = listOf(
            Subtask(id = "1", title = "first", done = true),
            Subtask(id = "2", title = "second"),
        ))
        assertEquals(1 to 2, task.subtaskProgress())
        assertEquals(0 to 0, Task(title = "none").subtaskProgress())
    }

    @Test fun empty_input_has_no_headers_at_all() {
        assertEquals(emptyList<TaskListItem>(), TaskGrouping.grouped(emptyList(), 0L, TimeZone.getTimeZone("UTC")))
    }

    @Test fun a_section_header_is_only_emitted_when_the_section_has_rows() {
        val zone = TimeZone.getTimeZone("UTC")
        val now = at(zone, 2026, 5, 10)
        val grouped = TaskGrouping.grouped(listOf(Task(id = 7, title = "only", dueMillis = at(zone, 2026, 5, 10))), now, zone)
        assertEquals(2, grouped.size)
        assertEquals(TaskSection.TODAY, (grouped[0] as TaskListItem.Header).section)
        assertEquals(1, (grouped[0] as TaskListItem.Header).count)
        assertEquals(7L, (grouped[1] as TaskListItem.TaskRow).task.id)
    }

    @Test fun done_tasks_group_together_regardless_of_their_dates() {
        val zone = TimeZone.getTimeZone("UTC")
        val now = at(zone, 2026, 5, 10)
        val grouped = TaskGrouping.grouped(
            listOf(
                Task(id = 1, title = "done today", dueMillis = at(zone, 2026, 5, 10), done = true),
                Task(id = 2, title = "done long ago", dueMillis = at(zone, 2025, 1, 1), done = true),
            ),
            now,
            zone,
        )
        val headers = grouped.filterIsInstance<TaskListItem.Header>()
        assertEquals(listOf(TaskSection.DONE), headers.map { it.section })
        assertEquals(2, headers.single().count)
    }

    @Test fun ordering_within_a_section_is_the_callers_order() {
        val zone = TimeZone.getTimeZone("UTC")
        val now = at(zone, 2026, 5, 10)
        val grouped = TaskGrouping.grouped(
            listOf(
                Task(id = 9, title = "second", dueMillis = at(zone, 2026, 5, 10, 18)),
                Task(id = 3, title = "first", dueMillis = at(zone, 2026, 5, 10, 6)),
            ),
            now,
            zone,
        )
        assertEquals(listOf(9L, 3L), grouped.filterIsInstance<TaskListItem.TaskRow>().map { it.task.id })
    }
}
