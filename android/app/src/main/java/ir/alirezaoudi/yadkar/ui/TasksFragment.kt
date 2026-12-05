package ir.alirezaoudi.yadkar.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Paint
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.snackbar.Snackbar
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.DisplayPrefs
import ir.alirezaoudi.yadkar.data.Priority
import ir.alirezaoudi.yadkar.data.Recurrence
import ir.alirezaoudi.yadkar.data.Stats
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler

/**
 * Task list / “today” screen. Presentation only: every persistence and scheduling call
 * mirrors the paths already used by [ir.alirezaoudi.yadkar.reminder.ReminderReceiver].
 */
class TasksFragment : Fragment(R.layout.fragment_tasks) {

    private var mode: String = "all"
    private var filter: String = "all"
    private var sort: SortMode = SortMode.DUE
    private var query: String = ""
    private var allTasks: List<Task> = emptyList()
    private var loadGeneration = 0
    private lateinit var adapter: TaskCardAdapter

    private lateinit var recycler: RecyclerView
    private lateinit var emptyGroup: LinearLayout
    private lateinit var noResults: LinearLayout
    private lateinit var emptyTitle: TextView
    private lateinit var emptyMessage: TextView
    private lateinit var header: TextView
    private lateinit var subtitle: TextView
    private lateinit var progressCard: View
    private lateinit var progressBar: ProgressBar
    private lateinit var progressPercent: TextView
    private lateinit var progressSummary: TextView
    private lateinit var progressHint: TextView
    private lateinit var chips: ChipGroup

    private enum class SortMode { DUE, PRIORITY, CREATED }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = arguments?.getString("mode") ?: "all"
        filter = if (mode == "today") "today" else "all"
        sort = SortMode.DUE
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        recycler = view.findViewById(R.id.rv_tasks)
        emptyGroup = view.findViewById(R.id.layout_empty)
        noResults = view.findViewById(R.id.layout_no_results)
        emptyTitle = view.findViewById(R.id.tv_empty_title)
        emptyMessage = view.findViewById(R.id.tv_empty_message)
        header = view.findViewById(R.id.tv_header)
        subtitle = view.findViewById(R.id.tv_subtitle)
        progressCard = view.findViewById(R.id.progressCard)
        progressBar = view.findViewById(R.id.progress_daily)
        progressPercent = view.findViewById(R.id.tv_progress_percent)
        progressSummary = view.findViewById(R.id.tv_progress_summary)
        progressHint = view.findViewById(R.id.tv_progress_hint)
        chips = view.findViewById(R.id.chip_group_filters)

        header.text = getString(if (mode == "today") R.string.tab_today else R.string.tab_tasks)

        adapter = TaskCardAdapter(object : TaskCardAdapter.Listener {
            override fun onOpen(task: Task) {
                EditTaskSheet.newInstance(task.id).show(parentFragmentManager, "edit")
            }

            override fun onToggle(task: Task, done: Boolean, source: View) = toggle(task, done, source)

            override fun onPin(task: Task) = togglePin(task)
        })
        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter
        recycler.itemAnimator = DefaultItemAnimator().apply {
            addDuration = 180
            changeDuration = 160
            removeDuration = 140
        }
        recycler.setHasFixedSize(false)

        view.findViewById<View>(R.id.btn_settings).apply {
            visibility = View.VISIBLE
            setOnClickListener { startActivity(Intent(requireContext(), SettingsActivity::class.java)) }
        }
        view.findViewById<View>(R.id.btn_sort).setOnClickListener { cycleSort() }
        view.findViewById<View>(R.id.btn_add_first_task).setOnClickListener {
            EditTaskSheet().show(parentFragmentManager, "edit")
        }
        view.findViewById<View>(R.id.btn_clear_filters).setOnClickListener {
            clearFilters()
        }

