package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.Jalali
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class TasksFragment : Fragment() {
    private lateinit var db: Db
    private lateinit var adapter: TaskAdapter
    private lateinit var recycler: RecyclerView
    private lateinit var emptyState: View
    private lateinit var noResults: View
    private lateinit var searchInput: TextInputEditText
    private lateinit var chipGroup: ChipGroup
    private var filter = "all"
    private var searchQuery = ""
    private var sortMode = "due" // due | priority | newest

    companion object {
        fun newInstance(f: String) = TasksFragment().apply { arguments = Bundle().apply { putString("filter", f) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        filter = arguments?.getString("filter") ?: "all"
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.fragment_tasks, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) {
        db = Db(requireContext())
        recycler = v.findViewById(R.id.rv_tasks)
        emptyState = v.findViewById(R.id.layout_empty)
        noResults = v.findViewById(R.id.layout_no_results)
        searchInput = v.findViewById(R.id.et_search)
        chipGroup = v.findViewById(R.id.chip_group_filters)
        adapter = TaskAdapter()
        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter

        bindJalaliHeader(v)
        v.findViewById<MaterialButton>(R.id.btn_sort).setOnClickListener { showSortMenu(it) }
        v.findViewById<MaterialButton>(R.id.btn_add_first_task).setOnClickListener {
            EditTaskSheet().show(parentFragmentManager, "edit")
        }
        v.findViewById<MaterialButton>(R.id.btn_clear_filters).setOnClickListener {
            searchInput.setText("")
            chipGroup.check(R.id.chip_all)
            reload()
        }

        // set initial chip from argument
        val initialChip = when (filter) {
            "today" -> R.id.chip_today
            "overdue" -> R.id.chip_overdue
            "done" -> R.id.chip_done
            else -> R.id.chip_all
        }
        chipGroup.check(initialChip)
        chipGroup.setOnCheckedStateChangeListener { _, _ -> reload() }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty()
                reload()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        reload()
    }

    private fun bindJalaliHeader(v: View) {
        val cal = Calendar.getInstance()
        val j = Jalali.toJalali(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
        // Jalali.kt has no weekday names list; compute weekday from Gregorian
        val dow = cal.get(Calendar.DAY_OF_WEEK) // Sun=1..Sat=7
        val faWeekdays = listOf("یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه", "شنبه")
        val weekday = faWeekdays[(dow - 1).coerceIn(0, 6)]
        val txt = "$weekday، ${fa(j[2])} ${Jalali.MONTHS_FA[j[1] - 1]} ${fa(j[0])}"
        v.findViewById<TextView>(R.id.tv_jalali_date).text = txt
    }

    private fun fa(n: Int): String = n.toString().map { c -> if (c.isDigit()) ('۰' + (c - '0')) else c }.joinToString("")

    private fun showSortMenu(anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, 1, 0, "مرتب‌سازی: سررسید")
            menu.add(0, 2, 1, "مرتب‌سازی: اولویت")
            menu.add(0, 3, 2, "مرتب‌سازی: تازه‌ترین")
            setOnMenuItemClickListener { mi ->
                sortMode = when (mi.itemId) { 2 -> "priority"; 3 -> "newest"; else -> "due" }
                reload(); true
            }
        }.show()
    }

    private fun selectedFilter(): String = when (chipGroup.checkedChipId) {
        R.id.chip_today -> "today"
        R.id.chip_upcoming -> "upcoming"
        R.id.chip_overdue -> "overdue"
        R.id.chip_done -> "done"
        else -> "all"
    }

    fun reload() {
        val v = view ?: return
        bindJalaliHeader(v)
        val sel = selectedFilter()
        val allBase = db.query() // non-deleted, non-archived
        updateProgressCard(v, allBase)
        updateFilterCounts(v, allBase)

        val base = if (searchQuery.isNotBlank()) db.search(searchQuery, includeDone = true) else allBase
        val todayStart = startOfDay(System.currentTimeMillis())
        val tomorrowStart = todayStart + 24 * 3600 * 1000L
        val tasks = base.filter { t ->
            when (sel) {
                "today" -> t.dueMillis != null && !t.done && t.dueMillis >= todayStart && t.dueMillis < tomorrowStart
                "upcoming" -> t.dueMillis != null && !t.done && t.dueMillis >= tomorrowStart
                "overdue" -> t.isOverdue
                "done" -> t.done
                else -> !t.done
            }
        }.let { sortTasks(it) }

        adapter.submit(tasks)
        val isFiltering = searchQuery.isNotBlank() || sel != "all"
        val showNoResults = tasks.isEmpty() && isFiltering
        val showEmpty = tasks.isEmpty() && !isFiltering
        recycler.visibility = if (tasks.isEmpty()) View.GONE else View.VISIBLE
        emptyState.visibility = if (showEmpty) View.VISIBLE else View.GONE
        noResults.visibility = if (showNoResults) View.VISIBLE else View.GONE
    }

    private fun sortTasks(list: List<Task>): List<Task> {
        val cmp: Comparator<Task> = when (sortMode) {
            "priority" -> compareBy<Task> { !it.pinned }.thenByDescending { it.priority.rank }.thenBy { it.dueMillis ?: Long.MAX_VALUE }
            "newest" -> compareBy<Task> { !it.pinned }.thenByDescending { it.createdAt }
            else -> compareBy<Task> { !it.pinned }.thenBy { it.dueMillis ?: Long.MAX_VALUE }.thenByDescending { it.priority.rank }
        }
        return list.sortedWith(cmp)
    }

    private fun updateProgressCard(v: View, allBase: List<Task>) {
        val todayStart = startOfDay(System.currentTimeMillis())
        val tomorrowStart = todayStart + 24 * 3600 * 1000L
        val todayTasks = allBase.filter { it.dueMillis != null && it.dueMillis >= todayStart && it.dueMillis < tomorrowStart }
        val done = todayTasks.count { it.done }
        val total = todayTasks.size
        val pct = if (total == 0) 0 else (done * 100 / total)
        v.findViewById<TextView>(R.id.tv_progress_summary).text = getString(R.string.progress_summary, done, total)
        v.findViewById<TextView>(R.id.tv_progress_percent).text = getString(R.string.progress_percent, pct)
        v.findViewById<LinearProgressIndicator>(R.id.progress_daily).setProgressCompat(pct, true)
        val remaining = total - done
        val hint = when {
            total == 0 -> getString(R.string.progress_hint_empty)
            remaining == 0 -> getString(R.string.progress_hint_all_done)
            else -> resources.getQuantityString(R.plurals.progress_hint_remaining, remaining, remaining)
        }
        v.findViewById<TextView>(R.id.tv_progress_hint).text = hint
    }

    private fun updateFilterCounts(v: View, allBase: List<Task>) {
        val todayStart = startOfDay(System.currentTimeMillis())
        val tomorrowStart = todayStart + 24 * 3600 * 1000L
        val all = allBase.count { !it.done }
        val today = allBase.count { !it.done && it.dueMillis != null && it.dueMillis >= todayStart && it.dueMillis < tomorrowStart }
        val upcoming = allBase.count { !it.done && it.dueMillis != null && it.dueMillis >= tomorrowStart }
        val overdue = allBase.count { it.isOverdue }
        val done = allBase.count { it.done }
        v.findViewById<Chip>(R.id.chip_all).text = getString(R.string.filter_all_count, all)
        v.findViewById<Chip>(R.id.chip_today).text = getString(R.string.filter_today_count, today)
        v.findViewById<Chip>(R.id.chip_upcoming).text = getString(R.string.filter_upcoming_count, upcoming)
        v.findViewById<Chip>(R.id.chip_overdue).text = getString(R.string.filter_overdue_count, overdue)
        v.findViewById<Chip>(R.id.chip_done).text = getString(R.string.filter_done_count, done)
    }

    private fun startOfDay(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    inner class TaskAdapter : RecyclerView.Adapter<TaskAdapter.VH>() {
        private val items = mutableListOf<Task>()
        private val jf = SimpleDateFormat("HH:mm", Locale.getDefault())

        fun submit(list: List<Task>) { items.clear(); items.addAll(list); notifyDataSetChanged() }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(R.id.tv_title)
            val notes: TextView = v.findViewById(R.id.tv_notes)
            val time: TextView = v.findViewById(R.id.tv_time)
            val category: TextView = v.findViewById(R.id.tv_category)
            val priority: TextView = v.findViewById(R.id.tv_priority)
            val check: MaterialCheckBox = v.findViewById(R.id.cb_done)
            val reminder: View = v.findViewById(R.id.iv_reminder)
            val categoryBar: View = v.findViewById(R.id.view_category_color)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_task, parent, false)
            return VH(v)
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val t = items[pos]
            h.check.setOnCheckedChangeListener(null)
            h.check.isChecked = t.done
            h.title.text = (if (t.pinned) "📌 " else "") + t.title
            h.title.paintFlags = if (t.done) h.title.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
            else h.title.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
            h.title.alpha = if (t.done) 0.6f else 1f

            if (t.notes.isNotBlank()) { h.notes.visibility = View.VISIBLE; h.notes.text = t.notes }
            else { h.notes.visibility = View.GONE }

            val j = t.dueInJalali()
            if (j != null) {
                val dateStr = "${Jalali.MONTHS_FA[j[1] - 1]} ${fa(j[2])}"
                val timeStr = if (t.hasTime) jf.format(Date(t.dueMillis!!)) else ""
                h.time.text = when {
                    t.isOverdue -> getString(R.string.time_overdue, if (t.hasTime) "$dateStr، $timeStr" else dateStr)
                    isToday(t.dueMillis!!) -> getString(R.string.time_today, if (t.hasTime) timeStr else dateStr)
                    isTomorrow(t.dueMillis!!) -> getString(R.string.time_tomorrow, if (t.hasTime) timeStr else dateStr)
                    else -> if (t.hasTime) "$dateStr، $timeStr" else dateStr
                }
                h.time.visibility = View.VISIBLE
            } else {
                h.time.text = getString(R.string.time_no_time)
                h.time.visibility = View.VISIBLE
            }
            h.time.setTextColor(
                if (t.isOverdue) ContextCompat.getColor(h.itemView.context, R.color.priority_urgent)
                else ContextCompat.getColor(h.itemView.context, com.google.android.material.R.color.material_on_surface_emphasis_medium)
            )

            h.category.text = t.project
            val prioVisible = t.priority == ir.alirezaoudi.yadkar.data.Priority.URGENT || t.priority == ir.alirezaoudi.yadkar.data.Priority.HIGH
            h.priority.visibility = if (prioVisible) View.VISIBLE else View.GONE
            if (prioVisible) {
                h.priority.text = if (t.priority == ir.alirezaoudi.yadkar.data.Priority.URGENT) getString(R.string.priority_urgent) else getString(R.string.priority_high)
            }
            h.reminder.visibility = if (t.remindMillis != null) View.VISIBLE else View.GONE
            val barColor = when (t.priority) {
                ir.alirezaoudi.yadkar.data.Priority.URGENT -> R.color.priority_urgent
                ir.alirezaoudi.yadkar.data.Priority.HIGH -> R.color.priority_high
                ir.alirezaoudi.yadkar.data.Priority.MEDIUM -> R.color.priority_medium
                ir.alirezaoudi.yadkar.data.Priority.LOW -> R.color.priority_low
                else -> R.color.md_primary
            }
            h.categoryBar.setBackgroundColor(ContextCompat.getColor(h.itemView.context, barColor))

            h.check.setOnCheckedChangeListener { _, _ ->
                val now = System.currentTimeMillis()
                val nt = t.copy(done = !t.done, doneAt = if (!t.done) now else null)
                db.updateTask(nt)
                if (nt.done) {
                    if (t.remindMillis != null) ReminderScheduler.cancel(requireContext(), nt.id)
                    val rule = t.recurrence()
                    if (rule != null && t.dueMillis != null) {
                        val (next, _) = ir.alirezaoudi.yadkar.data.Recurrence.onComplete(t, now)
                        if (next != null) {
                            val nid = db.insertTask(next)
                            if (next.remindMillis != null) ReminderScheduler.schedule(requireContext(), next.copy(id = nid))
                        }
                    }
                }
                reload()
            }
            h.itemView.setOnClickListener { EditTaskSheet.newInstance(t.id).show(parentFragmentManager, "edit") }
            h.itemView.setOnLongClickListener {
                PopupMenu(requireContext(), h.itemView).apply {
                    menu.add(0, 2, 0, if (t.pinned) getString(R.string.unpin) else getString(R.string.pin))
                    if (t.recurrence() != null && !t.done) menu.add(0, 3, 1, getString(R.string.skip_occurrence))
                    menu.add(0, 1, 2, getString(R.string.delete))
                    setOnMenuItemClickListener { mi ->
                        when (mi.itemId) {
                            2 -> { db.updateTask(t.copy(pinned = !t.pinned)); reload() }
                            3 -> {
                                val (next, _) = ir.alirezaoudi.yadkar.data.Recurrence.skip(t)
                                if (next != null) {
                                    db.updateTask(next)
                                    if (next.remindMillis != null) ReminderScheduler.schedule(requireContext(), next)
                                    else ReminderScheduler.cancel(requireContext(), next.id)
                                }
                                reload()
                            }
                            1 -> {
                                db.softDeleteTask(t.id)
                                ReminderScheduler.cancel(requireContext(), t.id)
                                reload()
                                val root = requireActivity().findViewById<View>(android.R.id.content)
                                Snackbar.make(root, R.string.task_deleted, Snackbar.LENGTH_LONG)
                                    .setAction(R.string.undo) { db.restoreTask(t.id); reload() }
                                    .show()
                            }
                        }
                        true
                    }
                }.show(); true
            }
        }

        private fun isToday(ms: Long): Boolean {
            val c1 = Calendar.getInstance().apply { timeInMillis = ms }
            val c2 = Calendar.getInstance()
            return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) && c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
        }
        private fun isTomorrow(ms: Long): Boolean {
            val c1 = Calendar.getInstance().apply { timeInMillis = ms }
            val c2 = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
            return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) && c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
        }
    }
}
