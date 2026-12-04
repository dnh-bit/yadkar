package ir.alirezaoudi.yadkar.ui

import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import ir.alirezaoudi.yadkar.MainActivity
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.SyncEngine
import ir.alirezaoudi.yadkar.data.Jalali
import ir.alirezaoudi.yadkar.data.Priority
import ir.alirezaoudi.yadkar.data.RecurrenceRule
import ir.alirezaoudi.yadkar.data.RepeatFreq
import ir.alirezaoudi.yadkar.data.RepeatMode
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler
import java.util.Calendar
import java.util.Locale

class EditTaskSheet : BottomSheetDialogFragment() {
    interface Parent { fun onSaved() }

    private lateinit var db: Db
    private var editingId: Long = 0
    private var dueCal: Calendar? = null
    private var remindOffsetMin: Int? = null
    private var repeatRule: RecurrenceRule? = null

    companion object {
        fun newInstance(taskId: Long) = EditTaskSheet().apply { arguments = Bundle().apply { putLong("id", taskId) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        editingId = arguments?.getLong("id") ?: 0L
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.sheet_edit_task, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) {
        db = Db(requireContext())
        val existing = if (editingId > 0) db.getTask(editingId) else null

        val title = v.findViewById<EditText>(R.id.inputTitle)
        val notes = v.findViewById<EditText>(R.id.inputNotes)
        val dueRow = v.findViewById<View>(R.id.btnDueDate)
        val timeRow = v.findViewById<View>(R.id.btnDueTime)
        val dueBtn = v.findViewById<TextView>(R.id.tvDueDate)
        val timeBtn = v.findViewById<TextView>(R.id.tvDueTime)
        val sheetTitle = v.findViewById<TextView>(R.id.sheetTitle)
        val prioSpin = v.findViewById<Spinner>(R.id.spinPriority)
        val remindBtn = v.findViewById<TextView>(R.id.btnReminder)
        // The whole row is a touch target, not just the value text.
        val remindRow = v.findViewById<View>(R.id.rowReminder)
        val projectIn = v.findViewById<AutoCompleteTextView>(R.id.inputProject)
        val tagsIn = v.findViewById<EditText>(R.id.inputTags)
        val repeatBtn = v.findViewById<TextView>(R.id.btnRepeat)
        val repeatRow = v.findViewById<View>(R.id.rowRepeat)
        val pinSwitch = v.findViewById<MaterialSwitch>(R.id.switchPin)
        val save = v.findViewById<MaterialButton>(R.id.btnSave)
        val delete = v.findViewById<ImageButton>(R.id.btnDelete)

        sheetTitle.text = getString(if (editingId > 0) R.string.sheet_edit_title else R.string.add_task)
        delete.visibility = if (editingId > 0) View.VISIBLE else View.GONE

        remindBtn.text = getString(R.string.reminder_none)

        val priorities = listOf("بدون اولویت", "کم", "متوسط", "زیاد", "فوری")
        // The closed spinner needs a view that fits inside 48dp; the dropdown itself keeps the
        // taller touch-target row.
        val prioAdapter =
            ArrayAdapter(requireContext(), R.layout.item_dropdown_selected, priorities)
        prioAdapter.setDropDownViewResource(R.layout.item_dropdown)
        prioSpin.adapter = prioAdapter

        val projects = (db.allProjects() + listOf("Inbox", "کار", "شخصی", "مطالعه")).distinct()
        projectIn.setAdapter(ArrayAdapter(requireContext(), R.layout.item_dropdown, projects))

        fun fmt(cal: Calendar): String = Format.jalaliLong(cal.timeInMillis)
        fun wdShort(dow: Int): String = when(dow){ Calendar.SATURDAY->"ش"; Calendar.SUNDAY->"ی"; Calendar.MONDAY->"د"; Calendar.TUESDAY->"س"; Calendar.WEDNESDAY->"چ"; Calendar.THURSDAY->"پ"; Calendar.FRIDAY->"ج"; else->"?" }
        fun endSuffix(r: RecurrenceRule): String = when {
            r.remaining != null -> " · ${r.remaining} بار"
            r.endMillis != null -> {
                val c = Calendar.getInstance().apply{timeInMillis=r.endMillis}
                val j = Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH)+1, c.get(Calendar.DAY_OF_MONTH))
                " · تا ${j[0]}/${j[1]}/${j[2]}"
            }
            else -> ""
        }

        fun showCustomRepeatDialog(base: Calendar, j: IntArray, onPick: (RecurrenceRule)->Unit) {
            val freqOpts = arrayOf("روزانه","هفتگی","ماهانه (روز ماه)","ماهانه (چندمین روز هفته)")
            var freqIdx = 0; var interval = 1
            val days = mutableSetOf(base.get(Calendar.DAY_OF_WEEK))
            var dom = j[2]; var nth = ((j[2]-1)/7)+1; var weekday = base.get(Calendar.DAY_OF_WEEK)

            fun showDetails() {
                val cont = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; setPadding(40,20,40,0) }
                val etInt = EditText(requireContext()).apply { hint="هر چند؟ (عدد)"; inputType=android.text.InputType.TYPE_CLASS_NUMBER; setText(interval.toString()) }
                cont.addView(etInt)
                val extra = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
                cont.addView(extra)
                fun rebuildExtra() {
                    extra.removeAllViews()
                    when(freqIdx) {
                        1 -> {
                            val labels = listOf("ش","ی","د","س","چ","پ","ج")
                            val vals = listOf(Calendar.SATURDAY,Calendar.SUNDAY,Calendar.MONDAY,Calendar.TUESDAY,Calendar.WEDNESDAY,Calendar.THURSDAY,Calendar.FRIDAY)
                            val row = LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL }
                            for (i in labels.indices) {
                                val cb = android.widget.CheckBox(requireContext()).apply { text=labels[i]; isChecked = vals[i] in days
                                    setOnCheckedChangeListener { _, b -> if(b) days.add(vals[i]) else days.remove(vals[i]) } }
                                row.addView(cb)
                            }
                            extra.addView(row)
                        }
                        2 -> {
                            val et = EditText(requireContext()).apply { hint="روز ماه (۱ تا ۳۱)"; inputType=android.text.InputType.TYPE_CLASS_NUMBER; setText(dom.toString()) }
                            et.tag = "dom"; extra.addView(et)
                        }
                        3 -> {
                            val en = EditText(requireContext()).apply { hint="چندمین (۱ تا ۴ یا ۵ برای آخرین)"; inputType=android.text.InputType.TYPE_CLASS_NUMBER; setText(nth.toString()) }
                            val ew = EditText(requireContext()).apply { hint="روز هفته (۱=یکشنبه … ۷=شنبه)"; inputType=android.text.InputType.TYPE_CLASS_NUMBER; setText(weekday.toString()) }
                            en.tag="nth"; ew.tag="wd"; extra.addView(en); extra.addView(ew)
                        }
                    }
                }
                rebuildExtra()
                MaterialAlertDialogBuilder(requireContext()).setTitle("تنظیمات ${freqOpts[freqIdx]}").setView(cont)
                    .setPositiveButton("ادامه") { _, _ ->
                        interval = etInt.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 1
                        if (freqIdx==2) extra.findViewWithTag<EditText>("dom")?.let { dom = it.text.toString().toIntOrNull()?.coerceIn(1,31) ?: dom }
                        if (freqIdx==3) {
                            extra.findViewWithTag<EditText>("nth")?.let { nth = it.text.toString().toIntOrNull()?.coerceIn(1,5) ?: nth }
                            extra.findViewWithTag<EditText>("wd")?.let { weekday = it.text.toString().toIntOrNull()?.coerceIn(1,7) ?: weekday }
                        }
                        val rule = when(freqIdx) {
                            0 -> RecurrenceRule(RepeatFreq.DAILY, interval)
                            1 -> RecurrenceRule(RepeatFreq.WEEKLY, interval, daysOfWeek=days.toSet())
                            2 -> RecurrenceRule(RepeatFreq.MONTHLY_DOM, interval, dayOfMonth=dom)
                            else -> RecurrenceRule(RepeatFreq.MONTHLY_NTH, interval, nth=nth, weekday=weekday)
                        }
                        onPick(rule)
                    }.setNegativeButton("لغو",null).show()
            }

