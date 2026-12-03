package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Jalali

/**
 * Jalali month-grid date picker.
 *
 * Replaces the three year/month/day text fields the sheet used to show. Calendar arithmetic is
 * entirely [Jalali]'s — this class only decides which days to draw and hands back the picked
 * Jalali jdn; converting to a wall-clock time stays with the caller so no scheduling rule moves
 * into the UI layer.
 */
class JalaliDatePickerSheet : BottomSheetDialogFragment() {

    /**
     * Callback holder. A dialog fragment outlives `onViewCreated`'s closure, so the listener is
     * set by the caller right before `show()`; the parent/activity fallbacks below keep a
     * re-created fragment working too.
     */
    var onPick: ((Int) -> Unit)? = null

    private var initialJdn: Int = 0
    private var viewJy: Int = 0
    private var viewJm: Int = 0
    private var selectedJdn: Int = 0

    private lateinit var tvMonth: TextView
    private lateinit var grid: GridLayout
    private lateinit var weekHeader: LinearLayout

    companion object {
        fun newInstance(jdn: Int) = JalaliDatePickerSheet().apply {
            arguments = Bundle().apply { putInt("jdn", jdn) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initialJdn = arguments?.getInt("jdn", 0) ?: 0
        if (initialJdn <= 0) initialJdn = DateGrid.jdnOf(System.currentTimeMillis())
        selectedJdn = initialJdn
        val j = Jalali.d2j(selectedJdn)
        viewJy = j[0]
        viewJm = j[1]
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.sheet_pick_date, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) {
        tvMonth = v.findViewById(R.id.tvMonth)
        grid = v.findViewById(R.id.grid)
        weekHeader = v.findViewById(R.id.weekHeader)

        DateGrid.fillWeekHeader(weekHeader)
        v.findViewById<View>(R.id.btnPrevMonth).setOnClickListener { shiftMonth(-1) }
        v.findViewById<View>(R.id.btnNextMonth).setOnClickListener { shiftMonth(1) }
        v.findViewById<View>(R.id.btnCancel).setOnClickListener { dismiss() }
        v.findViewById<View>(R.id.btnToday).setOnClickListener {
            selectedJdn = DateGrid.jdnOf(System.currentTimeMillis())
            val j = Jalali.d2j(selectedJdn)
            viewJy = j[0]
            viewJm = j[1]
            render()
        }
        v.findViewById<View>(R.id.btnConfirm).setOnClickListener { pick() }
        render()
    }

    private fun shiftMonth(delta: Int) {
        var m = viewJm + delta
        var y = viewJy
        if (m < 1) { m = 12; y -= 1 }
        if (m > 12) { m = 1; y += 1 }
        if (y !in Jalali.MIN_YEAR..Jalali.MAX_YEAR) return
        viewJy = y
        viewJm = m
        render()
    }

    private fun render() {
        tvMonth.text = DateGrid.monthTitle(viewJy, viewJm)
        DateGrid.render(
            grid = grid,
            jy = viewJy,
            jm = viewJm,
            selectedJdn = selectedJdn,
            todayJdn = DateGrid.jdnOf(System.currentTimeMillis()),
        ) { picked ->
            selectedJdn = picked
            render()
        }
    }

    private fun pick() {
        onPick?.invoke(selectedJdn)
        dismiss()
    }
}
