package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.DisplayPrefs
import ir.alirezaoudi.yadkar.data.Jalali
import ir.alirezaoudi.yadkar.data.Stats
import ir.alirezaoudi.yadkar.data.Task
import java.util.Calendar

/**
 * Jalali month calendar + agenda for the selected day. Presentation only.
 */
class CalendarFragment : Fragment(R.layout.fragment_calendar) {

    private var jy: Int = 0
    private var jm: Int = 0
    private var selectedJdn: Int = 0
    private var tasks: List<Task> = emptyList()
    private var counts: Map<String, Int> = emptyMap()
    private var loadGeneration = 0
    private lateinit var adapter: TaskCardAdapter

    private lateinit var monthLabel: TextView
    private lateinit var grid: GridLayout
    private lateinit var weekHeader: LinearLayout
    private lateinit var agendaLabel: TextView
    private lateinit var agendaEmpty: android.view.View
    private lateinit var agendaList: RecyclerView

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        monthLabel = view.findViewById(R.id.monthLabel)
        grid = view.findViewById(R.id.grid)
        weekHeader = view.findViewById(R.id.weekHeader)
        agendaLabel = view.findViewById(R.id.agendaLabel)
        agendaEmpty = view.findViewById(R.id.agendaEmpty)
        agendaList = view.findViewById(R.id.agendaList)

        val today = Jalali.toJalali(
            Calendar.getInstance().get(Calendar.YEAR),
            Calendar.getInstance().get(Calendar.MONTH) + 1,
            Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
        )
        jy = today[0]
        jm = today[1]
        selectedJdn = Jalali.j2d(today[0], today[1], today[2])

        adapter = TaskCardAdapter(object : TaskCardAdapter.Listener {
            override fun onOpen(task: Task) {
                EditTaskSheet.newInstance(task.id).show(parentFragmentManager, "edit")
            }

            override fun onToggle(task: Task, done: Boolean, source: View) {
                val nextId = TaskActions.setDone(requireContext(), task, done)
                source.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                load()
                if (done) {
                    Snackbar.make(requireView(), getString(R.string.task_done), Snackbar.LENGTH_LONG)
                        .setAction(R.string.undo) {
                            TaskActions.undoDone(requireContext(), task, nextId)
                            load()
                        }
                        .show()
                }
            }

            override fun onPin(task: Task) {
                TaskActions.togglePinned(requireContext(), task)
                load()
            }
        }, showPinHint = false)

        agendaList.layoutManager = LinearLayoutManager(requireContext())
        agendaList.adapter = adapter

        buildWeekHeader()
        view.findViewById<View>(R.id.btnPrev).setOnClickListener { shiftMonth(-1) }
        view.findViewById<View>(R.id.btnNext).setOnClickListener { shiftMonth(1) }
        view.findViewById<View>(R.id.calMode).setOnClickListener {
            val now = Jalali.toJalali(
                Calendar.getInstance().get(Calendar.YEAR),
                Calendar.getInstance().get(Calendar.MONTH) + 1,
                Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
            )
            jy = now[0]
            jm = now[1]
            selectedJdn = Jalali.j2d(now[0], now[1], now[2])
            load()
        }

