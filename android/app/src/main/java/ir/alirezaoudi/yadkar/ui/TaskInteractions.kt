package ir.alirezaoudi.yadkar.ui

import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import ir.alirezaoudi.yadkar.MainActivity
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.SwipeAction
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.data.TaskSelection
import ir.alirezaoudi.yadkar.ui.TaskActions.Action
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Shared by the two task tabs and the calendar agenda. One selection per visible list. */
internal class TaskInteractions(
    private val fragment: Fragment,
    private val root: View,
    list: RecyclerView,
    private val allTasks: () -> List<Task>,
) : TaskCardAdapter.Listener, DefaultLifecycleObserver {
    private val host = fragment.requireActivity() as MainActivity
    private val selection = TaskSelection()
    private var visible = emptyList<Task>()
    val adapter = TaskCardAdapter(this)
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = close()
    }

    init {
        host.onBackPressedDispatcher.addCallback(fragment.viewLifecycleOwner, back)
        fragment.viewLifecycleOwner.lifecycle.addObserver(this)
        root.findViewById<View>(R.id.selectionClose).setOnClickListener { close() }
        root.findViewById<View>(R.id.selectionComplete).setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            runAction(selection.ids, Action.COMPLETE)
        }
        root.findViewById<View>(R.id.selectionDelete).setOnClickListener { runAction(selection.ids, Action.DELETE) }
        root.findViewById<View>(R.id.selectionMore).setOnClickListener { anchor ->
            val single = visible.singleOrNull { it.id in selection.ids }
            val pin = if (single?.pinned == true) R.string.unpin else R.string.pin
            PopupMenu(host, anchor).apply {
                val entries = listOf(R.string.selection_move, R.string.selection_tag, R.string.selection_all)
                for (id in entries) menu.add(0, id, 0, id)
                if (single != null) menu.add(0, pin, 0, pin)
                setOnMenuItemClickListener {
                    when (it.itemId) {
                        R.string.selection_all -> { selection.all(visible); update() }
                        pin -> runAction(selection.ids, Action.PIN)
                        else -> pick(it.itemId == R.string.selection_tag)
                    }
                    true
                }
            }.show()
        }
        TaskSwipe.attach(list, adapter::taskAt, { !selection.active && fragment.isResumed }) { task, action, card ->
            when (action) {
                SwipeAction.COMPLETE -> card.findViewById<TaskCheck>(R.id.cb_done).isChecked = true
                SwipeAction.DELETE -> runAction(setOf(task.id), Action.DELETE)
                SwipeAction.SNOOZE -> runAction(setOf(task.id), Action.SNOOZE)
                SwipeAction.PIN -> runAction(setOf(task.id), Action.PIN)
                SwipeAction.NONE -> Unit
            }
        }
    }

    fun submit(tasks: List<Task>, grouped: Boolean = false, now: Long = System.currentTimeMillis()) {
        visible = tasks
        selection.retain(tasks)
        adapter.submit(tasks, grouped, now)
        update()
    }

    override fun onPause(owner: LifecycleOwner) {
        if (selection.active) close() // offscreen ViewPager pages must not intercept Back
    }

    private fun close() {
        selection.clear()
        update()
    }

    private fun update() {
        if (fragment.isResumed || back.isEnabled) host.findViewById<View>(R.id.fab).isVisible = !selection.active
        back.isEnabled = selection.active
        adapter.setSelection(selection.ids)
        renderSelectionBar(root, selection.ids.size, visible.any { !it.done && it.id in selection.ids })
    }

    override fun onSelect(task: Task) {
        selection.toggle(task.id)
        update()
    }

    override fun onOpen(task: Task) {
        if (selection.active) onSelect(task)
        else EditTaskSheet.newInstance(task.id).show(fragment.parentFragmentManager, "edit")
    }

    override fun onToggle(task: Task, done: Boolean, source: View) {
        source.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        runAction(setOf(task.id), if (done) Action.COMPLETE else Action.REOPEN, animate = done)
    }

    private fun pick(tag: Boolean) {
        val action = if (tag) Action.TAG else Action.MOVE
        val options = if (tag) allTasks().flatMap { it.tags } else
            listOf("Inbox", "کار", "شخصی", "مطالعه") + allTasks().map { it.project }
        val names = options.filter { it.isNotBlank() }.distinct()
        val title = if (tag) R.string.selection_tag else R.string.selection_move
        val create = if (tag) R.string.selection_new_tag else R.string.selection_new_project
        val labels = names.map { if (!tag && it == "Inbox") host.getString(R.string.selection_inbox) else it }
        MaterialAlertDialogBuilder(host).setTitle(title)
            .setItems((labels + host.getString(create)).toTypedArray()) { _, index ->
                if (index < names.size) runAction(selection.ids, action, names[index])
                else newName(action, create)
            }.setNegativeButton(R.string.cancel, null).show()
    }

    private fun newName(action: Action, title: Int) {
        val input = EditText(host).apply { setSingleLine(); setHint(title) }
        val dialog = MaterialAlertDialogBuilder(host).setTitle(title).setView(input)
            .setPositiveButton(R.string.save, null).setNegativeButton(R.string.cancel, null).show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val name = input.text.toString().trim()
            if (name.isEmpty() || (action == Action.TAG && ('|' in name || '،' in name))) {
                input.error = host.getString(R.string.selection_invalid)
            } else {
                runAction(selection.ids, action, name)
                dialog.dismiss()
            }
        }
    }

    private fun runAction(ids: Set<Long>, action: Action, value: String = "", animate: Boolean = false) {
        if (ids.isEmpty()) return
        if (selection.active) close()
        val app = host.applicationContext
        // Commit immediately. Only list refresh waits for the draw; recycling never owns the write.
        host.lifecycleScope.launch {
            val start = android.os.SystemClock.uptimeMillis()
            val result = withContext(Dispatchers.IO) {
                writes.withLock { runCatching { TaskActions.apply(app, ids, action, value) } }
            }
            if (animate) delay(COMPLETE_MS - (android.os.SystemClock.uptimeMillis() - start))
            host.onSaved()
            val changes = result.getOrElse {
                adapter.notifyItemRangeChanged(0, adapter.itemCount, Unit)
                message(host.getString(R.string.task_write_failed)).show()
                return@launch
            }
            if (changes.isEmpty()) {
                adapter.notifyItemRangeChanged(0, adapter.itemCount, Unit)
                message(host.getString(R.string.task_unchanged)).show()
                return@launch
            }
            val label = when (action) {
                Action.COMPLETE -> if (ids.size == 1) R.string.task_done else R.string.selection_completed
                Action.REOPEN -> return@launch
                Action.DELETE -> if (ids.size == 1) R.string.task_deleted else R.string.selection_deleted
                Action.MOVE -> R.string.selection_moved
                Action.TAG -> R.string.selection_tagged
                Action.SNOOZE -> R.string.task_postponed
                Action.PIN -> if (changes.first().after.pinned) R.string.task_pinned else R.string.task_unpinned
            }
            val text = host.getString(label, Format.fa(changes.size))
            if (action == Action.DELETE || action == Action.COMPLETE || action == Action.SNOOZE) {
                message(text, Snackbar.LENGTH_LONG).setAction(R.string.undo) { source ->
                    if (action == Action.COMPLETE) source.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    host.lifecycleScope.launch {
                        val undone = withContext(Dispatchers.IO) {
                            writes.withLock { runCatching { TaskActions.undo(app, action, changes) } }
                        }
                        host.onSaved()
                        if (undone.isFailure) message(host.getString(R.string.task_write_failed)).show()
                    }
                }.show()
            } else message(text).show()
        }
    }

    private fun message(text: String, duration: Int = Snackbar.LENGTH_SHORT) =
        Snackbar.make(host.findViewById<View>(R.id.root), text, duration).setAnchorView(R.id.bottomNav)

    private companion object {
        val writes = Mutex()
    }
}

internal fun renderSelectionBar(root: View, count: Int, canComplete: Boolean) {
    val active = count > 0
    val headers = intArrayOf(R.id.tv_header, R.id.tv_subtitle, R.id.layout_header_actions,
        R.id.monthLabel, R.id.btnPrev, R.id.calMode, R.id.btnNext)
    headers.forEach { root.findViewById<View>(it)?.isVisible = !active }
    root.findViewById<View>(R.id.selectionBar).isVisible = active
    root.findViewById<TextView>(R.id.selectionCount).text = root.context.getString(R.string.selection_count, Format.fa(count))
    root.findViewById<View>(R.id.selectionDelete).isEnabled = active
    root.findViewById<View>(R.id.selectionComplete).apply {
        isEnabled = active && canComplete
        alpha = if (isEnabled) 1f else .38f
    }
}
