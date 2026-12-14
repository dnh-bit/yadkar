package ir.alirezaoudi.yadkar.ui

import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.reminder.NagSettings

object NagPanel {
    fun bind(root: View, initial: NagSettings, save: (NagSettings) -> Unit) {
        val ctx = root.context
        val toggle = root.findViewById<MaterialSwitch>(R.id.nagToggle)
        val interval = root.findViewById<View>(R.id.nagInterval)
        val limit = root.findViewById<View>(R.id.nagLimit)
        var current = initial
        fun minutes(value: Int) = ctx.getString(R.string.nag_minutes, Format.fa(value))
        fun times(value: Int) = ctx.getString(R.string.nag_times, Format.fa(value))
        fun render() {
            interval.findViewById<TextView>(R.id.rowSubtitle).text = minutes(current.minutes)
            limit.findViewById<TextView>(R.id.rowSubtitle).text = times(current.limit)
            for (row in listOf(interval, limit)) {
                row.isEnabled = current.enabled
                row.alpha = if (current.enabled) 1f else 0.5f
            }
        }
        fun update(value: NagSettings) {
            if (value == current) return
            current = value
            save(value)
            render()
        }
        fun row(view: View, icon: Int, title: Int, options: List<Int>, label: (Int) -> String,
                selected: () -> Int, change: (Int) -> NagSettings) {
            view.findViewById<ImageView>(R.id.rowIcon).setImageResource(icon)
            view.findViewById<TextView>(R.id.rowTitle).setText(title)
            view.findViewById<TextView>(R.id.rowSubtitle).visibility = View.VISIBLE
            view.setOnClickListener {
                MaterialAlertDialogBuilder(ctx).setTitle(title)
                    .setSingleChoiceItems(options.map(label).toTypedArray(), options.indexOf(selected())) { d, i ->
                        d.dismiss()
                        update(change(options[i]))
                    }.setNegativeButton(R.string.close, null).show()
            }
        }
        toggle.isChecked = current.enabled
        toggle.setOnCheckedChangeListener { _, checked -> update(current.copy(enabled = checked)) }
        row(interval, R.drawable.ic_clock, R.string.nag_interval, NagSettings.intervals, ::minutes,
            { current.minutes }) { current.copy(minutes = it) }
        row(limit, R.drawable.ic_bell, R.string.nag_limit, NagSettings.limits, ::times,
            { current.limit }) { current.copy(limit = it) }
        render()
    }
}