        load()
    }

    fun reload() {
        if (isAdded) load()
    }

    private fun shiftMonth(delta: Int) {
        var m = jm + delta
        var y = jy
        if (m < 1) { m = 12; y -= 1 }
        if (m > 12) { m = 1; y += 1 }
        jy = y
        jm = m
        // keep the selection inside the visible month
        selectedJdn = Jalali.j2d(y, m, 1)
        load()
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
            tasks = result.first
            adapter.setTagColors(result.second)
            adapter.setDisplay(result.third)
            counts = tasks.filter { it.dueMillis != null }
                .groupingBy { Stats.dayKey(it.dueMillis!!) }
                .eachCount()
            buildGrid()
            renderAgenda()
        }
    }

    /**
     * Day-name row and grid share one explicit RTL direction so Saturday is always the right-most
     * column, whatever the resolved layout direction of the Activity is. The grid would otherwise
     * follow the locale of the device, which is LTR on an English phone even though the whole UI
     * is Persian.
     */
    private fun buildWeekHeader() {
        weekHeader.removeAllViews()
        weekHeader.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val ctx = requireContext()
        Jalali.WEEKDAYS_FA.forEach { name ->
            val tv = TextView(ctx).apply {
                text = name.replace("‌", "")
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(ctx, R.color.md_on_surface_variant))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            weekHeader.addView(tv)
        }
    }

    private fun buildGrid() {
        monthLabel.text = Format.jalaliMonthTitle(jy, jm)
        grid.removeAllViews()
        // GridLayout does not mirror its columns, so the grid is pinned to LTR and every cell is
        // placed in a physical column. Saturday must be the right-most column (the start side in
        // RTL), so the weekday sequence 0..6 maps to columns 6..0.
        grid.layoutDirection = View.LAYOUT_DIRECTION_LTR
        val ctx = requireContext()
        val todayJdn = run {
            val c = Calendar.getInstance()
            Jalali.j2d(
                Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))[0],
                Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))[1],
                Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))[2]
            )
        }

        val firstJdn = Jalali.j2d(jy, jm, 1)
        val leading = weekdayIndex(firstJdn)

        val days = Jalali.monthLength(jy, jm)
        for (day in 1..days) {
            val jdn = firstJdn + (day - 1)
            val cell = LayoutInflater.from(ctx).inflate(R.layout.item_day, grid, false)
            val number = cell.findViewById<TextView>(R.id.dayNumber)
            val dot = cell.findViewById<View>(R.id.dayDot)
            val g = Jalali.d2g(jdn)
            val key = String.format("%04d-%02d-%02d", g[0], g[1], g[2])

            val slot = leading + day - 1
            cell.layoutParams = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(46)
                rowSpec = GridLayout.spec(slot / 7, 1f)
                columnSpec = GridLayout.spec(6 - (slot % 7), 1f)
                // Same 1 dp inset the inflated cell used to bring with it.
                setMargins(dp(1), dp(1), dp(1), dp(1))
            }

            number.text = Format.fa(day)
            dot.visibility = if ((counts[key] ?: 0) > 0) View.VISIBLE else View.GONE

            when {
                jdn == selectedJdn -> {
                    number.setBackgroundResource(R.drawable.bg_day_selected)
                    number.setTextColor(ContextCompat.getColor(ctx, R.color.md_on_primary))
                    // The dot sits below the circle now, so it keeps the accent colour and
                    // stays visible instead of blending into the filled day.
                    dot.backgroundTintList = android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(ctx, R.color.md_primary)
                    )
                }
                jdn == todayJdn -> {
                    number.setBackgroundResource(R.drawable.bg_day_today)
                    number.setTextColor(ContextCompat.getColor(ctx, R.color.md_primary))
                }
                else -> {
                    number.setBackgroundResource(0)
                    number.setTextColor(ContextCompat.getColor(ctx, R.color.md_on_surface))
                    dot.backgroundTintList = android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(ctx, R.color.md_primary)
                    )
                }
            }

            cell.setOnClickListener {
                selectedJdn = jdn
                buildGrid()
                renderAgenda()
            }
            grid.addView(cell)
        }
    }

    private fun renderAgenda() {
        val key = dayKey(selectedJdn)
        val dayTasks = tasks.filter { it.dueMillis != null && Stats.dayKey(it.dueMillis!!) == key }
            .sortedWith(
                compareBy<Task> { it.done }
                    .thenBy { it.dueMillis ?: Long.MAX_VALUE }
                    .thenByDescending { it.priority.rank }
            )
        adapter.submit(dayTasks)
        agendaEmpty.visibility = if (dayTasks.isEmpty()) View.VISIBLE else View.GONE
        val label = Format.jalaliLong(midday(selectedJdn))
        agendaLabel.text = if (dayTasks.isEmpty()) {
            label
        } else {
            Format.fa("$label · ${dayTasks.size} ${getString(R.string.cal_task_unit)}")
        }
    }

    private fun weekdayIndex(jdn: Int): Int {
        val g = Jalali.d2g(jdn)
        val c = Calendar.getInstance().apply {
            set(g[0], g[1] - 1, g[2], 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return c.get(Calendar.DAY_OF_WEEK) % 7
    }

    private fun dayKey(jdn: Int): String {
        val g = Jalali.d2g(jdn)
        return String.format("%04d-%02d-%02d", g[0], g[1], g[2])
    }

    private fun midday(jdn: Int): Long {
        val g = Jalali.d2g(jdn)
        return Calendar.getInstance().apply {
            set(g[0], g[1] - 1, g[2], 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
