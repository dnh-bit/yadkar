package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import ir.alirezaoudi.yadkar.MainActivity
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.Jalali
import java.util.Calendar

class CalendarFragment : Fragment() {
    private lateinit var db: Db
    private var jy = 0; private var jm = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.fragment_calendar, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) {
        db = Db(requireContext())
        val today = Calendar.getInstance()
        val j = Jalali.toJalali(today.get(Calendar.YEAR), today.get(Calendar.MONTH) + 1, today.get(Calendar.DAY_OF_MONTH))
        jy = j[0]; jm = j[1]

        v.findViewById<TextView>(R.id.btnPrev).setOnClickListener { jm--; if (jm == 0) { jm = 12; jy-- }; render() }
        v.findViewById<TextView>(R.id.btnNext).setOnClickListener { jm++; if (jm == 13) { jm = 1; jy++ }; render() }
        render()
    }

    fun reload() { if (view != null) render() }

    private fun render() {
        val v = view ?: return
        v.findViewById<TextView>(R.id.monthLabel).text = "${Jalali.MONTHS_FA[jm-1]} $jy"
        val len = Jalali.monthLength(jy, jm)
        val todayJ = Calendar.getInstance().let {
            Jalali.toJalali(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH))
        }
        // Days with due tasks
        val dueDays = db.query("deleted=0 AND done=0 AND dueMillis IS NOT NULL").mapNotNull { t ->
            t.dueInJalali()?.takeIf { it[0] == jy && it[1] == jm }?.get(2)
        }.toSet()

        val grid = v.findViewById<GridView>(R.id.grid)
        grid.adapter = object : android.widget.BaseAdapter() {
            override fun getCount() = Jalali.WEEKDAYS_FA.size + len
            override fun getItem(pos: Int) = null
            override fun getItemId(pos: Int) = pos.toLong()
            override fun getView(pos: Int, conv: View?, parent: ViewGroup): View {
                val tv = conv as? TextView ?: TextView(requireContext()).apply {
                    gravity = android.view.Gravity.CENTER
                    textSize = 15f
                    setPadding(0, 18, 0, 18)
                }
                if (pos < 7) {
                    tv.text = Jalali.WEEKDAYS_FA[pos]
                    tv.alpha = 0.55f
                    tv.textSize = 12f
                } else {
                    val day = pos - 6
                    tv.text = day.toString()
                    tv.alpha = 1f
                    val isToday = todayJ[0] == jy && todayJ[1] == jm && todayJ[2] == day
                    val hasDue = day in dueDays
                    when {
                        isToday -> { tv.setBackgroundColor(android.graphics.Color.parseColor("#7C5CFF")); tv.setTextColor(android.graphics.Color.WHITE) }
                        hasDue -> tv.setTextColor(android.graphics.Color.parseColor("#7C5CFF"))
                        else -> tv.setTextColor(android.graphics.Color.parseColor("#1B1B21"))
                    }
                }
                return tv
            }
        }
        grid.setOnItemClickListener { _, _, pos, _ ->
            if (pos >= 7) {
                val day = pos - 6
                Toast.makeText(requireContext(), "روز $day ${Jalali.MONTHS_FA[jm-1]}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
