package ir.alirezaoudi.yadkar.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.google.android.material.R.attr
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import ir.alirezaoudi.yadkar.R
import java.util.Calendar
import java.util.Locale

/**
 * Branded time picker: HH and MM steppers plus quick minute chips, all in Persian digits.
 *
 * Replaces `android.app.TimePickerDialog`. The output is a plain (hour, minute) pair; whoever
 * called it decides what to do with it, so no reminder or due-date arithmetic lives here.
 */
class TimePickerSheet : BottomSheetDialogFragment() {

    /** Called with 24-hour [hour] and [minute] when the user confirms. */
    var onPick: ((hour: Int, minute: Int) -> Unit)? = null

    private var hour: Int = 0
    private var minute: Int = 0

    private var chips: List<MaterialButton> = emptyList()
    private lateinit var tvTime: TextView
    private lateinit var tvHour: TextView
    private lateinit var tvMinute: TextView

    companion object {
        fun newInstance(hour: Int, minute: Int) = TimePickerSheet().apply {
            arguments = Bundle().apply {
                putInt("hour", hour)
                putInt("minute", minute)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hour = arguments?.getInt("hour", -1) ?: -1
        minute = arguments?.getInt("minute", -1) ?: -1
        if (hour < 0 || minute < 0) {
            val now = Calendar.getInstance()
            hour = now.get(Calendar.HOUR_OF_DAY)
            minute = now.get(Calendar.MINUTE)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.sheet_pick_time, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) {
        tvTime = v.findViewById(R.id.tvTime)
        tvHour = v.findViewById(R.id.tvHour)
        tvMinute = v.findViewById(R.id.tvMinute)

        v.findViewById<View>(R.id.btnHourUp).setOnClickListener { bump(hours = 1) }
        v.findViewById<View>(R.id.btnHourDown).setOnClickListener { bump(hours = -1) }
        v.findViewById<View>(R.id.btnMinuteUp).setOnClickListener { bump(minutes = 5) }
        v.findViewById<View>(R.id.btnMinuteDown).setOnClickListener { bump(minutes = -5) }

        chips = listOf(R.id.btnMin00 to 0, R.id.btnMin15 to 15, R.id.btnMin30 to 30, R.id.btnMin45 to 45)
            .map { (id, value) ->
                val chip = v.findViewById<MaterialButton>(id)
                chip.text = Format.fa(chip.text.toString())
                chip.setOnClickListener { setMinute(value) }
                chip
            }

        v.findViewById<View>(R.id.btnCancel).setOnClickListener { dismiss() }
        v.findViewById<View>(R.id.btnConfirm).setOnClickListener {
            onPick?.invoke(hour, minute)
            dismiss()
        }
        render()
    }

    private fun setMinute(value: Int) {
        minute = value
        render()
    }

    /** Moves the clock by [hours] and/or [minutes], wrapping across midnight the way a clock does. */
    private fun bump(hours: Int = 0, minutes: Int = 0) {
        var total = ((hour * 60 + minute) + hours * 60 + minutes) % (24 * 60)
        if (total < 0) total += 24 * 60
        hour = total / 60
        minute = total % 60
        render()
    }

    private fun render() {
        // Locale.US: the digits are converted to Persian by Format.fa, not by the JVM locale.
        tvHour.text = Format.fa(String.format(Locale.US, "%02d", hour))
        tvMinute.text = Format.fa(String.format(Locale.US, "%02d", minute))
        tvTime.text = Format.fa(String.format(Locale.US, "%02d:%02d", hour, minute))
        // Mirror the current minute on the quick chips so the sheet never looks unselected.
        chips.forEachIndexed { index, chip ->
            val on = minute == index * 15
            chip.backgroundTintList = ColorStateList.valueOf(
                chip.context.themeColor(if (on) attr.colorPrimary else attr.colorPrimaryContainer),
            )
            chip.setTextColor(chip.context.themeColor(if (on) attr.colorOnPrimary else attr.colorOnPrimaryContainer))
        }
    }
}
