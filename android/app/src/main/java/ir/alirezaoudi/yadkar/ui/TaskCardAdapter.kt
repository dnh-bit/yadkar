package ir.alirezaoudi.yadkar.ui

import android.content.res.ColorStateList
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.TagColors
import ir.alirezaoudi.yadkar.data.Task

/**
 * Single source of truth for the task card: used by the tasks list and the calendar agenda
 * so both screens stay visually identical.
 */
class TaskCardAdapter(
    private val listener: Listener,
    private val showPinHint: Boolean = true,
    initialTagColors: Map<String, String> = emptyMap(),
) : RecyclerView.Adapter<TaskCardAdapter.VH>() {

    /** Tag → "#RRGGBB". A tag missing here keeps the plain default chip look. */
    private var tagColors: Map<String, String> = initialTagColors

    /** Colours arrive after the first render (from the database or a sync), so they can be swapped. */
    fun setTagColors(colors: Map<String, String>) {
        if (colors == tagColors) return
        tagColors = colors
        notifyDataSetChanged()
    }

    interface Listener {
        fun onOpen(task: Task)
        fun onToggle(task: Task, done: Boolean, source: View)
        fun onPin(task: Task)
    }

    private var items: List<Task> = emptyList()

    fun submit(list: List<Task>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_task, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])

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
        private val tagGroup: ChipGroup = itemView.findViewById(R.id.tagGroup)
        private val bell: ImageView = itemView.findViewById(R.id.iv_reminder)

        fun bind(t: Task) {
            val ctx = itemView.context
            val now = System.currentTimeMillis()
            // Recycled views may come back mid-press; make sure nothing stays shrunken.
            itemView.scaleX = 1f
            itemView.scaleY = 1f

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

            if (t.notes.isBlank()) {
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
                    MotionEvent.ACTION_DOWN ->
                        v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(90).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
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

        /**
         * One chip per tag, tinted with that tag's colour. Tags without a colour keep the neutral
         * chip so the card never looks half-styled; the colour is only ever an accent.
         *
         * The foreground is contrast-corrected against the tint ([TagColors.chipColors]), which is
         * what keeps a yellow tag readable in the light theme instead of white-on-yellow.
         */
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
}
