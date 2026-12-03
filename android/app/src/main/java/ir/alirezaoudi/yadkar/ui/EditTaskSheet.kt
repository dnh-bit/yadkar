package ir.alirezaoudi.yadkar.ui

import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.app.DatePickerDialog
import android.app.TimePickerDialog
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
        val projectIn = v.findViewById<AutoCompleteTextView>(R.id.inputProject)
        val tagsIn = v.findViewById<EditText>(R.id.inputTags)
        val repeatBtn = v.findViewById<TextView>(R.id.btnRepeat)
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

        fun fmt(cal: Calendar): String {
            val j = Jalali.toJalali(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
            return Format.jalaliLong(cal.timeInMillis)
        }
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
            // Persian date picker: simple 3-part dialog on Jalali values
            val j = Jalali.toJalali(base.get(Calendar.YEAR), base.get(Calendar.MONTH) + 1, base.get(Calendar.DAY_OF_MONTH))
            val years = (j[0]-4..j[0]+4).toList()
            val input = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                val etYear = EditText(requireContext()).apply { hint = "سال (مثلاً ${Format.fa(j[0].toString())})"; setText(j[0].toString()) }
                val etMonth = EditText(requireContext()).apply { hint = "ماه (۱ تا ۱۲)"; setText(j[1].toString()) }
                val etDay = EditText(requireContext()).apply { hint = "روز"; setText(j[2].toString()) }
                addView(etYear); addView(etMonth); addView(etDay)
                tag = listOf(etYear, etMonth, etDay)
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("انتخاب تاریخ شمسی")
                .setView(input)
                .setPositiveButton("تأیید") { _, _ ->
                    val (ey, em, ed) = input.tag as List<EditText>
                    val y = ey.text.toString().toIntOrNull() ?: j[0]
                    val m = em.text.toString().toIntOrNull()?.coerceIn(1, 12) ?: j[1]
                    val d = ed.text.toString().toIntOrNull() ?: j[2]
                    if (m in 1..12 && d in 1..Jalali.monthLength(y, m)) {
                        val g = Jalali.toGregorian(y, m, d)
                        dueCal = Calendar.getInstance().apply {
                            set(g[0], g[1]-1, g[2],
                                base.get(Calendar.HOUR_OF_DAY), base.get(Calendar.MINUTE), 0)
                        }
                        dueBtn.text = fmt(dueCal!!)
                    }
                }
                .setNegativeButton("لغو", null)
                .show()
        }

        timeRow.setOnClickListener {
            val base = dueCal ?: Calendar.getInstance()
            TimePickerDialog(requireContext(), { _, hh, mm ->
                val c = dueCal ?: Calendar.getInstance()
                c.set(Calendar.HOUR_OF_DAY, hh); c.set(Calendar.MINUTE, mm)
                dueCal = c
                timeBtn.text = Format.fa(String.format(Locale.US, "%02d:%02d", hh, mm))
            }, base.get(Calendar.HOUR_OF_DAY), base.get(Calendar.MINUTE), true).show()
        }

        remindBtn.setOnClickListener {
            val opts = listOf("۱۰ دقیقه قبل", "۱ ساعت قبل", "۱ روز قبل", "بدون یادآوری")
            val mins = listOf(10, 60, 60*24, null)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("یادآوری")
                .setItems(opts.toTypedArray()) { _, which ->
                    remindOffsetMin = mins[which]
                    remindBtn.text = opts[which]
                }.show()
        }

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
                        val base = dueCal ?: Calendar.getInstance()
                        val j = Jalali.toJalali(base.get(Calendar.YEAR), base.get(Calendar.MONTH)+1, base.get(Calendar.DAY_OF_MONTH))
                        val cont = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
                        val ey = EditText(requireContext()).apply { hint="سال"; setText(j[0].toString()) }
                        val em = EditText(requireContext()).apply { hint="ماه"; setText(j[1].toString()) }
                        val ed = EditText(requireContext()).apply { hint="روز"; setText(j[2].toString()) }
                        cont.addView(ey); cont.addView(em); cont.addView(ed)
                        MaterialAlertDialogBuilder(requireContext()).setTitle("تاریخ پایان (شمسی)").setView(cont)
                            .setPositiveButton("تأیید") { _, _ ->
                                val y=ey.text.toString().toIntOrNull()?:j[0]; val m=em.text.toString().toIntOrNull()?:j[1]; val d=ed.text.toString().toIntOrNull()?:j[2]
                                val g=Jalali.toGregorian(y,m.coerceIn(1,12),d.coerceIn(1, Jalali.monthLength(y,m.coerceIn(1,12))))
                                val end=Calendar.getInstance().apply{ set(g[0],g[1]-1,g[2],23,59,59); set(Calendar.MILLISECOND,999)}.timeInMillis
                                onDone(end, null)
                            }.setNegativeButton("لغو",null).show()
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

        repeatBtn.setOnClickListener {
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
            if (it.remindMillis != null && it.dueMillis != null) {
                val diff = (it.dueMillis - it.remindMillis) / 60000
                remindOffsetMin = diff.toInt()
                remindBtn.text = when (diff) {
                    10L -> "۱۰ دقیقه قبل"
                    60L -> "۱ ساعت قبل"
                    60*24L -> "۱ روز قبل"
                    else -> "یادآوری فعال"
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
                        (activity as? Parent)?.onSaved()
                        dismiss()
                    }
                    .setNegativeButton("لغو", null).show()
            } else dismiss()
        }
    }
}
