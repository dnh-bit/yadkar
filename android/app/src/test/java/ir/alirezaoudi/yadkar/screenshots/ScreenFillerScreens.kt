package ir.alirezaoudi.yadkar.screenshots

import android.content.res.ColorStateList
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Jalali
import ir.alirezaoudi.yadkar.data.Stats
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.data.Subtask
import ir.alirezaoudi.yadkar.ui.BarChartView
import ir.alirezaoudi.yadkar.ui.DateGrid
import ir.alirezaoudi.yadkar.ui.Format
import ir.alirezaoudi.yadkar.ui.HeatmapView
import ir.alirezaoudi.yadkar.ui.ReminderPresets
import ir.alirezaoudi.yadkar.ui.TaskCardAdapter
import java.util.Calendar
import java.util.Locale

/**
 * Calendar, stats, settings, reminder-health and edit-sheet screens.
 *
 * Every one of these lives in an Activity/Fragment bound to [ir.alirezaoudi.yadkar.data.Db] or to
 * system services (`NotificationManagerCompat`, `PowerManager`, `Settings`), so none of them can
 * be constructed under LayoutLib. The layouts themselves are the production ones; the code below
 * mirrors the binding code of `CalendarFragment`, `StatsFragment`, `SettingsActivity`,
 * `ReminderHealthActivity` and `EditTaskSheet` view-for-view.
 */
object ScreenFillerScreens {

    private val noop = object : TaskCardAdapter.Listener {
        override fun onOpen(task: Task) = Unit
        override fun onToggle(task: Task, done: Boolean, source: View) = Unit
        override fun onSelect(task: Task) = Unit
    }

    // ------------------------------------------------------------------ calendar

    /**
     * Jalali month grid + agenda, mirroring `CalendarFragment.buildGrid/renderAgenda`.
     * [selectedDay] and today are marked, and any day that owns a task gets the dot.
     */
    fun calendar(
        root: View,
        tasks: List<Task>,
        selectedDay: Int = 0,
        now: Long = System.currentTimeMillis(),
    ): View {
        val ctx = root.context
        val today = jalaliOf(now)
        val jy = today[0]
        val jm = today[1]
        val firstJdn = Jalali.j2d(jy, jm, 1)
        val todayJdn = Jalali.j2d(today[0], today[1], today[2])
        val selectedJdn = if (selectedDay > 0) Jalali.j2d(jy, jm, selectedDay) else todayJdn

        root.findViewById<TextView>(R.id.monthLabel).text = Format.jalaliMonthTitle(jy, jm)

        val counts = tasks.filter { it.dueMillis != null }
            .groupingBy { Stats.dayKey(it.dueMillis!!) }
            .eachCount()

        val weekHeader = root.findViewById<LinearLayout>(R.id.weekHeader)
        weekHeader.removeAllViews()
        // Mirror CalendarFragment: the harness must render RTL even if the host config drifts.
        weekHeader.layoutDirection = View.LAYOUT_DIRECTION_RTL
        Format.display.week.order(Jalali.WEEKDAYS_FA.toList()).forEach { name ->
            weekHeader.addView(
                TextView(ctx).apply {
                    text = name.replace("\u200c", "")
                    textSize = 11f
                    gravity = Gravity.CENTER
                    setTextColor(ContextCompat.getColor(ctx, R.color.md_on_surface_variant))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                },
            )
        }

        val grid = root.findViewById<GridLayout>(R.id.grid)
        grid.removeAllViews()
        // Mirrors CalendarFragment.buildGrid(): LTR grid, explicit physical columns, Saturday on
        // the right. LayoutLib mirrors GridLayout columns unreliably, so nothing is left implicit.
        grid.layoutDirection = View.LAYOUT_DIRECTION_LTR
        val leading = Format.display.week.leading(weekdayIndex(firstJdn))

        for (day in 1..Jalali.monthLength(jy, jm)) {
            val jdn = firstJdn + (day - 1)
            val cell = LayoutInflater.from(ctx).inflate(R.layout.item_day, grid, false)
            val number = cell.findViewById<TextView>(R.id.dayNumber)
            val dot = cell.findViewById<View>(R.id.dayDot)
            val key = gregorianKey(jdn)

            val slot = leading + day - 1
            cell.layoutParams = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(ctx, 46)
                rowSpec = GridLayout.spec(slot / 7, 1f)
                columnSpec = GridLayout.spec(6 - (slot % 7), 1f)
                setMargins(dp(ctx, 1), dp(ctx, 1), dp(ctx, 1), dp(ctx, 1))
            }

            number.text = Format.fa(day)
            dot.visibility = if ((counts[key] ?: 0) > 0) View.VISIBLE else View.GONE

            when {
                jdn == selectedJdn -> {
                    number.setBackgroundResource(R.drawable.bg_day_selected)
                    number.setTextColor(ContextCompat.getColor(ctx, R.color.md_on_primary))
                    dot.backgroundTintList = ColorStateList.valueOf(
                        ContextCompat.getColor(ctx, R.color.md_primary),
                    )
                }
                jdn == todayJdn -> {
                    number.setBackgroundResource(R.drawable.bg_day_today)
                    number.setTextColor(ContextCompat.getColor(ctx, R.color.md_primary))
                    dot.backgroundTintList = ColorStateList.valueOf(
                        ContextCompat.getColor(ctx, R.color.md_primary),
                    )
                }
                else -> {
                    number.setBackgroundResource(0)
                    number.setTextColor(ContextCompat.getColor(ctx, R.color.md_on_surface))
                    dot.backgroundTintList = ColorStateList.valueOf(
                        ContextCompat.getColor(ctx, R.color.md_primary),
                    )
                }
            }
            grid.addView(cell)
        }

