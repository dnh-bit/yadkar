package ir.alirezaoudi.yadkar.ui

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.ChipGroup
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.Jalali
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler
import java.util.Calendar

class CalendarFragment : Fragment() {
    private lateinit var db: Db
    private var jy = 0; private var jm = 0; private var selectedDay = 0
    private var weekMode = false
    private lateinit var agendaAdapter: AgendaAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.fragment_calendar, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) {
        db = Db(requireContext())
        val today = Calendar.getInstance()
        val j = Jalali.toJalali(today.get(Calendar.YEAR), today.get(Calendar.MONTH) + 1, today.get(Calendar.DAY_OF_MONTH))
        jy = j[0]; jm = j[1]; selectedDay = j[2]

        v.findViewById<TextView>(R.id.btnPrev).setOnClickListener { shift(-1) }
        v.findViewById<TextView>(R.id.btnNext).setOnClickListener { shift(1) }
        v.findViewById<ChipGroup>(R.id.calMode).setOnCheckedStateChangeListener { _, ids ->
            weekMode = ids.contains(R.id.chipWeek); render()
        }
        val rv = v.findViewById<RecyclerView>(R.id.agendaList)
        agendaAdapter = AgendaAdapter()
        rv.layoutManager = LinearLayoutManager(requireContext())
        rv.adapter = agendaAdapter
        render()
    }

    private fun shift(dir: Int) {
        if (weekMode) {
            val g = Jalali.toGregorian(jy, jm, selectedDay.coerceAtLeast(1))
            val c = Calendar.getInstance().apply { set(g[0], g[1]-1, g[2]); add(Calendar.DAY_OF_YEAR, 7*dir) }
            val j = Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH)+1, c.get(Calendar.DAY_OF_MONTH))
            jy=j[0]; jm=j[1]; selectedDay=j[2]
        } else {
            jm += dir
            if (jm == 0) { jm = 12; jy-- }
            if (jm == 13) { jm = 1; jy++ }
            selectedDay = selectedDay.coerceAtMost(Jalali.monthLength(jy,jm))
        }
        render()
    }

    fun reload() { if (view != null) render() }

    private data class DayCell(val jy: Int, val jm: Int, val jd: Int, val inMonth: Boolean)

    private fun render() {
        val v = view ?: return
        v.findViewById<TextView>(R.id.monthLabel).text = "${Jalali.MONTHS_FA[jm-1]} $jy"
        val cellsData = daysToShow()
        val todayJ = todayJalali()
        val dueMap = db.query("deleted=0 AND archived=0 AND dueMillis IS NOT NULL").mapNotNull { t ->
            t.dueInJalali()?.let { Triple(it[0], it[1], it[2]) to t.done }
        }
        val hasDue = dueMap.filter { !it.second }.map { it.first }.toSet()
        val hasDone = dueMap.filter { it.second }.map { it.first }.toSet()

        val grid = v.findViewById<GridView>(R.id.grid)
        val cells: List<Any?> = buildList {
            addAll(List(7) { null as Any? }) // headers
            for (d in cellsData) add(d)
        }
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = cells.size
            override fun getItem(pos: Int) = cells[pos]
            override fun getItemId(pos: Int) = pos.toLong()
            override fun getView(pos: Int, conv: View?, parent: ViewGroup): View {
                val tv = (conv as? TextView) ?: TextView(requireContext()).apply {
                    gravity = android.view.Gravity.CENTER; textSize = 14f; setPadding(0,18,0,18)
                }
                val item = cells[pos]
                if (pos < 7) {
                    tv.text = Jalali.WEEKDAYS_FA[pos].take(1); tv.alpha = 0.55f; tv.setBackgroundColor(Color.TRANSPARENT); tv.setTextColor(Color.DKGRAY)
                } else if (item !is DayCell) {
                    tv.text = ""; tv.setBackgroundColor(Color.TRANSPARENT)
                } else {
                    val d = item
                    tv.text = d.jd.toString(); tv.alpha = if (d.inMonth) 1f else 0.35f
                    val key = Triple(d.jy, d.jm, d.jd)
                    val isToday = todayJ[0]==d.jy && todayJ[1]==d.jm && todayJ[2]==d.jd
                    val isSel = d.jy==jy && d.jm==jm && d.jd==selectedDay
                    when {
                        isSel -> { tv.setBackgroundColor(Color.parseColor("#7C5CFF")); tv.setTextColor(Color.WHITE) }
                        isToday -> { tv.setBackgroundColor(Color.parseColor("#E9E3FF")); tv.setTextColor(Color.parseColor("#5B3FD1")) }
                        key in hasDue -> { tv.setBackgroundColor(Color.TRANSPARENT); tv.setTextColor(Color.parseColor("#DC2626")) }
                        key in hasDone -> { tv.setBackgroundColor(Color.TRANSPARENT); tv.setTextColor(Color.parseColor("#16A34A")) }
                        else -> { tv.setBackgroundColor(Color.TRANSPARENT); tv.setTextColor(Color.parseColor("#1B1B21")) }
                    }
                }
                return tv
            }
        }
        grid.setOnItemClickListener { _, _, pos, _ ->
            val item = cells.getOrNull(pos) as? DayCell ?: return@setOnItemClickListener
            jy = item.jy; jm = item.jm; selectedDay = item.jd
            render()
        }
        renderAgenda(v)
    }

    private fun daysToShow(): List<DayCell> {
        val len = Jalali.monthLength(jy, jm)
        if (!weekMode) return (1..len).map { DayCell(jy, jm, it, true) }
        val g = Jalali.toGregorian(jy, jm, selectedDay.coerceIn(1,len))
        val c = Calendar.getInstance().apply { set(g[0],g[1]-1,g[2]) }
        val dow = c.get(Calendar.DAY_OF_WEEK)
        val satOffset = when (dow) { Calendar.SATURDAY -> 0; Calendar.SUNDAY -> 1; Calendar.MONDAY -> 2; Calendar.TUESDAY -> 3; Calendar.WEDNESDAY -> 4; Calendar.THURSDAY -> 5; else -> 6 }
        c.add(Calendar.DAY_OF_YEAR, -satOffset)
        return (0..6).map {
            val cc = Calendar.getInstance().apply { timeInMillis = c.timeInMillis; add(Calendar.DAY_OF_YEAR, it) }
            val jj = Jalali.toJalali(cc.get(Calendar.YEAR), cc.get(Calendar.MONTH)+1, cc.get(Calendar.DAY_OF_MONTH))
            DayCell(jj[0], jj[1], jj[2], jj[0]==jy && jj[1]==jm)
        }
    }

    private fun renderAgenda(v: View) {
        val label = v.findViewById<TextView>(R.id.agendaLabel)
        label.text = "کارهای ${selectedDay} ${Jalali.MONTHS_FA[jm-1]}"
        val tasks = db.query("deleted=0 AND archived=0 AND dueMillis IS NOT NULL").filter {
            val j = it.dueInJalali() ?: return@filter false
            j[0]==jy && j[1]==jm && j[2]==selectedDay
        }.sortedBy { it.done }
        agendaAdapter.submit(tasks) { t ->
            val now = System.currentTimeMillis()
            val nt = t.copy(done = !t.done, doneAt = if (!t.done) now else null)
            db.updateTask(nt)
            if (nt.done) {
                if (t.remindMillis != null) ReminderScheduler.cancel(requireContext(), t.id)
                val rule = t.recurrence()
                if (rule != null && t.dueMillis != null) {
                    val (next, _) = ir.alirezaoudi.yadkar.data.Recurrence.onComplete(t, now)
                    if (next != null) {
                        val nid = db.insertTask(next)
                        if (next.remindMillis != null) ReminderScheduler.schedule(requireContext(), next.copy(id=nid))
                    }
                }
            }
            render()
        }
    }

    private fun todayJalali(): IntArray {
        val t = Calendar.getInstance()
        return Jalali.toJalali(t.get(Calendar.YEAR), t.get(Calendar.MONTH)+1, t.get(Calendar.DAY_OF_MONTH))
    }

    inner class AgendaAdapter : RecyclerView.Adapter<AgendaAdapter.VH>() {
        private val items = mutableListOf<Task>()
        private var onToggle: ((Task)->Unit)? = null
        fun submit(list: List<Task>, toggle: (Task)->Unit) { items.clear(); items.addAll(list); onToggle = toggle; notifyDataSetChanged() }
        inner class VH(v: View): RecyclerView.ViewHolder(v) { val t: TextView = v.findViewById(android.R.id.text1) }
        override fun onCreateViewHolder(p: ViewGroup, vt: Int): VH {
            val tv = android.widget.TextView(requireContext()).apply {
                setPadding(24,24,24,24); textSize=15f
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            tv.id = android.R.id.text1
            return VH(tv)
        }
        override fun getItemCount() = items.size
        override fun onBindViewHolder(h: VH, pos: Int) {
            val t = items[pos]
            h.t.text = (if (t.done) "✓ " else "○ ") + t.title
            h.t.alpha = if (t.done) 0.5f else 1f
            h.t.setOnClickListener { onToggle?.invoke(t) }
        }
    }
}
