package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import java.util.Calendar

class StatsFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.fragment_stats, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) { reload() }

    fun reload() {
        val v = view ?: return
        val db = Db(requireContext())
        val all = db.query("deleted=0 AND archived=0")
        val done = all.count { it.done }
        val overdue = all.count { it.isOverdue }
        val todayMs = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
        }.timeInMillis
        val todayBegin = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
        }.timeInMillis
        val today = all.count { it.dueMillis != null && it.dueMillis in todayBegin..todayMs && !it.done }

        fun fa(n: Int) = n.toString().map { faDigits[it-'0'] }.joinToString("")

        v.findViewById<TextView>(R.id.statAll).text = fa(all.size)
        v.findViewById<TextView>(R.id.statDone).text = fa(done)
        v.findViewById<TextView>(R.id.statToday).text = fa(today)
        v.findViewById<TextView>(R.id.statOverdue).text = fa(overdue)
        val pct = if (all.isEmpty()) 0 else (done * 100 / all.size)
        v.findViewById<TextView>(R.id.statPct).text = "٪${fa(pct)}"
    }

    private val faDigits = listOf('۰','۱','۲','۳','۴','۵','۶','۷','۸','۹')
}
