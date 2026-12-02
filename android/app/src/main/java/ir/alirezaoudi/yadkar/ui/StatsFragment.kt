package ir.alirezaoudi.yadkar.ui

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.Stats

class StatsFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.fragment_stats, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) { reload() }

    fun reload() {
        val v = view ?: return
        val db = Db(requireContext())
        val tasks = db.query("deleted=0 AND archived=0")
        val s = Stats.summary(tasks)
        fun fa(n: Int) = n.toString().map { faDigits[it - '0'] }.joinToString("")

        v.findViewById<TextView>(R.id.statAll).text = fa(s.total)
        v.findViewById<TextView>(R.id.statDone).text = fa(s.done)
        v.findViewById<TextView>(R.id.statToday).text = fa(s.today)
        v.findViewById<TextView>(R.id.statOverdue).text = fa(s.overdue)
        v.findViewById<TextView>(R.id.statPct).text = "٪${fa(s.completionRate)}"
        v.findViewById<TextView>(R.id.statStreak).text = "استریک فعلی: ${fa(s.currentStreak)} روز · بهترین: ${fa(s.bestStreak)}"

        renderWeekly(v, tasks)
        renderHeatmap(v, tasks)
    }

    private fun renderWeekly(v: View, tasks: List<ir.alirezaoudi.yadkar.data.Task>) {
        val bars = v.findViewById<LinearLayout>(R.id.weeklyBars)
        bars.removeAllViews()
        val data = Stats.weeklyBars(tasks, weeks = 7)
        val max = (data.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1)
        val density = resources.displayMetrics.density
        for (d in data) {
            val col = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }
            val h = (80 * density * (d.count.toFloat() / max)).toInt().coerceAtLeast((4*density).toInt())
            val bar = View(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams((16*density).toInt(), h)
                setBackgroundColor(Color.parseColor("#7C5CFF"))
            }
            val lbl = TextView(requireContext()).apply {
                text = d.count.toString(); textSize = 10f; gravity = Gravity.CENTER
            }
            col.addView(bar); col.addView(lbl); bars.addView(col)
        }
    }

    private fun renderHeatmap(v: View, tasks: List<ir.alirezaoudi.yadkar.data.Task>) {
        val grid = v.findViewById<GridLayout>(R.id.heatmap)
        grid.removeAllViews()
        val data = Stats.heatmap(tasks, days = 84)
        val density = resources.displayMetrics.density
        val size = (18 * density).toInt()
        val pad = (2 * density).toInt()
        grid.columnCount = 12
        for (d in data) {
            val cell = View(requireContext())
            val lp = GridLayout.LayoutParams().apply { width = size; height = size; setMargins(pad,pad,pad,pad) }
            cell.layoutParams = lp
            val color = when {
                d.count <= 0 -> "#E5E7EB"
                d.count == 1 -> "#C4B5FD"
                d.count == 2 -> "#A78BFA"
                else -> "#7C5CFF"
            }
            cell.setBackgroundColor(Color.parseColor(color))
            grid.addView(cell)
        }
    }

    private val faDigits = listOf('۰','۱','۲','۳','۴','۵','۶','۷','۸','۹')
}
