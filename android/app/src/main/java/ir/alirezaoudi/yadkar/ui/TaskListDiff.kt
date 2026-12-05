package ir.alirezaoudi.yadkar.ui

import androidx.recyclerview.widget.DiffUtil
import ir.alirezaoudi.yadkar.data.TaskListItem

/**
 * Identity for the task list: a header is identified by its section, a card by its task id.
 *
 * Keeping this out of the adapter means the rules can be unit-tested on the JVM, where a real
 * RecyclerView cannot run. The important property is that a task moving between sections is an
 * update of two rows (removed from one, inserted into the other) and never a full-list rebind,
 * which is what the old `notifyDataSetChanged` did on every change.
 */
class TaskListDiff(
    private val old: List<TaskListItem>,
    private val new: List<TaskListItem>,
) : DiffUtil.Callback() {

    override fun getOldListSize(): Int = old.size

    override fun getNewListSize(): Int = new.size

    override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
        val a = old[oldItemPosition]
        val b = new[newItemPosition]
        return when {
            a is TaskListItem.Header && b is TaskListItem.Header -> a.section == b.section
            a is TaskListItem.TaskRow && b is TaskListItem.TaskRow -> a.task.id == b.task.id
            else -> false
        }
    }

    override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
        old[oldItemPosition] == new[newItemPosition]
}
