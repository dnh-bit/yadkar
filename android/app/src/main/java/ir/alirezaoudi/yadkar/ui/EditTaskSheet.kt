package ir.alirezaoudi.yadkar.ui

import android.app.AlertDialog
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
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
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
        val dueBtn = v.findViewById<TextView>(R.id.btnDueDate)
        val timeBtn = v.findViewById<TextView>(R.id.btnDueTime)
        val prioSpin = v.findViewById<Spinner>(R.id.spinPriority)
        val remindBtn = v.findViewById<TextView>(R.id.btnReminder)
        val projectIn = v.findViewById<AutoCompleteTextView>(R.id.inputProject)
        val tagsIn = v.findViewById<EditText>(R.id.inputTags)
        val repeatBtn = v.findViewById<TextView>(R.id.btnRepeat)
        val pinSwitch = v.findViewById<SwitchMaterial>(R.id.switchPin)
        val save = v.findViewById<TextView>(R.id.btnSave)
        val delete = v.findViewById<ImageButton>(R.id.btnDelete)

        val priorities = listOf("بدون اولویت", "کم", "متوسط", "زیاد", "فوری")
        prioSpin.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, priorities)

        val projects = (db.allProjects() + listOf("Inbox", "کار", "شخصی", "مطالعه")).distinct()
        projectIn.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, projects))

        fun fmt(cal: Calendar): String {
            val j = Jalali.toJalali(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
            return "${Jalali.MONTHS_FA[j[1]-1]} ${j[2]}، ${j[0]}"
        }

        dueBtn.setOnClickListener {
            val base = dueCal ?: Calendar.getInstance()
            // Persian date picker: simple 3-part dialog on Jalali values
            val j = Jalali.toJalali(base.get(Calendar.YEAR), base.get(Calendar.MONTH) + 1, base.get(Calendar.DAY_OF_MONTH))
            val years = (j[0]-4..j[0]+4).toList()
            val input = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                val etYear = EditText(requireContext()).apply { hint = "سال (مثلاً ${j[0]})"; setText(j[0].toString()) }
                val etMonth = EditText(requireContext()).apply { hint = "ماه ۱-۱۲"; setText(j[1].toString()) }
                val etDay = EditText(requireContext()).apply { hint = "روز"; setText(j[2].toString()) }
                addView(etYear); addView(etMonth); addView(etDay)
                tag = listOf(etYear, etMonth, etDay)
            }
            AlertDialog.Builder(requireContext())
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

        timeBtn.setOnClickListener {
            val base = dueCal ?: Calendar.getInstance()
            TimePickerDialog(requireContext(), { _, hh, mm ->
                val c = dueCal ?: Calendar.getInstance()
                c.set(Calendar.HOUR_OF_DAY, hh); c.set(Calendar.MINUTE, mm)
                dueCal = c
                timeBtn.text = String.format(Locale.US, "%02d:%02d", hh, mm)
            }, base.get(Calendar.HOUR_OF_DAY), base.get(Calendar.MINUTE), true).show()
        }

        remindBtn.setOnClickListener {
            val opts = listOf("۱۰ دقیقه قبل", "۱ ساعت قبل", "۱ روز قبل", "بدون یادآوری")
            val mins = listOf(10, 60, 60*24, null)
            AlertDialog.Builder(requireContext())
                .setTitle("یادآوری")
                .setItems(opts.toTypedArray()) { _, which ->
                    remindOffsetMin = mins[which]
                    remindBtn.text = opts[which]
                }.show()
        }

        fun repeatLabel(r: RecurrenceRule?): String = when {
            r == null -> getString(R.string.repeat_none)
            r.freq == RepeatFreq.DAILY -> if (r.interval==1) "هر روز" else "هر ${r.interval} روز"
            r.freq == RepeatFreq.WEEKLY -> "هر ${if(r.interval==1) "" else "${r.interval} "}هفته"
            r.freq == RepeatFreq.MONTHLY_DOM -> "هر ${if(r.interval==1) "" else "${r.interval} "}ماه (روز ${r.dayOfMonth})"
            r.freq == RepeatFreq.MONTHLY_NTH -> "هر ${if(r.interval==1) "" else "${r.interval} "}ماه (Nth)"
            else -> getString(R.string.repeat_none)
        }

        repeatBtn.setOnClickListener {
            val opts = listOf("بدون تکرار","هر روز","هر هفته","هر ماه (همین روز)","هر ماه (همین weekday)")
            AlertDialog.Builder(requireContext()).setTitle(R.string.repeat).setItems(opts.toTypedArray()) { _, which ->
                val base = dueCal ?: Calendar.getInstance()
                val j = Jalali.toJalali(base.get(Calendar.YEAR), base.get(Calendar.MONTH)+1, base.get(Calendar.DAY_OF_MONTH))
                repeatRule = when(which) {
                    1 -> RecurrenceRule(RepeatFreq.DAILY,1)
                    2 -> RecurrenceRule(RepeatFreq.WEEKLY,1, daysOfWeek=setOf(base.get(Calendar.DAY_OF_WEEK)))
                    3 -> RecurrenceRule(RepeatFreq.MONTHLY_DOM,1, dayOfMonth=j[2])
                    4 -> {
                        val nth = ((j[2]-1)/7)+1
                        RecurrenceRule(RepeatFreq.MONTHLY_NTH,1, nth=nth.coerceAtMost(4), weekday=base.get(Calendar.DAY_OF_WEEK))
                    }
                    else -> null
                }
                if (repeatRule != null) {
                    // ask mode
                    val modes = arrayOf("بر اساس سررسید","بر اساس زمان انجام")
                    AlertDialog.Builder(requireContext()).setTitle("مبنای تکرار").setItems(modes) { _, mi ->
                        repeatRule = repeatRule?.copy(mode = if (mi==1) RepeatMode.COMPLETED else RepeatMode.DUE)
                        repeatBtn.text = repeatLabel(repeatRule)
                    }.show()
                } else {
                    repeatBtn.text = repeatLabel(null)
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
            val remindAt = if (cal != null && remindOffsetMin != null) cal.timeInMillis - remindOffsetMin!! * 60000L else null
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
            if (saved.remindMillis != null) ReminderScheduler.schedule(requireContext(), saved)
            else ReminderScheduler.cancel(requireContext(), saved.id)
            (activity as? Parent)?.onSaved()
            dismiss()
        }

        delete.setOnClickListener {
            if (editingId > 0) {
                AlertDialog.Builder(requireContext())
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
