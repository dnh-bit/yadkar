package ir.alirezaoudi.yadkar.ui

import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.os.Bundle
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.Gravity
import android.view.Menu
import android.view.ViewGroup.LayoutParams
import android.view.View
import android.view.ViewGroup
import android.util.TypedValue
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.PopupMenu
import androidx.core.content.ContextCompat
import com.google.android.material.R.attr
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
import ir.alirezaoudi.yadkar.data.Subtask
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.data.Duplicate
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler
import java.util.Calendar
import java.util.Locale

class EditTaskSheet : BottomSheetDialogFragment() {
    interface Parent { fun onSaved() }

    /**
     * Reports an undoable deletion so the screen that owns the list can offer «بازگردانی». The sheet
     * is already gone by then, so a Snackbar anchored here would vanish with it.
     */
    interface UndoHost { fun onTaskDeleted(task: Task) }

    private lateinit var db: Db
    private var editingId: Long = 0
    private var dueCal: Calendar? = null
    private var remindOffsetMin: Int? = null
    private var reminderEdited = false
    private var repeatRule: RecurrenceRule? = null
    private var pendingSubtasks: MutableList<Subtask> = mutableListOf()

    companion object {
        fun newInstance(taskId: Long) = EditTaskSheet().apply { arguments = Bundle().apply { putLong("id", taskId) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        editingId = arguments?.getLong("id") ?: 0L
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("subtask_ids", ArrayList(pendingSubtasks.map { it.id }))
        outState.putStringArrayList("subtask_titles", ArrayList(pendingSubtasks.map { it.title }))
        outState.putBooleanArray("subtask_done", pendingSubtasks.map { it.done }.toBooleanArray())
        outState.putIntArray("subtask_orders", pendingSubtasks.map { it.sortOrder }.toIntArray())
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
        val more = v.findViewById<ImageButton>(R.id.btnMore)
        val checklistRows = v.findViewById<LinearLayout>(R.id.checklistRows)
        val subtaskInput = v.findViewById<EditText>(R.id.inputSubtask)
        val addSubtask = v.findViewById<MaterialButton>(R.id.btnAddSubtask)

        sheetTitle.text = getString(if (editingId > 0) R.string.sheet_edit_title else R.string.add_task)
        delete.visibility = if (editingId > 0) View.VISIBLE else View.GONE
        more.visibility = if (editingId > 0) View.VISIBLE else View.GONE

        val restoredIds = saved?.getStringArrayList("subtask_ids")
        val restoredTitles = saved?.getStringArrayList("subtask_titles")
        val restoredDone = saved?.getBooleanArray("subtask_done")
        val restoredOrders = saved?.getIntArray("subtask_orders")
        pendingSubtasks = if (restoredIds != null && restoredTitles != null && restoredDone != null && restoredOrders != null) {
            restoredIds.indices.mapNotNull { index ->
                if (index >= restoredTitles.size || index >= restoredDone.size || index >= restoredOrders.size) null
                else Subtask(restoredIds[index], restoredTitles[index], restoredDone[index], restoredOrders[index])
            }.toMutableList()
        } else {
            existing?.subtasks.orEmpty().sortedBy { it.sortOrder }.toMutableList()
        }

        fun renderChecklist() {
            checklistRows.removeAllViews()
            pendingSubtasks.forEach { subtask ->
                val row = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = resources.getDimensionPixelSize(R.dimen.touch_target)
                    setPadding(
                        resources.getDimensionPixelSize(R.dimen.space_2), 0,
                        resources.getDimensionPixelSize(R.dimen.space_1), 0,
                    )
                    setBackgroundResource(R.drawable.bg_row_field)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                }
                val rowParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = resources.getDimensionPixelSize(R.dimen.space_2)
                }
                val check = android.widget.CheckBox(requireContext()).apply {
                    layoutParams = LinearLayout.LayoutParams(resources.getDimensionPixelSize(R.dimen.touch_target), resources.getDimensionPixelSize(R.dimen.touch_target))
                    buttonDrawable = ContextCompat.getDrawable(requireContext(), R.drawable.chk_circle)
                    contentDescription = subtask.title
                    isChecked = subtask.done
                    setOnCheckedChangeListener { _, checked ->
                        pendingSubtasks = pendingSubtasks.map { item ->
                            if (item.id == subtask.id) item.copy(done = checked) else item
                        }.toMutableList()
                        renderChecklist()
                    }
                }
                val label = TextView(requireContext()).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = resources.getDimensionPixelSize(R.dimen.space_1)
                        marginEnd = resources.getDimensionPixelSize(R.dimen.space_1)
                    }
                    setTextAppearance(R.style.TextAppearance_Yadkar_Body)
                    text = subtask.title
                    setTextColor(context.themeColor(if (subtask.done) attr.colorOnSurfaceVariant else attr.colorOnSurface))
                    if (subtask.done) {
                        paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                        alpha = 0.65f
                    }
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                }
                val remove = ImageButton(requireContext()).apply {
                    layoutParams = LinearLayout.LayoutParams(resources.getDimensionPixelSize(R.dimen.touch_target), resources.getDimensionPixelSize(R.dimen.touch_target))
                    val selectable = TypedValue()
                    requireContext().theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, selectable, true)
                    setBackgroundResource(selectable.resourceId)
                    setImageResource(R.drawable.ic_delete)
                    imageTintList = android.content.res.ColorStateList.valueOf(context.themeColor(attr.colorError))
                    contentDescription = getString(R.string.delete_subtask)
                    setOnClickListener {
                        pendingSubtasks = pendingSubtasks.filterNot { it.id == subtask.id }.toMutableList()
                        renderChecklist()
                    }
                }
                row.addView(check)
                row.addView(label)
                row.addView(remove)
                checklistRows.addView(row, rowParams)
            }
        }

        fun addPendingSubtask() {
            val text = subtaskInput.text.toString().trim()
            if (text.isEmpty()) return
            pendingSubtasks.add(Subtask(title = text, sortOrder = pendingSubtasks.size))
            subtaskInput.text = null
            renderChecklist()
        }
        addSubtask.setOnClickListener { addPendingSubtask() }
        subtaskInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                addPendingSubtask()
                true
            } else false
        }
        renderChecklist()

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

        fun numericField(label: String, value: Int) = EditText(requireContext()).apply {
            hint = Format.fa(label)
            keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩")
            setRawInputType(android.text.InputType.TYPE_CLASS_NUMBER)
            setText(Format.fa(value))
        }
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
                val etInt = numericField("هر چند؟ (عدد)", interval)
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
                            val et = numericField("روز ماه (۱ تا ۳۱)", dom)
                            et.tag = "dom"; extra.addView(et)
                        }
                        3 -> {
                            val en = numericField("چندمین (۱ تا ۴ یا ۵ برای آخرین)", nth)
                            val ew = numericField("روز هفته (۱=یکشنبه … ۷=شنبه)", weekday)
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
                reminderEdited = true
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
                    reminderEdited = true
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
        }.let { Format.fa(it) }
        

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

        fun buildFormTask(): Task? {
            val taskTitle = title.text.toString().trim()
            if (taskTitle.isEmpty()) return null
            val prio = Priority.entries.toTypedArray()[prioSpin.selectedItemPosition]
            val cal = dueCal
            val offset = remindOffsetMin
            // Title-only edits must preserve absolute reminders, including snooze seconds.
            val remindAt = if (!reminderEdited && existing != null && existing.dueMillis == cal?.timeInMillis) {
                existing.remindMillis
            } else if (offset != null) {
                if (cal != null) cal.timeInMillis - offset * 60000L
                else System.currentTimeMillis() + offset * 60000L
            } else null
            return (existing ?: Task(title = "")).copy(
                title = taskTitle,
                notes = notes.text.toString(),
                dueMillis = cal?.timeInMillis,
                hasTime = cal != null && timeBtn.text.toString().contains(":"),
                priority = prio,
                project = projectIn.text.toString().ifBlank { "Inbox" },
                tags = tagsIn.text.toString().split("|", "،").map { it.trim() }.filter { it.isNotEmpty() },
                remindMillis = remindAt,
                pinned = pinSwitch.isChecked,
                repeatRule = repeatRule?.encode(),
                subtasks = pendingSubtasks.mapIndexed { index, item -> item.copy(sortOrder = index) },
            )
        }

        more.setOnClickListener { anchor ->
            PopupMenu(requireContext(), anchor, Gravity.END).apply {
                menu.add(Menu.NONE, Menu.FIRST, Menu.NONE, R.string.duplicate_task)
                setOnMenuItemClickListener {
                    val source = buildFormTask() ?: return@setOnMenuItemClickListener true
                    val copy = Duplicate.task(source)
                    val copyId = db.insertTask(copy)
                    SyncEngine.pushAsync(requireContext())
                    (activity as? Parent)?.onSaved()
                    android.widget.Toast.makeText(requireContext(), R.string.duplicate_created, android.widget.Toast.LENGTH_SHORT).show()
                    if (copyId > 0) dismiss()
                    true
                }
                show()
            }
        }

        save.setOnClickListener {
            val task = buildFormTask() ?: return@setOnClickListener
            val saved = if (existing == null) task.copy(id = db.insertTask(task)) else task.also { db.updateTask(it) }
            val cal = dueCal
            if (saved.remindMillis != null) {
                val outcome = ReminderScheduler.schedule(requireContext(), saved)
                val msg = when (outcome) {
                    ir.alirezaoudi.yadkar.reminder.ReminderLogic.ScheduleOutcome.PAST -> R.string.remind_past_hint
                    ir.alirezaoudi.yadkar.reminder.ReminderLogic.ScheduleOutcome.INEXACT -> R.string.remind_inexact_hint
                    else -> 0
                }
                if (msg != 0) android.widget.Toast.makeText(requireContext(), msg, android.widget.Toast.LENGTH_LONG).show()
                if (cal == null) android.widget.Toast.makeText(requireContext(), R.string.remind_no_due_hint, android.widget.Toast.LENGTH_LONG).show()
            } else {
                ReminderScheduler.cancel(requireContext(), saved.id)
                ReminderScheduler.cancelNotification(requireContext(), saved.id)
            }
            SyncEngine.pushAsync(requireContext())
            (activity as? Parent)?.onSaved()
            dismiss()
        }

        delete.setOnClickListener {
            if (editingId > 0) {
                MaterialAlertDialogBuilder(requireContext())
                    .setMessage(getString(R.string.delete_confirm))
                    .setPositiveButton("حذف") { _, _ ->
                        val removed = db.getTask(editingId)
                        db.softDeleteTask(editingId)
                        // Both halves of the reminder: the alarm and anything already shown.
                        // A notification left on the shade would still offer «انجام شد» for a
                        // task the user just deleted.
                        ReminderScheduler.cancel(requireContext(), editingId)
                        ReminderScheduler.cancelNotification(requireContext(), editingId)
                        SyncEngine.pushAsync(requireContext())
                        (activity as? Parent)?.onSaved()
                        if (removed != null) (activity as? UndoHost)?.onTaskDeleted(removed)
                        dismiss()
                    }
                    .setNegativeButton("لغو", null).show()
            } else dismiss()
        }
    }
}
