package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ir.alirezaoudi.yadkar.R

/**
 * Reminder presets: بدون یادآوری / هنگام سررسید / ۱۵، ۳۰ دقیقه / ۱، ۲ ساعت / ۱ روز قبل /
 * زمان سفارشی.
 *
 * Only the *choice* lives here. The offsets are minutes-before-due and the caller
 * (EditTaskSheet) turns the chosen offset into `remindMillis` exactly as it always did — the
 * reminder computation itself is untouched.
 */
class ReminderSheet : BottomSheetDialogFragment() {

    /**
     * [offsetMinutes] is null for «بدون یادآوری», 0 for «هنگام سررسید» and a positive
     * minutes-before value otherwise; [custom] asks the caller to open the time picker.
     */
    var onPick: ((offsetMinutes: Int?, custom: Boolean) -> Unit)? = null

    /** Offset currently in force, so the sheet can mark the matching row. */
    private var currentOffset: Int? = null
    private var hasDue = true

    companion object {
        fun newInstance(currentOffset: Int?, hasDue: Boolean) = ReminderSheet().apply {
            arguments = Bundle().apply {
                putInt("offset", currentOffset ?: Int.MIN_VALUE)
                putBoolean("has_due", hasDue)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val stored = arguments?.getInt("offset", Int.MIN_VALUE) ?: Int.MIN_VALUE
        currentOffset = if (stored == Int.MIN_VALUE) null else stored
        hasDue = arguments?.getBoolean("has_due", true) ?: true
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.sheet_pick_reminder, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) {
        val ctx = requireContext()
        val list = v.findViewById<LinearLayout>(R.id.presetList)
        val hint = v.findViewById<TextView>(R.id.tvHint)
        hint.visibility = if (hasDue) View.GONE else View.VISIBLE

        val inflater = LayoutInflater.from(ctx)
        for ((label, offset) in ReminderPresets.presets(ctx)) {
            val row = inflater.inflate(R.layout.item_preset_row, list, false)
            row.findViewById<TextView>(R.id.tvPreset).text = label
            row.findViewById<ImageView>(R.id.ivCheck).visibility =
                if (offset == currentOffset) View.VISIBLE else View.INVISIBLE
            row.setOnClickListener {
                onPick?.invoke(offset, false)
                dismiss()
            }
            list.addView(row)
        }

        val custom = inflater.inflate(R.layout.item_preset_row, list, false)
        custom.findViewById<TextView>(R.id.tvPreset).text = ctx.getString(R.string.remind_custom)
        // A custom offset is any value the presets do not cover.
        val isCustom = currentOffset != null && !ReminderPresets.isPreset(ctx, currentOffset!!)
        custom.findViewById<ImageView>(R.id.ivCheck).visibility =
            if (isCustom) View.VISIBLE else View.INVISIBLE
        custom.setOnClickListener {
            onPick?.invoke(currentOffset, true)
            dismiss()
        }
        list.addView(custom)
    }
}