            MaterialAlertDialogBuilder(requireContext()).setTitle("نوع تکرار سفارشی").setItems(freqOpts) { _, w -> freqIdx = w; showDetails() }.show()
        }

        dueRow.setOnClickListener {
            val base = dueCal ?: Calendar.getInstance()
            val j = Jalali.toJalali(
                base.get(Calendar.YEAR), base.get(Calendar.MONTH) + 1, base.get(Calendar.DAY_OF_MONTH),
            )
            val sheet = JalaliDatePickerSheet.newInstance(DateGrid.jdn(j[0], j[1], j[2]))
            sheet.onPick = { jdn ->
                val g = Jalali.d2g(jdn)
                dueCal = Calendar.getInstance().apply {
                    set(g[0], g[1] - 1, g[2],
                        base.get(Calendar.HOUR_OF_DAY), base.get(Calendar.MINUTE), 0)
                    set(Calendar.MILLISECOND, 0)
                }
                dueBtn.text = fmt(dueCal!!)
            }
            sheet.show(parentFragmentManager, "pick_date")
        }

        timeRow.setOnClickListener {
            val base = dueCal ?: Calendar.getInstance()
            val sheet = TimePickerSheet.newInstance(
                base.get(Calendar.HOUR_OF_DAY),
                base.get(Calendar.MINUTE),
            )
            sheet.onPick = { hh, mm ->
                val c = dueCal ?: Calendar.getInstance()
                c.set(Calendar.HOUR_OF_DAY, hh)
                c.set(Calendar.MINUTE, mm)
                c.set(Calendar.SECOND, 0)
                c.set(Calendar.MILLISECOND, 0)
                dueCal = c
                timeBtn.text = Format.fa(String.format(Locale.US, "%02d:%02d", hh, mm))
            }
            sheet.show(parentFragmentManager, "pick_time")
        }

        /**
         * Chains the branded time picker after a due date exists, then stores the chosen clock
         * time as a minutes-before offset so `remindMillis` keeps using the original formula.
         */
        fun pickCustomRemindTime() {
            val cal = dueCal
            if (cal == null) {
                val today = DateGrid.jdnOf(System.currentTimeMillis())
                val dateSheet = JalaliDatePickerSheet.newInstance(today)
                dateSheet.onPick = { jdn ->
                    val g = Jalali.d2g(jdn)
                    val now = Calendar.getInstance()
                    dueCal = Calendar.getInstance().apply {
                        set(g[0], g[1] - 1, g[2],
                            now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    dueBtn.text = fmt(dueCal!!)
                    // Same race as the preset sheet: let the date sheet finish dismissing first.
                    v.post { pickCustomRemindTime() }
                }
                dateSheet.show(parentFragmentManager, "pick_date")
                return
            }
            val timeSheet = TimePickerSheet.newInstance(
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
            )
            timeSheet.onPick = { hh, mm ->
                // The picked clock time is a reminder moment in the 24 hours before the due time.
                // If it is later in the day than the due time-of-day, it must mean the previous
                // day, otherwise the offset would come out negative.
                val dueOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                val pickedOfDay = hh * 60 + mm
                val offset = if (pickedOfDay <= dueOfDay) dueOfDay - pickedOfDay else dueOfDay - pickedOfDay + 24 * 60
                remindOffsetMin = offset
                remindBtn.text = getString(
                    R.string.remind_custom_value,
                    Format.fa(String.format(Locale.US, "%02d:%02d", hh, mm)),
                )
            }
            timeSheet.show(parentFragmentManager, "pick_time")
        }

        fun pickReminderPreset() {
            val sheet = ReminderSheet.newInstance(remindOffsetMin, hasDue = dueCal != null)
            sheet.onPick = { offset, custom ->
                if (custom) {
                    // Let the preset sheet finish dismissing before the next one opens, otherwise
                    // the two sheet transactions race and the second can be dropped.
                    v.post { pickCustomRemindTime() }
                } else {
                    remindOffsetMin = offset
                    remindBtn.text = ReminderPresets.labelFor(requireContext(), offset)
                }
            }
            sheet.show(parentFragmentManager, "pick_reminder")
        }

        // Both the row (the 56dp touch target) and the value text open the same sheet.
        remindRow.setOnClickListener { pickReminderPreset() }
        remindBtn.setOnClickListener { pickReminderPreset() }

        fun repeatLabel(r: RecurrenceRule?): String = when {
            r == null -> getString(R.string.repeat_none)
            r.freq == RepeatFreq.DAILY -> (if (r.interval==1) "هر روز" else "هر ${r.interval} روز") + endSuffix(r)
            r.freq == RepeatFreq.WEEKLY -> {
                val days = if (r.daysOfWeek.isEmpty()) "" else " (" + r.daysOfWeek.sorted().joinToString("،") { wdShort(it) } + ")"
                "هر ${if(r.interval==1) "" else "${r.interval} "}هفته$days" + endSuffix(r)
            }
            r.freq == RepeatFreq.MONTHLY_DOM -> "هر ${if(r.interval==1) "" else "${r.interval} "}ماه (روز ${r.dayOfMonth})" + endSuffix(r)
            r.freq == RepeatFreq.MONTHLY_NTH -> "هر ${if(r.interval==1) "" else "${r.interval} "}ماه (${r.nth}‌اُم ${wdShort(r.weekday)})" + endSuffix(r)
            else -> getString(R.string.repeat_none)
        }
        

        fun askRepeatEnd(onDone: (Long?, Int?)->Unit) {
            val opts = arrayOf("بدون پایان","تا تاریخ شمسی","تعداد دفعات")
            MaterialAlertDialogBuilder(requireContext()).setTitle("پایان تکرار").setItems(opts) { _, w ->
                when (w) {
                    1 -> {
                        // Repeat end date uses the same Jalali grid as the due date: no typed fields.
                        val base = dueCal ?: Calendar.getInstance()
                        val j = Jalali.toJalali(base.get(Calendar.YEAR), base.get(Calendar.MONTH)+1, base.get(Calendar.DAY_OF_MONTH))
                        val sheet = JalaliDatePickerSheet.newInstance(DateGrid.jdn(j[0], j[1], j[2]))
                        sheet.onPick = { jdn ->
                            val g = Jalali.d2g(jdn)
                            val end = Calendar.getInstance().apply {
                                set(g[0], g[1]-1, g[2], 23, 59, 59); set(Calendar.MILLISECOND, 999)
                            }.timeInMillis
                            onDone(end, null)
                        }
                        v.post { sheet.show(parentFragmentManager, "pick_repeat_end") }
                    }
                    2 -> {
                        val en = EditText(requireContext()).apply { hint="تعداد"; inputType=android.text.InputType.TYPE_CLASS_NUMBER }
                        MaterialAlertDialogBuilder(requireContext()).setTitle("تعداد دفعات").setView(en)
                            .setPositiveButton("تأیید") { _, _ -> onDone(null, en.text.toString().toIntOrNull()?.coerceAtLeast(1)) }
                            .setNegativeButton("لغو",null).show()
                    }
                    else -> onDone(null, null)
                }
            }.show()
        }

        fun askRepeatModeAndEnd(baseRule: RecurrenceRule) {
            val modes = arrayOf("بر اساس سررسید","بر اساس زمان انجام")
            MaterialAlertDialogBuilder(requireContext()).setTitle("مبنای تکرار").setItems(modes) { _, mi ->
                val withMode = baseRule.copy(mode = if (mi==1) RepeatMode.COMPLETED else RepeatMode.DUE)
                askRepeatEnd { end, rem ->
                    repeatRule = withMode.copy(endMillis = end, remaining = rem)
                    repeatBtn.text = repeatLabel(repeatRule)
                }
            }.show()
        }

        fun pickRepeat() {
            val opts = listOf("بدون تکرار","هر روز","هر هفته","هر ماه (همین روز)","هر ماه (همین weekday)","سفارشی…")
            MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.repeat).setItems(opts.toTypedArray()) { _, which ->
                val base = dueCal ?: Calendar.getInstance()
                val j = Jalali.toJalali(base.get(Calendar.YEAR), base.get(Calendar.MONTH)+1, base.get(Calendar.DAY_OF_MONTH))
                when(which) {
                    0 -> { repeatRule = null; repeatBtn.text = repeatLabel(null) }
                    1 -> askRepeatModeAndEnd(RecurrenceRule(RepeatFreq.DAILY,1))
                    2 -> askRepeatModeAndEnd(RecurrenceRule(RepeatFreq.WEEKLY,1, daysOfWeek=setOf(base.get(Calendar.DAY_OF_WEEK))))
                    3 -> askRepeatModeAndEnd(RecurrenceRule(RepeatFreq.MONTHLY_DOM,1, dayOfMonth=j[2]))
                    4 -> {
                        val nth = ((j[2]-1)/7)+1
                        askRepeatModeAndEnd(RecurrenceRule(RepeatFreq.MONTHLY_NTH,1, nth=nth.coerceAtMost(4), weekday=base.get(Calendar.DAY_OF_WEEK)))
                    }
                    5 -> showCustomRepeatDialog(base, j) { r -> askRepeatModeAndEnd(r) }
                }
            }.show()
        }

        // Both the row (the 56dp touch target) and the value text open the repeat menu.
        repeatRow.setOnClickListener { pickRepeat() }
        repeatBtn.setOnClickListener { pickRepeat() }

        existing?.let {
            title.setText(it.title)
            notes.setText(it.notes)
            prioSpin.setSelection(it.priority.ordinal)
            projectIn.setText(it.project, false)
            tagsIn.setText(it.tags.joinToString("|"))
            pinSwitch.isChecked = it.pinned
            repeatRule = it.recurrence()
            repeatBtn.text = repeatLabel(repeatRule)
            it.dueMillis?.let { ms ->
                dueCal = Calendar.getInstance().apply { timeInMillis = ms }
                dueBtn.text = fmt(dueCal!!)
            }
            if (it.remindMillis != null) {
                val due = it.dueMillis
                if (due != null) {
                    val diff = (due - it.remindMillis) / 60000
                    remindOffsetMin = diff.toInt()
                    remindBtn.text = ReminderPresets.labelFor(requireContext(), remindOffsetMin)
                } else {
                    // Persisted as "N minutes from creation" — keep it, show it as custom.
                    remindBtn.text = getString(R.string.reminder_active)
                }
            }
        }

        save.setOnClickListener {
            val t = title.text.toString().trim()
            if (t.isEmpty()) return@setOnClickListener
            val prio = Priority.entries.toTypedArray()[prioSpin.selectedItemPosition]
            val cal = dueCal
            val offset = remindOffsetMin
            val remindAt = if (offset != null) {
                if (cal != null) cal.timeInMillis - offset * 60000L
                // No due date: "remind me in N minutes from now" instead of silently dropping the reminder.
                else System.currentTimeMillis() + offset * 60000L
            } else null
            val task = (existing ?: Task(title = ""))
                .copy(
                    title = t,
                    notes = notes.text.toString(),
                    dueMillis = cal?.timeInMillis,
                    hasTime = cal != null && timeBtn.text.toString().contains(":"),
                    priority = prio,
                    project = projectIn.text.toString().ifBlank { "Inbox" },
                    tags = tagsIn.text.toString().split("|").map { it.trim() }.filter { it.isNotEmpty() },
                    remindMillis = remindAt,
                    pinned = pinSwitch.isChecked,
                    repeatRule = repeatRule?.encode(),
                )
            val saved = if (existing == null) task.copy(id = db.insertTask(task)) else task.also { db.updateTask(it) }
            if (saved.remindMillis != null) {
                val outcome = ReminderScheduler.schedule(requireContext(), saved)
                val msg = when (outcome) {
                    ir.alirezaoudi.yadkar.reminder.ReminderLogic.ScheduleOutcome.PAST -> R.string.remind_past_hint
                    ir.alirezaoudi.yadkar.reminder.ReminderLogic.ScheduleOutcome.INEXACT -> R.string.remind_inexact_hint
                    else -> 0
                }
                if (msg != 0) android.widget.Toast.makeText(requireContext(), msg, android.widget.Toast.LENGTH_LONG).show()
                if (cal == null) android.widget.Toast.makeText(requireContext(), R.string.remind_no_due_hint, android.widget.Toast.LENGTH_LONG).show()
            } else ReminderScheduler.cancel(requireContext(), saved.id)
            SyncEngine.pushAsync(requireContext())
            (activity as? Parent)?.onSaved()
            dismiss()
        }

        delete.setOnClickListener {
            if (editingId > 0) {
                MaterialAlertDialogBuilder(requireContext())
                    .setMessage(getString(R.string.delete_confirm))
                    .setPositiveButton("حذف") { _, _ ->
                        db.softDeleteTask(editingId)
                        ReminderScheduler.cancel(requireContext(), editingId)
                        SyncEngine.pushAsync(requireContext())
                        (activity as? Parent)?.onSaved()
                        dismiss()
                    }
                    .setNegativeButton("لغو", null).show()
            } else dismiss()
        }
    }
}