        view.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.et_search)
            .doAfterTextChanged { editable ->
                val next = editable?.toString()?.trim().orEmpty()
                if (next != query) {
                    query = next
                    render()
                }
            }
        view.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.et_search)
            .setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    hideKeyboard()
                    true
                } else {
                    false
                }
            }

        chips.setOnCheckedStateChangeListener { _, checked ->
            filter = when (checked.firstOrNull()) {
                R.id.chip_today -> "today"
                R.id.chip_upcoming -> "upcoming"
                R.id.chip_overdue -> "overdue"
                R.id.chip_done -> "done"
                else -> "all"
            }
            render()
        }

        load()
    }

    fun reload() {
        if (!isAdded) return
        load()
    }

    private fun hideKeyboard() {
        val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as? android.view.inputmethod.InputMethodManager
        imm?.hideSoftInputFromWindow(view?.windowToken, 0)
    }

    private fun cycleSort() {
        sort = when (sort) {
            SortMode.DUE -> SortMode.PRIORITY
            SortMode.PRIORITY -> SortMode.CREATED
            SortMode.CREATED -> SortMode.DUE
        }
        val label = getString(
            when (sort) {
                SortMode.DUE -> R.string.sort_due
                SortMode.PRIORITY -> R.string.sort_priority
                SortMode.CREATED -> R.string.sort_created
            }
        )
        Snackbar.make(requireView(), getString(R.string.sort_by, label), Snackbar.LENGTH_SHORT).show()
        render()
    }

    private fun clearFilters() {
        query = ""
        view?.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.et_search)?.setText("")
        chips.check(if (mode == "today") R.id.chip_today else R.id.chip_all)
        render()
    }

    private fun load() {
        if (!isAdded) return
        val request = ++loadGeneration
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val db = Db(appContext)
                try {
                    Triple(db.query(), db.tagColors(), DisplayPrefs.load(appContext))
                } finally {
                    db.close()
                }
            }
            if (!isAdded || request != loadGeneration) return@launch
            allTasks = result.first
            adapter.setTagColors(result.second)
            adapter.setDisplay(result.third)
            render()
        }
    }

    private fun matchesFilter(t: Task, f: String, now: Long): Boolean {
        val todayStart = Stats.dayStart(now)
        val todayEnd = Stats.dayEnd(now)
        val due = t.dueMillis
        return when (f) {
            "today" -> due != null && due in todayStart..todayEnd && !t.done
            "upcoming" -> due != null && due > todayEnd && !t.done
            "overdue" -> due != null && due < now && !t.done
            "done" -> t.done
            else -> true
        }
    }

    private fun matchesQuery(t: Task, q: String): Boolean {
        if (q.isBlank()) return true
        val needle = q.trim()
        return t.title.contains(needle, true) ||
                t.notes.contains(needle, true) ||
                t.project.contains(needle, true) ||
                t.tags.any { it.contains(needle, true) }
    }

    private fun visible(now: Long): List<Task> {
        var list = allTasks.filter { matchesFilter(it, filter, now) && matchesQuery(it, query) }
        list = when (sort) {
            SortMode.DUE -> list.sortedWith(
                compareBy<Task> { it.done }
                    .thenByDescending { it.pinned }
                    .thenBy { it.dueMillis ?: Long.MAX_VALUE }
                    .thenByDescending { it.priority.rank }
            )
            SortMode.PRIORITY -> list.sortedWith(
                compareBy<Task> { it.done }
                    .thenByDescending { it.pinned }
                    .thenByDescending { it.priority.rank }
                    .thenBy { it.dueMillis ?: Long.MAX_VALUE }
            )
            SortMode.CREATED -> list.sortedWith(
                compareBy<Task> { it.done }
                    .thenByDescending { it.pinned }
                    .thenByDescending { it.createdAt }
            )
        }
        return list
    }

    private fun render() {
        if (!isAdded) return
        val now = System.currentTimeMillis()
        val base = allTasks.filter { matchesFilter(it, filter, now) }
        val items = visible(now)

        adapter.submit(items, grouped = mode != "today", now = now)
        recycler.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE

        // progress for the current scope
        val total = base.size
        val done = base.count { it.done }
        val percent = if (total == 0) 0 else done * 100 / total
        progressCard.visibility = if (total == 0) View.GONE else View.VISIBLE
        progressBar.progress = percent
        progressPercent.text = Format.fa(getString(R.string.progress_percent, percent))
        progressSummary.text = Format.fa(getString(R.string.progress_summary, done, total))
        progressHint.text = Format.fa(
            when {
                total == 0 -> getString(R.string.progress_hint_empty)
                done == total -> getString(R.string.progress_hint_all_done)
                else -> resources.getQuantityString(R.plurals.progress_hint_remaining, total - done, total - done)
            }
        )

        val open = allTasks.count { !it.done }
        val closed = allTasks.count { it.done }
        subtitle.text = if (mode == "today") {
            val todayLeft = allTasks.count { matchesFilter(it, "today", now) }
            Format.fa(getString(R.string.today_subtitle, todayLeft))
        } else {
            Format.fa(getString(R.string.tasks_subtitle, open, closed))
        }

        updateChipCounts(now)

        val hasAny = allTasks.any { !it.done || filter == "done" }
        when {
            items.isNotEmpty() -> {
                emptyGroup.visibility = View.GONE
                noResults.visibility = View.GONE
            }
            !hasAny || allTasks.isEmpty() || (mode == "today" && filter == "today" && query.isBlank()) -> {
                emptyGroup.visibility = View.VISIBLE
                noResults.visibility = View.GONE
                if (mode == "today") {
                    emptyTitle.setText(R.string.today_empty_title)
                    emptyMessage.setText(R.string.today_empty_message)
                } else {
                    emptyTitle.setText(R.string.empty_tasks_title)
                    emptyMessage.setText(R.string.empty_tasks_message)
                }
            }
            else -> {
                emptyGroup.visibility = View.GONE
                noResults.visibility = View.VISIBLE
            }
        }
    }

    private fun updateChipCounts(now: Long) {
        val counts = mapOf(
            R.id.chip_all to allTasks.size,
            R.id.chip_today to allTasks.count { matchesFilter(it, "today", now) },
            R.id.chip_upcoming to allTasks.count { matchesFilter(it, "upcoming", now) },
            R.id.chip_overdue to allTasks.count { matchesFilter(it, "overdue", now) },
            R.id.chip_done to allTasks.count { it.done },
        )
        counts.forEach { (id, count) ->
            val chip = chips.findViewById<Chip>(id) ?: return@forEach
            val text = when (id) {
                R.id.chip_all -> getString(R.string.filter_all_count, count)
                R.id.chip_today -> getString(R.string.filter_today_count, count)
                R.id.chip_upcoming -> getString(R.string.filter_upcoming_count, count)
                R.id.chip_overdue -> getString(R.string.filter_overdue_count, count)
                else -> getString(R.string.filter_done_count, count)
            }
            chip.text = Format.fa(text)
        }
    }

    private fun toggle(task: Task, done: Boolean, source: View) {
        if (!isAdded) return
        val nextId = TaskActions.setDone(requireContext(), task, done)
        if (done) source.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        load()
        if (done) {
            Snackbar.make(requireView(), getString(R.string.task_done), Snackbar.LENGTH_LONG)
                .setAction(R.string.undo) {
                    if (!isAdded) return@setAction
                    TaskActions.undoDone(requireContext(), task, nextId)
                    load()
                }
                .show()
        }
    }

    private fun togglePin(task: Task) {
        if (!isAdded) return
        TaskActions.togglePinned(requireContext(), task)
        val msg = if (task.pinned) R.string.task_unpinned else R.string.task_pinned
        view?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        view?.let { root -> Snackbar.make(root, getString(msg), Snackbar.LENGTH_SHORT).show() }
        load()
    }

    companion object {
        fun newInstance(mode: String): TasksFragment = TasksFragment().apply {
            arguments = Bundle().apply { putString("mode", mode) }
        }
    }

}
