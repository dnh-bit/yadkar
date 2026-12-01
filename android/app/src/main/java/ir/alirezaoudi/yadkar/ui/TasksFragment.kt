package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.ChipGroup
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
    private var filter = "all"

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
        adapter = TaskAdapter()
        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter

        val chips = v.findViewById<ChipGroup>(R.id.filterChips)
        chips.setOnCheckedStateChangeListener { _, _ -> reload() }
        reload()
    }

    fun reload() {
        val view = view ?: return
        val chips = view.findViewById<ChipGroup>(R.id.filterChips)
        val checked = chips.checkedChipId
        val sel = when (checked) {
            R.id.chipToday -> "today"
            R.id.chipOverdue -> "overdue"
            R.id.chipDone -> "done"
            else -> "all"
        }
        val tasks = db.query().filter { t ->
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
            h.title.text = t.title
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
                val nt = t.copy(done = !t.done, doneAt = if (!t.done) System.currentTimeMillis() else null)
                db.updateTask(nt)
                if (nt.done && t.remindMillis != null) ReminderScheduler.cancel(requireContext(), nt.id)
                reload()
            }
            h.itemView.setOnClickListener {
                EditTaskSheet.newInstance(t.id).show(parentFragmentManager, "edit")
            }
            h.itemView.setOnLongClickListener {
                PopupMenu(requireContext(), h.itemView).apply {
                    menu.add(0, 1, 0, getString(R.string.delete))
                    setOnMenuItemClickListener {
                        db.deleteTask(t.id)
                        ReminderScheduler.cancel(requireContext(), t.id)
                        reload(); true
                    }
                }.show()
                true
            }
        }
    }
}
