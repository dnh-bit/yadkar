package ir.alirezaoudi.yadkar.ui

import android.content.res.ColorStateList
import android.graphics.Paint
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.DisplayPrefs
import ir.alirezaoudi.yadkar.data.TagColors
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.data.TaskGrouping
import ir.alirezaoudi.yadkar.data.TaskListItem
import ir.alirezaoudi.yadkar.data.TaskSection

/**
 * Single source of truth for the task card: used by the tasks list and the calendar agenda
 * so both screens stay visually identical.
 */
class TaskCardAdapter(
    private val listener: Listener,
    private val showPinHint: Boolean = true,
    initialTagColors: Map<String, String> = emptyMap(),
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    /** Tag → "#RRGGBB". A tag missing here keeps the plain default chip look. */
    private var tagColors: Map<String, String> = initialTagColors
    private var items: List<TaskListItem> = emptyList()

    /**
     * Density, scale and the two on/off switches. Presentation only, so it is applied while binding
     * rather than rebuilding the list: changing a preference re-binds the visible cards and the
     * screen updates without a restart.
     */
    private var display: DisplayPrefs = DisplayPrefs()

    fun setDisplay(prefs: DisplayPrefs) {
        if (prefs == display) return
        display = prefs
        if (itemCount > 0) notifyItemRangeChanged(0, itemCount, DISPLAY_PAYLOAD)
    }

    /** Colours arrive after the first render (from the database or a sync), so rebind rows only. */
    fun setTagColors(colors: Map<String, String>) {
        if (colors == tagColors) return
        tagColors = colors
        if (itemCount > 0) notifyItemRangeChanged(0, itemCount, TAG_COLOR_PAYLOAD)
    }

    interface Listener {
        fun onOpen(task: Task)
        fun onToggle(task: Task, done: Boolean, source: View)
        fun onPin(task: Task)
    }

    fun submit(list: List<Task>, grouped: Boolean = false, now: Long = System.currentTimeMillis()) {
        val next = if (grouped) TaskGrouping.grouped(list, now) else list.map { TaskListItem.TaskRow(it) }
        val previous = items
        items = next
        DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = previous.size
            override fun getNewListSize(): Int = next.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                val old = previous[oldItemPosition]
                val new = next[newItemPosition]
                return when {
                    old is TaskListItem.Header && new is TaskListItem.Header -> old.section == new.section
                    old is TaskListItem.TaskRow && new is TaskListItem.TaskRow -> old.task.id == new.task.id
                    else -> false
                }
            }
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                previous[oldItemPosition] == next[newItemPosition]
        }).dispatchUpdatesTo(this)
    }

    override fun getItemViewType(position: Int): Int =
        if (items[position] is TaskListItem.Header) TYPE_HEADER else TYPE_TASK

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        if (viewType == TYPE_HEADER) {
            HeaderVH(LayoutInflater.from(parent.context).inflate(R.layout.item_section_header, parent, false))
        } else {
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_task, parent, false))
        }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is TaskListItem.Header -> (holder as HeaderVH).bind(item)
            is TaskListItem.TaskRow -> (holder as VH).bind(item.task)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (holder is VH && items[position] is TaskListItem.TaskRow &&
            (payloads.contains(TAG_COLOR_PAYLOAD) || payloads.contains(DISPLAY_PAYLOAD))
        ) {
            holder.bind((items[position] as TaskListItem.TaskRow).task)
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    inner class HeaderVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.tv_section_title)
        private val count: TextView = itemView.findViewById(R.id.tv_section_count)

        fun bind(item: TaskListItem.Header) {
            title.setText(item.section.titleRes())
            count.text = Format.fa(item.count)
            itemView.contentDescription = itemView.context.getString(item.section.titleRes())
        }
    }

    inner class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val bar: View = itemView.findViewById(R.id.view_category_color)
        private val check: CheckBox = itemView.findViewById(R.id.cb_done)
        private val title: TextView = itemView.findViewById(R.id.tv_title)
        private val notes: TextView = itemView.findViewById(R.id.tv_notes)
        private val dueChip: Chip = itemView.findViewById(R.id.tv_jalali_date)
        private val pinnedChip: Chip = itemView.findViewById(R.id.tv_pinned)
        private val timeChip: Chip = itemView.findViewById(R.id.tv_time)
        private val priorityChip: Chip = itemView.findViewById(R.id.tv_priority)
        private val projectChip: Chip = itemView.findViewById(R.id.tv_category)
        private val subtaskChip: Chip = itemView.findViewById(R.id.tv_subtask_progress)
        private val tagGroup: ChipGroup = itemView.findViewById(R.id.tagGroup)
        private val bell: ImageView = itemView.findViewById(R.id.iv_reminder)

        fun bind(t: Task) {
            val ctx = itemView.context
            val now = System.currentTimeMillis()
            // Recycled views may come back mid-press; make sure nothing stays shrunken.
            itemView.scaleX = 1f
            itemView.scaleY = 1f

            applyDisplay(ctx, itemView, title, notes)

            bar.backgroundTintList = ColorStateList.valueOf(Format.priorityColor(ctx, t.priority))

            check.setOnCheckedChangeListener(null)
            check.isChecked = t.done
            check.contentDescription = ctx.getString(
                if (t.done) R.string.cd_mark_undone_task else R.string.cd_mark_done_task,
                t.title
            )
            check.setOnCheckedChangeListener { v, checked ->
                animateCheck(v, checked)
                listener.onToggle(t, checked, v)
            }

            title.text = t.title
            title.alpha = if (t.done) 0.55f else 1f
            title.paintFlags = if (t.done) {
                title.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                title.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }

            if (t.notes.isBlank() || !display.showNotes) {
                notes.visibility = View.GONE
            } else {
                notes.visibility = View.VISIBLE
                notes.text = t.notes
            }

            val dueLabel = Format.dueDateLabel(ctx, t, now)
            if (dueLabel == null) {
                dueChip.visibility = View.GONE
            } else {
                dueChip.visibility = View.VISIBLE
                dueChip.text = dueLabel
                val (bg, fg) = Format.dueTint(ctx, t, now)
                Format.applyChip(dueChip, bg, fg)
            }

            if (t.pinned) {
                pinnedChip.visibility = View.VISIBLE
                pinnedChip.text = ctx.getString(R.string.pinned_label)
                Format.applyChip(
                    pinnedChip,
                    ContextCompat.getColor(ctx, R.color.md_primary_container),
                    ContextCompat.getColor(ctx, R.color.md_primary)
                )
            } else {
                pinnedChip.visibility = View.GONE
            }

            if (t.hasTime && t.dueMillis != null) {
                // The date chip already carries the day, so a bare "۱۸" here reads like a
                // mystery number. Spell the clock out: "۱۸:۰۰".
                timeChip.visibility = View.VISIBLE
                timeChip.text = Format.clockWithMinutes(t.dueMillis!!)
                Format.applyChip(
                    timeChip,
                    ContextCompat.getColor(ctx, R.color.priority_none_container),
                    ContextCompat.getColor(ctx, R.color.priority_none)
                )
            } else {
                timeChip.visibility = View.GONE
            }

            val prLabel = Format.priorityLabel(ctx, t.priority)
            if (prLabel == null) {
                priorityChip.visibility = View.GONE
            } else {
                priorityChip.visibility = View.VISIBLE
                priorityChip.text = prLabel
                Format.applyChip(
                    priorityChip,
                    Format.priorityContainer(ctx, t.priority),
                    Format.priorityColor(ctx, t.priority)
                )
            }

            if (t.project.isBlank() || t.project == "Inbox") {
                projectChip.visibility = View.GONE
            } else {
                projectChip.visibility = View.VISIBLE
                projectChip.text = t.project
                Format.applyChip(
                    projectChip,
                    ContextCompat.getColor(ctx, R.color.priority_none_container),
                    ContextCompat.getColor(ctx, R.color.priority_none)
                )
            }

            if (t.subtasks.isEmpty() || !display.showSubtaskProgress) {
                subtaskChip.visibility = View.GONE
            } else {
                val (complete, total) = t.subtaskProgress()
                subtaskChip.visibility = View.VISIBLE
                subtaskChip.text = ctx.getString(R.string.subtask_progress, Format.fa(complete), Format.fa(total))
                subtaskChip.contentDescription = ctx.getString(R.string.subtask_progress_cd, complete, total)
                // Teal, not the purple of the date chip: "how far along" must not be mistaken for
                // "when", and a finished checklist turns solid so the state reads at a glance.
                val finished = complete == total
                Format.applyChip(
                    subtaskChip,
                    ContextCompat.getColor(ctx, if (finished) R.color.md_secondary else R.color.md_secondary_container),
                    ContextCompat.getColor(ctx, if (finished) R.color.md_on_secondary else R.color.md_on_secondary_container),
                )
            }

            if (t.tags.isEmpty()) {
                tagGroup.visibility = View.GONE
            } else {
                tagGroup.visibility = View.VISIBLE
                bindTags(ctx, tagGroup, t)
            }

            bell.visibility = if (t.remindMillis != null && !t.done) View.VISIBLE else View.GONE

            itemView.setOnClickListener { listener.onOpen(t) }
            // Press feedback: the card dips slightly under the finger. Cheap, and it makes
            // tapping a row feel like the material surface it looks like.
            itemView.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(90).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                }
                false
            }
            if (showPinHint) {
                itemView.setOnLongClickListener {
                    listener.onPin(t)
                    true
                }
            } else {
                itemView.setOnLongClickListener(null)
            }
        }

        /** Rebuild the tag chips with contrast-corrected user colours. */
        private fun bindTags(ctx: android.content.Context, group: ChipGroup, t: Task) {
            val surface = TagColorGrid.surfaceOf(ctx)
            val dark = TagColorGrid.isDark(ctx)
            group.removeAllViews()
            for (tag in t.tags) {
                val chip = LayoutInflater.from(ctx)
                    .inflate(R.layout.item_tag_chip, group, false) as Chip
                chip.text = "#$tag"
                val color = TagColors.resolve(tag, tagColors)
                TagColorGrid.tintChip(chip, color, surface, dark)
                chip.alpha = if (t.done) 0.6f else 1f
                group.addView(chip)
            }
        }

        private fun animateCheck(v: View, checked: Boolean) {
            if (!checked) return
            v.animate().scaleX(1.12f).scaleY(1.12f).setDuration(90).withEndAction {
                v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
            }.start()
        }
    }

    /**
     * Sizes the card for the current density. Text is set in sp through the views' own scaled
     * density, so the user's system font setting still multiplies in; only the app's own extra
     * multiplier is applied here.
     */
    private fun applyDisplay(ctx: android.content.Context, row: View, title: TextView, notes: TextView) {
        val dp = ctx.resources.displayMetrics.density
        val pad = (display.cardPaddingDp() * dp).toInt()
        row.setPadding(row.paddingLeft, pad, row.paddingRight, 0)
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, display.titleSp())
        notes.setTextSize(TypedValue.COMPLEX_UNIT_SP, display.notesSp())
    }

    private fun TaskSection.titleRes(): Int = when (this) {
        TaskSection.TODAY -> R.string.section_today
        TaskSection.TOMORROW -> R.string.section_tomorrow
        TaskSection.FUTURE -> R.string.section_future
        TaskSection.PAST -> R.string.section_past
        TaskSection.NO_DATE -> R.string.section_no_date
        TaskSection.DONE -> R.string.section_done
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_TASK = 1
        val TAG_COLOR_PAYLOAD = Any()
        val DISPLAY_PAYLOAD = Any()
    }
}
