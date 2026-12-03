package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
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
    private lateinit var bars: BarChartView
    private lateinit var heatmap: HeatmapView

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
        bars = v.findViewById(R.id.weeklyBars)
        heatmap = v.findViewById(R.id.heatmap)
        reload()
    }

    fun reload() {
        if (!isAdded) return
        val db = Db(requireContext())
        val tasks: List<Task> = try {
            db.query("deleted=0 AND archived=0")
        } finally {
            db.close()
        }
        val s = Stats.summary(tasks)

        statPct.text = Format.fa("${s.completionRate}٪")
        statAll.text = Format.fa(s.total)
        statDone.text = Format.fa(s.done)
        statOverdue.text = Format.fa(s.overdue)
        statToday.text = Format.fa(s.today)
        statStreak.text = Format.fa("${s.currentStreak} ${getString(R.string.stats_day_unit)}")

        subtitle.text = Format.fa(getString(R.string.stats_subtitle, s.total, s.bestStreak))
        emptyBlock.visibility = if (s.total == 0) View.VISIBLE else View.GONE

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
