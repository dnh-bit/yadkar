package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.Jalali
import ir.alirezaoudi.yadkar.data.Stats
import ir.alirezaoudi.yadkar.data.Task
import java.util.Calendar

/**
 * Stats screen: brand stat cards + weekly bars + 12-week heatmap.
 * Read-only presentation of [Stats]; no data is written here.
 */
class StatsFragment : Fragment() {

    private lateinit var statPct: TextView
    private lateinit var statAll: TextView
    private lateinit var statDone: TextView
    private lateinit var statOverdue: TextView
    private lateinit var statToday: TextView
    private lateinit var statStreak: TextView
    private lateinit var subtitle: TextView
    private lateinit var emptyBlock: android.view.View
    private lateinit var weeklyCard: View
    private lateinit var heatmapCard: View
    private lateinit var bars: BarChartView
    private lateinit var heatmap: HeatmapView
    private var reloadGeneration = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.fragment_stats, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) {
        statPct = v.findViewById(R.id.statPct)
        statAll = v.findViewById(R.id.statAll)
        statDone = v.findViewById(R.id.statDone)
        statOverdue = v.findViewById(R.id.statOverdue)
        statToday = v.findViewById(R.id.statToday)
        statStreak = v.findViewById(R.id.statStreak)
        subtitle = v.findViewById(R.id.statsSubtitle)
        emptyBlock = v.findViewById(R.id.statsEmpty)
        weeklyCard = v.findViewById(R.id.weeklyCard)
        heatmapCard = v.findViewById(R.id.heatmapCard)
        bars = v.findViewById(R.id.weeklyBars)
        v.findViewById<TextView>(R.id.heatTitle).text = Format.fa(getString(R.string.stats_heatmap))
        heatmap = v.findViewById(R.id.heatmap)
        reload()
    }

    fun reload() {
        if (!isAdded) return
        val request = ++reloadGeneration
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val tasks: List<Task> = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val db = Db(appContext)
                try {
                    db.query("deleted=0 AND archived=0")
                } finally {
                    db.close()
                }
            }
            if (!isAdded || request != reloadGeneration) return@launch
            render(tasks)
        }
    }

    private fun render(tasks: List<Task>) {
        val s = Stats.summary(tasks)
        // With no tasks at all every figure is zero, and a lone "۰" reads like a stray dot;
        // show a dash instead and hide the charts, which would be empty tracks.
        val empty = s.total == 0
        fun count(value: Int): String = if (empty) "—" else Format.fa(value)

        statPct.text = if (empty) "—" else Format.fa("${s.completionRate}٪")
        statAll.text = count(s.total)
        statDone.text = count(s.done)
        statOverdue.text = count(s.overdue)
        statToday.text = count(s.today)
        statStreak.text =
            if (empty) "—" else Format.fa("${s.currentStreak} ${getString(R.string.stats_day_unit)}")

        subtitle.text = Format.fa(getString(R.string.stats_subtitle, s.total, s.bestStreak))
        emptyBlock.visibility = if (empty) View.VISIBLE else View.GONE
        weeklyCard.visibility = if (empty) View.GONE else View.VISIBLE
        heatmapCard.visibility = if (empty) View.GONE else View.VISIBLE

        renderWeekly(tasks)
        renderHeatmap(tasks)
    }

    private fun renderWeekly(tasks: List<Task>) {
        val data = Stats.weeklyBars(tasks, weeks = 7)
        val labels = data.map { weekLabel(it.key) }
        bars.submit(labels, data.map { it.count })
    }

    private fun renderHeatmap(tasks: List<Task>) {
        heatmap.submit(Stats.heatmap(tasks, days = 84).map { it.count })
    }

    /** Day-of-month of the week start, in Persian digits. */
    private fun weekLabel(dayKey: String): String {
        val parts = dayKey.split('-').mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return ""
        val c = Calendar.getInstance().apply {
            set(parts[0], parts[1] - 1, parts[2], 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val j = Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        return Format.fa(j[2])
    }
}
