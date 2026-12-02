package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.snackbar.Snackbar
import ir.alirezaoudi.yadkar.MainActivity
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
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
    private lateinit var empty: View
    private lateinit var searchInput: EditText
    private var filter = "all"
    private var searchQuery = ""

    companion object { fun newInstance(f: String) = TasksFragment().apply { arguments = Bundle().apply { putString("filter", f) } } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        filter = arguments?.getString("filter") ?: "all"
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.fragment_tasks, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) {
        db = Db(requireContext())
        recycler = v.findViewById(R.id.recycler)
        empty = v.findViewById(R.id.empty)
        searchInput = v.findViewById(R.id.searchInput)
        adapter = TaskAdapter()
        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter

        v.findViewById<View>(R.id.btnSettings).setOnClickListener {
            startActivity(android.content.Intent(requireContext(), SettingsActivity::class.java))
        }
        val chips = v.findViewById<ChipGroup>(R.id.filterChips)
        chips.setOnCheckedStateChangeListener { _, _ -> reload() }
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

    fun reload() {
        val view = view ?: return
        val chips = view.findViewById<ChipGroup>(R.id.filterChips)
        val sel = when (chips.checkedChipId) {
            R.id.chipToday -> "today"
            R.id.chipOverdue -> "overdue"
            R.id.chipDone -> "done"
            else -> "all"
        }
        val base = if (searchQuery.isNotBlank()) db.search(searchQuery, includeDone = sel == "done") else db.query()
        val tasks = base.filter { t ->
            when (sel) {
                "today" -> t.dueMillis != null && !t.done && isSameDay(t.dueMillis)
                "overdue" -> t.isOverdue
                "done" -> t.done
                else -> !t.done
            }
        }.sortedWith(compareBy<Task> { !it.pinned }.thenBy { it.dueMillis ?: Long.MAX_VALUE }.thenByDescending { it.priority.rank })
        adapter.submit(tasks)
        empty.visibility = if (tasks.isEmpty()) View.VISIBLE else View.GONE
        recycler.visibility = if (tasks.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun isSameDay(ms: Long): Boolean {
        val c1 = Calendar.getInstance().apply { timeInMillis = ms }
        val c2 = Calendar.getInstance()
        return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) && c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
    }

    inner class TaskAdapter : RecyclerView.Adapter<TaskAdapter.VH>() {
        private val items = mutableListOf<Task>()
        private val jf = SimpleDateFormat("HH:mm", Locale.getDefault())

        fun submit(list: List<Task>) { items.clear(); items.addAll(list); notifyDataSetChanged() }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(R.id.title)
            val meta: TextView = v.findViewById(R.id.meta)
            val prio: View = v.findViewById(R.id.prio)
            val check: ImageView = v.findViewById(R.id.check)
            val alarm: ImageView = v.findViewById(R.id.alarmIcon)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_task, parent, false)
            return VH(v)
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val t = items[pos]
            h.title.text = (if (t.pinned) "📌 " else "") + t.title
            h.title.paintFlags = if (t.done) h.title.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                                else h.title.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
            val j = t.dueInJalali()
            val meta = buildString {
                if (j != null) {
                    append("${ir.alirezaoudi.yadkar.data.Jalali.MONTHS_FA[j[1]-1]} ${j[2]}")
                    if (t.hasTime) append(" · ${jf.format(Date(t.dueMillis!!))}")
                }
                if (t.project != "Inbox") append("  ·  ${t.project}")
                if (t.tags.isNotEmpty()) append("  ·  ${t.tags.joinToString(" ") { "#$it" }}")
            }
            h.meta.text = meta
            h.meta.setTextColor(
                if (t.isOverdue) ContextCompat.getColor(h.itemView.context, R.color.priority_urgent)
                else ContextCompat.getColor(h.itemView.context, android.R.color.darker_gray)
            )
            val dotColor = when (t.priority) {
                ir.alirezaoudi.yadkar.data.Priority.URGENT -> R.color.priority_urgent
                ir.alirezaoudi.yadkar.data.Priority.HIGH -> R.color.priority_high
                ir.alirezaoudi.yadkar.data.Priority.MEDIUM -> R.color.priority_medium
                ir.alirezaoudi.yadkar.data.Priority.LOW -> R.color.priority_low
                else -> R.color.priority_none
            }
            h.prio.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(h.itemView.context, dotColor))
            h.check.setImageResource(if (t.done) R.drawable.ic_check else android.R.drawable.checkbox_off_background)
            h.check.setColorFilter(ContextCompat.getColor(h.itemView.context, if (t.done) R.color.priority_low else R.color.priority_none))
            h.alarm.visibility = if (t.remindMillis != null) View.VISIBLE else View.GONE

            h.check.setOnClickListener {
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
            h.itemView.setOnClickListener {
                EditTaskSheet.newInstance(t.id).show(parentFragmentManager, "edit")
            }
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
                }.show()
                true
            }
        }
    }
}