        // Agenda for the selected day
        val key = gregorianKey(selectedJdn)
        val dayTasks = tasks
            .filter { it.dueMillis != null && Stats.dayKey(it.dueMillis!!) == key }
            .sortedWith(
                compareBy<Task> { it.done }
                    .thenBy { t -> t.dueMillis ?: Long.MAX_VALUE }
                    .thenByDescending { it.priority.rank },
            )

        val adapter = TaskCardAdapter(noop)
        adapter.submit(dayTasks)
        val list: RecyclerView = root.findViewById(R.id.agendaList)
        list.layoutManager = LinearLayoutManager(ctx)
        list.adapter = adapter

        val agendaEmpty = root.findViewById<View>(R.id.agendaEmpty)
        agendaEmpty.visibility = if (dayTasks.isEmpty()) View.VISIBLE else View.GONE

        val label = Format.jalaliLong(midday(selectedJdn))
        root.findViewById<TextView>(R.id.agendaLabel).text =
            if (dayTasks.isEmpty()) {
                label
            } else {
                Format.fa("$label · ${dayTasks.size} ${ctx.getString(R.string.cal_task_unit)}")
            }
        return root
    }

    // --------------------------------------------------------------------- stats

    /** Mirrors `StatsFragment.reload` on sample data. */
    fun stats(root: View, tasks: List<Task>, now: Long = System.currentTimeMillis()): View {
        val ctx = root.context
        val s = Stats.summary(tasks, now)

        val empty = s.total == 0
        fun count(value: Int): String = if (empty) "—" else Format.fa(value)

        root.findViewById<TextView>(R.id.statPct).text =
            if (empty) "—" else Format.fa("${s.completionRate}٪")
        root.findViewById<TextView>(R.id.statAll).text = count(s.total)
        root.findViewById<TextView>(R.id.statDone).text = count(s.done)
        root.findViewById<TextView>(R.id.statOverdue).text = count(s.overdue)
        root.findViewById<TextView>(R.id.statToday).text = count(s.today)
        root.findViewById<TextView>(R.id.statStreak).text =
            if (empty) "—" else Format.fa("${s.currentStreak} ${ctx.getString(R.string.stats_day_unit)}")
        root.findViewById<TextView>(R.id.statsSubtitle).text =
            Format.fa(ctx.getString(R.string.stats_subtitle, s.total, s.bestStreak))
        root.findViewById<View>(R.id.statsEmpty).visibility =
            if (empty) View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.weeklyCard).visibility =
            if (empty) View.GONE else View.VISIBLE
        root.findViewById<View>(R.id.heatmapCard).visibility =
            if (empty) View.GONE else View.VISIBLE

        val weekly = Stats.weeklyBars(tasks, weeks = 7, nowMillis = now)
        root.findViewById<BarChartView>(R.id.weeklyBars).submit(
            weekly.map { weekLabel(it.key) },
            weekly.map { it.count },
        )
        root.findViewById<HeatmapView>(R.id.heatmap)
            .submit(Stats.heatmap(tasks, days = 84, nowMillis = now).map { it.count })
        return root
    }

    /** Mirrors `StatsFragment.weekLabel`. */
    private fun weekLabel(dayKey: String): String {
        val parts = dayKey.split('-').mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return ""
        val j = Jalali.toJalali(parts[0], parts[1], parts[2])
        return Format.fa(j[2])
    }

    // ------------------------------------------------------------------ settings

    /** Settings rows exactly as `SettingsActivity.onCreate` adds them. */
    fun settings(root: View, appearance: ir.alirezaoudi.yadkar.data.Appearance = ir.alirezaoudi.yadkar.data.Appearance()): View {
        ir.alirezaoudi.yadkar.ui.AppearancePanel.bind(root.findViewById(R.id.groupAppearance), appearance) {}
        ir.alirezaoudi.yadkar.ui.TaskSwipe.settings(root.findViewById(R.id.groupSwipe), ir.alirezaoudi.yadkar.data.SwipePrefs())
        val ctx = root.context
        root.findViewById<TextView>(R.id.tvVersion).text =
            Format.fa(ctx.getString(R.string.settings_version, ScreenFiller.APP_VERSION))

        ir.alirezaoudi.yadkar.ui.NagPanel.bind(root, ir.alirezaoudi.yadkar.reminder.NagSettings()) {}
        val reminders = root.findViewById<LinearLayout>(R.id.groupReminders)
        row(root, reminders, R.drawable.ic_bell, R.string.reminder_health, R.string.settings_health_desc)
        row(root, reminders, R.drawable.ic_alarm, R.string.settings_notif, R.string.settings_notif_desc)
        row(root, reminders, R.drawable.ic_clock, R.string.settings_exact, R.string.settings_exact_desc)
        row(root, reminders, R.drawable.ic_check, R.string.settings_battery, R.string.settings_battery_desc)

        val lists = root.findViewById<LinearLayout>(R.id.groupLists)
        row(root, lists, R.drawable.ic_tasks, R.string.projects, R.string.settings_projects_desc)
        row(root, lists, R.drawable.ic_tune, R.string.tags_label, R.string.settings_tags_desc)

        val data = root.findViewById<LinearLayout>(R.id.groupData)
        row(root, data, R.drawable.ic_export, R.string.backup_export, R.string.settings_backup_export_desc)
        row(root, data, R.drawable.ic_import, R.string.backup_import, R.string.settings_backup_import_desc)
        row(root, data, R.drawable.ic_clock, R.string.backup_auto, R.string.settings_backup_auto_desc)

        val agent = root.findViewById<LinearLayout>(R.id.groupAgent)
        row(root, agent, R.drawable.ic_key, R.string.agent_api, R.string.settings_agent_desc)
        return root
    }

    // ------------------------------------------------------------ agent dialog

    /**
     * The «اتصال ایجنت (API)» dialog body in the two states that matter: before a key exists and
     * after one was created. Mirrors the visibility rules in `SettingsActivity.showAgentApiDialog`
     * and puts the body on the same dimmed backdrop the real dialog uses.
     */
    fun agentDialog(root: View, hasKey: Boolean, freshKey: Boolean = false, custom: Boolean = false, tutorial: Boolean = false): View {
        val ctx = root.context
        root.findViewById<TextView>(R.id.tvAgentStatus).text =
            ctx.getString(R.string.agent_status) + ": " +
            ctx.getString(if (hasKey) R.string.agent_registered else R.string.agent_not_registered)
        // The status line stays masked even straight after creation; the raw key lives only in
        // the one-shot box below it.
        root.findViewById<TextView>(R.id.tvAgentKey).text = when {
            !hasKey -> ctx.getString(R.string.agent_no_key)
            else -> ctx.getString(R.string.agent_key_label) + ": ydk_live_9f8a••••••••"
        }
        val server = ir.alirezaoudi.yadkar.data.AgentServer.stored(if (custom) "https://sync.example.org:8443" else null)
        val panel = ir.alirezaoudi.yadkar.ui.AgentServerPanel(root, server)
        if (custom) root.findViewById<View>(R.id.agentAdvanced).performClick()
        if (tutorial) root.findViewById<View>(R.id.agentGuideButton).performClick()
        check(panel.selection()?.url == server.url)
        check(root.findViewById<TextView>(R.id.etAgentServerUrl).text.toString() == server.editorText)
        check(root.findViewById<View>(R.id.agentGuide).visibility == if (tutorial) View.VISIBLE else View.GONE)
        check(root.findViewById<TextView>(R.id.tvAgentServerLabel).text == ctx.getString(
            if (custom) R.string.agent_custom_server else R.string.agent_default_server))
        check(ctx.getString(R.string.agent_prompt, server.url, "sample").contains(server.url))

        root.findViewById<View>(R.id.btnAgentRegister).visibility =
            if (hasKey) View.GONE else View.VISIBLE
        // After a fresh key the raw box owns its own copy button, so the show/copy row is hidden.
        root.findViewById<View>(R.id.rowKeyActions).visibility =
            if (hasKey && !freshKey) View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.btnAgentNewKey).visibility =
            if (hasKey) View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.btnAgentRevoke).visibility =
            if (hasKey) View.VISIBLE else View.GONE
        // The ready-made prompt is only useful once a key exists.
        root.findViewById<View>(R.id.btnAgentPrompt).visibility =
            if (hasKey) View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.groupFreshKey).visibility =
            if (freshKey) View.VISIBLE else View.GONE
        root.findViewById<TextView>(R.id.tvFreshKey).text = "ydk_live_9f8a7b6c5d4e3f2a1b0c"
        root.findViewById<TextView>(R.id.btnAgentShow)
            .setText(if (freshKey) R.string.agent_hide else R.string.agent_show)

        val card = com.google.android.material.card.MaterialCardView(ctx).apply {
            radius = dp(ctx, 28).toFloat()
            cardElevation = dp(ctx, 6).toFloat()
            setContentPadding(0, 0, 0, dp(ctx, 8))
            addView(root)
        }
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 24), dp(ctx, 24), dp(ctx, 24), dp(ctx, 24))
            addView(
                TextView(ctx).apply {
                    setText(R.string.agent_api)
                    textSize = 20f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                },
            )
            addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(ctx, 12) })
        }
        val frame = android.widget.FrameLayout(ctx).apply { setBackgroundColor(0x66000000) }
        frame.addView(
            column,
            android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ).apply { marginStart = dp(ctx, 16); marginEnd = dp(ctx, 16) },
        )
        return frame
    }

    private fun row(
        root: View,
        parent: LinearLayout,
        iconRes: Int,
        titleRes: Int,
        subtitleRes: Int,
    ) {
        val v = LayoutInflater.from(root.context).inflate(R.layout.item_setting_row, parent, false)
        v.findViewById<android.widget.ImageView>(R.id.rowIcon).setImageResource(iconRes)
        v.findViewById<TextView>(R.id.rowTitle).setText(titleRes)
        v.findViewById<TextView>(R.id.rowSubtitle).apply {
            setText(subtitleRes)
            visibility = View.VISIBLE
        }
        parent.addView(v)
    }

    // ------------------------------------------------------------ reminder health

    /** All three checks green plus two scheduled alarms, mirroring `ReminderHealthActivity`. */
    fun reminderHealth(root: View, tasks: List<Task>, now: Long = System.currentTimeMillis()): View {
        val ctx = root.context
        setStatus(root.findViewById(R.id.tvNotifStatus), true, ctx.getString(R.string.health_notif_on))
        setStatus(root.findViewById(R.id.tvExactStatus), true, ctx.getString(R.string.health_exact_on))
        setStatus(root.findViewById(R.id.tvBatteryStatus), true, ctx.getString(R.string.health_battery_on))
        root.findViewById<View>(R.id.btnNotifFix).visibility = View.GONE
        root.findViewById<View>(R.id.btnExactFix).visibility = View.GONE
        root.findViewById<View>(R.id.btnBatteryFix).visibility = View.GONE

        val container = root.findViewById<LinearLayout>(R.id.layoutAlarms)
        container.removeAllViews()
        val upcoming = tasks.mapNotNull { t -> t.remindMillis?.let { t to it } }
            .filter { (_, at) -> at > now }
            .sortedBy { (_, at) -> at }
        root.findViewById<View>(R.id.tvAlarmsEmpty).visibility =
            if (upcoming.isEmpty()) View.VISIBLE else View.GONE

        upcoming.forEach { (task, at) ->
            val row = LayoutInflater.from(ctx).inflate(R.layout.item_alarm_row, container, false)
            row.findViewById<TextView>(R.id.alarmTitle).text = task.title
            row.findViewById<TextView>(R.id.alarmWhen).text = alarmWhen(ctx, at, now)
            container.addView(row)
        }
        return root
    }

    private fun setStatus(tv: TextView, ok: Boolean, text: String) {
        tv.text = text
        tv.setTextColor(ContextCompat.getColor(tv.context, if (ok) R.color.status_ok else R.color.status_warn))
    }

    /** Mirrors `ReminderHealthActivity.formatAlarm`. */
    private fun alarmWhen(ctx: android.content.Context, at: Long, now: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = at }
        val j = Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        val dow = c.get(Calendar.DAY_OF_WEEK)
        val weekday = Jalali.WEEKDAYS_FA[if (dow == Calendar.SATURDAY) 0 else dow]
        val clock = String.format(java.util.Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
        val date = "$weekday ${Format.fa(j[2])} ${Jalali.MONTHS_FA[j[1] - 1]}، ${Format.fa(clock)}"
        val minutes = ((at - now) / 60_000L).coerceAtLeast(1)
        val relative = when {
            minutes < 60 -> ctx.getString(R.string.health_in_minutes, Format.fa(minutes.toString()))
            minutes < 24 * 60 -> ctx.getString(R.string.health_in_hours, Format.fa((minutes / 60).toString()))
            else -> ctx.getString(R.string.health_in_days, Format.fa((minutes / (24 * 60)).toString()))
        }
        return "$date · $relative"
    }

    // ----------------------------------------------------------------- edit sheet

    /**
     * Create/edit sheet with a filled form, mirroring `EditTaskSheet.onViewCreated`.
     * The sheet is a BottomSheet in the app, so the shot puts it over the same dimmed backdrop
     * the dialog theme uses; nothing here is app UI, it only frames the sheet.
     */
    fun editSheet(root: View, task: Task?, now: Long = System.currentTimeMillis()): View {
        fillEditSheet(root, task, now)
        val ctx = root.context
        val frame = android.widget.FrameLayout(ctx).apply {
            setBackgroundColor(0x66000000)
        }
        frame.addView(
            root,
            android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        return frame
    }

    private fun fillEditSheet(root: View, task: Task?, now: Long) {
        val ctx = root.context
        val editing = task != null
        root.findViewById<TextView>(R.id.sheetTitle)
            .setText(if (editing) R.string.sheet_edit_title else R.string.add_task)
        root.findViewById<View>(R.id.btnDelete).visibility = if (editing) View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.btnMore).visibility = if (editing) View.VISIBLE else View.GONE

        val title = root.findViewById<TextView>(R.id.inputTitle)
        title.text = task?.title ?: ""
        val notes = root.findViewById<TextView>(R.id.inputNotes)
        notes.text = task?.notes ?: ""

        val due = task?.dueMillis ?: now
        root.findViewById<TextView>(R.id.tvDueDate).text = Format.jalaliLong(due)
        root.findViewById<TextView>(R.id.tvDueTime).text =
            if (task?.hasTime == true) Format.fa(Format.clock(due)) else ctx.getString(R.string.time_no_time)

        val remindAt = task?.remindMillis
        val dueMs = task?.dueMillis
        root.findViewById<TextView>(R.id.btnReminder).text =
            when {
                remindAt == null -> ctx.getString(R.string.reminder_none)
                dueMs != null -> ReminderPresets.labelFor(ctx, ((dueMs - remindAt) / 60000L).toInt())
                else -> ctx.getString(R.string.reminder_active)
            }
        root.findViewById<TextView>(R.id.btnRepeat).text = ctx.getString(R.string.repeat_none)
        root.findViewById<TextView>(R.id.inputProject).text = task?.project ?: "Inbox"
        root.findViewById<TextView>(R.id.inputTags).text = task?.tags?.joinToString("، ") ?: ""
        val checklist = root.findViewById<LinearLayout>(R.id.checklistRows)
        checklist.removeAllViews()
        task?.subtasks.orEmpty().sortedBy { it.sortOrder }.forEach { subtask ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(ctx, 48)
                setPadding(dp(ctx, 8), 0, dp(ctx, 4), 0)
                setBackgroundResource(R.drawable.bg_row_field)
            }
            val check = android.widget.CheckBox(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 48))
                buttonDrawable = ContextCompat.getDrawable(ctx, R.drawable.chk_circle)
                isChecked = subtask.done
                contentDescription = subtask.title
            }
            val label = TextView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = subtask.title
                textSize = 14f
                setTextColor(ContextCompat.getColor(ctx, if (subtask.done) R.color.md_on_surface_variant else R.color.md_on_surface))
                if (subtask.done) {
                    paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                    alpha = 0.65f
                }
            }
            val remove = android.widget.ImageView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 48))
                setImageResource(R.drawable.ic_delete)
                imageTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.md_error))
                contentDescription = ctx.getString(R.string.delete_subtask)
                setPadding(dp(ctx, 12), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12))
            }
            row.addView(check)
            row.addView(label)
            row.addView(remove)
            checklist.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(ctx, 8)
            })
        }
        root.findViewById<android.widget.CompoundButton>(R.id.switchPin).isChecked =
            task?.pinned == true

        val priority = root.findViewById<android.widget.Spinner>(R.id.spinPriority)
        val labels = listOf(
            ctx.getString(R.string.priority_none_label),
            ctx.getString(R.string.priority_low),
            ctx.getString(R.string.priority_medium),
            ctx.getString(R.string.priority_high),
            ctx.getString(R.string.priority_urgent),
        )
        priority.adapter =
            android.widget.ArrayAdapter(ctx, R.layout.item_dropdown_selected, labels)
        priority.setSelection(task?.priority?.rank ?: 2, false)
    }

    // ---------------------------------------------------------------- picker sheets

    /**
     * Jalali date picker, filled through the very same [DateGrid] the app uses, so the screenshot
     * cannot drift from the real view tree. The month shown is the month of `jdn`.
     */
    fun datePickerSheet(root: View, jdn: Int, todayJdn: Int = DateGrid.jdnOf(System.currentTimeMillis())): View {
        val j = Jalali.d2j(jdn)
        root.findViewById<TextView>(R.id.tvMonth).text = DateGrid.monthTitle(j[0], j[1])
        DateGrid.fillWeekHeader(root.findViewById<LinearLayout>(R.id.weekHeader))
        DateGrid.render(
            grid = root.findViewById<GridLayout>(R.id.grid),
            jy = j[0],
            jm = j[1],
            selectedJdn = jdn,
            todayJdn = todayJdn,
        ) { }
        return frameBottom(root)
    }

    /** Branded time picker; the readout is filled the way TimePickerSheet.render() fills it. */
    fun timePickerSheet(root: View, hour: Int, minute: Int): View {
        root.findViewById<TextView>(R.id.tvHour).text = Format.fa(String.format(Locale.US, "%02d", hour))
        root.findViewById<TextView>(R.id.tvMinute).text = Format.fa(String.format(Locale.US, "%02d", minute))
        root.findViewById<TextView>(R.id.tvTime).text =
            Format.fa(String.format(Locale.US, "%02d:%02d", hour, minute))
        // Mirror TimePickerSheet.render(): the active quarter-hour chip is filled with primary.
        val quarters = listOf(R.id.btnMin00, R.id.btnMin15, R.id.btnMin30, R.id.btnMin45)
        quarters.forEachIndexed { index, id ->
            val chip = root.findViewById<MaterialButton>(id)
            val on = minute == index * 15
            chip.backgroundTintList = ContextCompat.getColorStateList(
                root.context,
                if (on) R.color.md_primary else R.color.md_primary_container,
            )
            chip.setTextColor(
                ContextCompat.getColor(root.context, if (on) R.color.md_on_primary else R.color.md_on_primary_container),
            )
        }
        return frameBottom(root)
    }

    /** Reminder preset sheet, with the row for [selectedOffset] ticked. */
    fun reminderSheet(root: View, selectedOffset: Int?, hasDue: Boolean = true): View {
        val ctx = root.context
        val list = root.findViewById<LinearLayout>(R.id.presetList)
        list.removeAllViews()
        root.findViewById<View>(R.id.tvHint).visibility = if (hasDue) View.GONE else View.VISIBLE
        val inflater = LayoutInflater.from(ctx)
        val rows = ReminderPresets.presets(ctx) + (ctx.getString(R.string.remind_custom) to null)
        for ((label, offset) in rows) {
            val row = inflater.inflate(R.layout.item_preset_row, list, false)
            row.findViewById<TextView>(R.id.tvPreset).text = label
            row.findViewById<View>(R.id.ivCheck).visibility =
                if (offset != null && offset == selectedOffset) View.VISIBLE else View.INVISIBLE
            list.addView(row)
        }
        return frameBottom(root)
    }

    // -------------------------------------------------------------------- helpers

    /** Wraps a sheet layout in the same dimmed backdrop a bottom sheet sits on. */
    private fun frameBottom(root: View): View {
        val ctx = root.context
        val frame = android.widget.FrameLayout(ctx).apply { setBackgroundColor(0x66000000) }
        frame.addView(
            root,
            android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        return frame
    }

    private fun jalaliOf(ms: Long): IntArray {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    private fun gregorianKey(jdn: Int): String {
        val g = Jalali.d2g(jdn)
        return String.format("%04d-%02d-%02d", g[0], g[1], g[2])
    }

    private fun weekdayIndex(jdn: Int): Int {
        val g = Jalali.d2g(jdn)
        val c = Calendar.getInstance().apply {
            set(g[0], g[1] - 1, g[2], 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return c.get(Calendar.DAY_OF_WEEK) % 7
    }

    private fun midday(jdn: Int): Long {
        val g = Jalali.d2g(jdn)
        return Calendar.getInstance().apply {
            set(g[0], g[1] - 1, g[2], 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun dp(ctx: android.content.Context, value: Int): Int = ScreenFiller.dp(ctx, value)
}
