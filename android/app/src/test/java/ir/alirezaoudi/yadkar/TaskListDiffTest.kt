package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.data.TaskListItem
import ir.alirezaoudi.yadkar.data.TaskSection
import ir.alirezaoudi.yadkar.ui.TaskListDiff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Identity rules for the list diff. These are the rules that decide whether a change is a cheap
 * in-place update or a full rebind, so they are worth pinning down without a RecyclerView.
 */
class TaskListDiffTest {

    private fun header(section: TaskSection, count: Int = 1) = TaskListItem.Header(section, count)
    private fun row(id: Long, title: String = "t$id", done: Boolean = false) =
        TaskListItem.TaskRow(Task(id = id, title = title, done = done))

    @Test fun a_card_is_identified_by_its_task_id() {
        val diff = TaskListDiff(listOf(row(7, "old title")), listOf(row(7, "new title")))
        assertTrue(diff.areItemsTheSame(0, 0))
        // The same row with edited text is an update, not a remove+insert.
        assertFalse(diff.areContentsTheSame(0, 0))
    }

    @Test fun a_different_task_id_is_a_different_item() {
        val diff = TaskListDiff(listOf(row(1)), listOf(row(2)))
        assertFalse(diff.areItemsTheSame(0, 0))
    }

    @Test fun a_header_is_identified_by_its_section() {
        val diff = TaskListDiff(listOf(header(TaskSection.TODAY, 1)), listOf(header(TaskSection.TODAY, 4)))
        assertTrue(diff.areItemsTheSame(0, 0))
        // A changed count is a content change: the badge has to be redrawn.
        assertFalse(diff.areContentsTheSame(0, 0))
    }

    @Test fun different_sections_are_different_headers() {
        val diff = TaskListDiff(listOf(header(TaskSection.TODAY)), listOf(header(TaskSection.TOMORROW)))
        assertFalse(diff.areItemsTheSame(0, 0))
    }

    @Test fun a_header_and_a_card_never_match() {
        val diff = TaskListDiff(listOf(header(TaskSection.TODAY)), listOf(row(1)))
        assertFalse(diff.areItemsTheSame(0, 0))
    }

    @Test fun identical_lists_report_no_differences() {
        val list = listOf(header(TaskSection.TODAY), row(1), row(2))
        val diff = TaskListDiff(list, list.toList())
        assertEquals(diff.getOldListSize(), diff.getNewListSize())
        for (i in list.indices) {
            assertTrue(diff.areItemsTheSame(i, i))
            assertTrue(diff.areContentsTheSame(i, i))
        }
    }
}
