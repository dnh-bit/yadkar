package ir.alirezaoudi.yadkar.screenshots

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Stats
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.ui.Format
import ir.alirezaoudi.yadkar.ui.TaskCardAdapter

/**
 * Fills the real layouts with sample data.
 *
 * The screens live inside Fragments that open [ir.alirezaoudi.yadkar.data.Db] in
 * `onViewCreated`, so under LayoutLib the fragments cannot be instantiated (no Android
 * runtime, no database). Instead each screen is inflated from its own XML and populated
 * exactly the way its fragment does it — same string resources, same [Format] helpers and
 * the same [TaskCardAdapter].
 */
object ScreenFiller {

    /** Screenshots must never write anything. */
    private val noop = object : TaskCardAdapter.Listener {
        override fun onOpen(task: Task) = Unit
        override fun onToggle(task: Task, done: Boolean, source: View) = Unit
        override fun onPin(task: Task) = Unit
    }

    /** The app version shown on the settings footer (mirrors the manifest). */
    const val APP_VERSION = "0.1.0"

    /** «کارها»: header, progress card, filter chips and the real task cards. */
    fun tasksScreen(
        root: View,
        tasks: List<Task>,
        headerRes: Int,
        now: Long = System.currentTimeMillis(),
    ): View {
        val ctx = root.context
        val open = tasks.count { !it.done }
        val closed = tasks.count { it.done }

        root.findViewById<TextView>(R.id.tv_header).setText(headerRes)
        root.findViewById<TextView>(R.id.tv_subtitle).text =
            Format.fa(ctx.getString(R.string.tasks_subtitle, open, closed))
        root.findViewById<View>(R.id.btn_settings).visibility = View.VISIBLE

        fillProgress(root, tasks)
        fillChips(root, tasks, now)

        val recycler: RecyclerView = root.findViewById(R.id.rv_tasks)
        recycler.layoutManager = LinearLayoutManager(ctx)
        recycler.adapter = TaskCardAdapter(noop).also { it.submit(tasks) }
        root.findViewById<View>(R.id.layout_empty).visibility = View.GONE
        root.findViewById<View>(R.id.layout_no_results).visibility = View.GONE
        return root
    }

    /** «امروز»: only today's open work, with the today subtitle. */
    fun todayScreen(root: View, tasks: List<Task>, now: Long = System.currentTimeMillis()): View {
        val ctx = root.context
        val today = tasks.filter { inScope(it, "today", now) }
        root.findViewById<TextView>(R.id.tv_header).setText(R.string.tab_today)
        root.findViewById<TextView>(R.id.tv_subtitle).text =
            Format.fa(ctx.getString(R.string.today_subtitle, today.size))
        root.findViewById<View>(R.id.btn_settings).visibility = View.VISIBLE

        fillProgress(root, today)
        fillChips(root, tasks, now)
        root.findViewById<ChipGroup>(R.id.chip_group_filters).check(R.id.chip_today)

        val recycler: RecyclerView = root.findViewById(R.id.rv_tasks)
        recycler.layoutManager = LinearLayoutManager(ctx)
        recycler.adapter = TaskCardAdapter(noop).also {
            it.submit(today.sortedWith(compareBy<Task> { it.done }.thenBy { t -> t.dueMillis ?: Long.MAX_VALUE }))
        }
        root.findViewById<View>(R.id.layout_empty).visibility = View.GONE
        root.findViewById<View>(R.id.layout_no_results).visibility = View.GONE
        return root
    }

    /** The empty state of «کارها»: empty artwork and the call to action. */
    fun tasksEmpty(root: View): View {
        val ctx = root.context
        root.findViewById<TextView>(R.id.tv_header).setText(R.string.tab_tasks)
        root.findViewById<TextView>(R.id.tv_subtitle).text =
            Format.fa(ctx.getString(R.string.tasks_subtitle, 0, 0))
        root.findViewById<View>(R.id.btn_settings).visibility = View.VISIBLE
        root.findViewById<View>(R.id.progressCard).visibility = View.GONE

        val chips: ChipGroup = root.findViewById(R.id.chip_group_filters)
        chips.check(R.id.chip_all)
        zeroChip(chips.findViewById(R.id.chip_all), R.string.filter_all_count)
        zeroChip(chips.findViewById(R.id.chip_today), R.string.filter_today_count)
        zeroChip(chips.findViewById(R.id.chip_upcoming), R.string.filter_upcoming_count)
        zeroChip(chips.findViewById(R.id.chip_overdue), R.string.filter_overdue_count)
        zeroChip(chips.findViewById(R.id.chip_done), R.string.filter_done_count)

        root.findViewById<View>(R.id.rv_tasks).visibility = View.GONE
        root.findViewById<View>(R.id.layout_no_results).visibility = View.GONE
        root.findViewById<View>(R.id.layout_empty).visibility = View.VISIBLE
        root.findViewById<TextView>(R.id.tv_empty_title).setText(R.string.empty_tasks_title)
        root.findViewById<TextView>(R.id.tv_empty_message).setText(R.string.empty_tasks_message)
        return root
    }

    /** One task card per row, on the app background — the component shot. */
    fun cardColumn(ctx: Context, tasks: List<Task>): LinearLayout {
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ctx.getColor(R.color.md_background))
            setPadding(dp(ctx, 4), dp(ctx, 20), dp(ctx, 4), dp(ctx, 20))
        }
        val adapter = TaskCardAdapter(noop)
        adapter.submit(tasks)
        tasks.indices.forEach { index ->
            val holder = adapter.onCreateViewHolder(column, 0)
            adapter.onBindViewHolder(holder, index)
            column.addView(holder.itemView, holder.itemView.layoutParams)
        }
        return column
    }

    private fun fillProgress(root: View, scope: List<Task>) {
        val ctx = root.context
        val total = scope.size
        val done = scope.count { it.done }
        val percent = if (total == 0) 0 else done * 100 / total
        root.findViewById<View>(R.id.progressCard).visibility =
            if (total == 0) View.GONE else View.VISIBLE
        root.findViewById<android.widget.ProgressBar>(R.id.progress_daily).progress = percent
        root.findViewById<TextView>(R.id.tv_progress_percent).text =
            Format.fa(ctx.getString(R.string.progress_percent, percent))
        root.findViewById<TextView>(R.id.tv_progress_summary).text =
            Format.fa(ctx.getString(R.string.progress_summary, done, total))
        root.findViewById<TextView>(R.id.tv_progress_hint).text = Format.fa(
            when {
                total == 0 -> ctx.getString(R.string.progress_hint_empty)
                done == total -> ctx.getString(R.string.progress_hint_all_done)
                else -> ctx.resources.getQuantityString(
                    R.plurals.progress_hint_remaining, total - done, total - done,
                )
            },
        )
    }

    private fun fillChips(root: View, tasks: List<Task>, now: Long) {
        val ctx = root.context
        val chips: ChipGroup = root.findViewById(R.id.chip_group_filters)
        chips.check(R.id.chip_all)
        chip(chips.findViewById(R.id.chip_all), R.string.filter_all_count, tasks.size, ctx)
        chip(chips.findViewById(R.id.chip_today), R.string.filter_today_count, count(tasks, "today", now), ctx)
        chip(chips.findViewById(R.id.chip_upcoming), R.string.filter_upcoming_count, count(tasks, "upcoming", now), ctx)
        chip(chips.findViewById(R.id.chip_overdue), R.string.filter_overdue_count, count(tasks, "overdue", now), ctx)
        chip(chips.findViewById(R.id.chip_done), R.string.filter_done_count, tasks.count { it.done }, ctx)
    }

    private fun chip(view: Chip?, resId: Int, count: Int, ctx: Context) {
        view?.text = Format.fa(ctx.getString(resId, count))
    }

    private fun zeroChip(view: Chip?, resId: Int) {
        val ctx = view?.context ?: return
        view.text = Format.fa(ctx.getString(resId, 0))
    }

    private fun count(tasks: List<Task>, filter: String, now: Long) =
        tasks.count { inScope(it, filter, now) }

    /** Mirrors `TasksFragment.matchesFilter`. */
    fun inScope(t: Task, filter: String, now: Long): Boolean {
        val due = t.dueMillis
        val dayStart = Stats.dayStart(now)
        val dayEnd = Stats.dayEnd(now)
        return when (filter) {
            "today" -> due != null && due in dayStart..dayEnd && !t.done
            "upcoming" -> due != null && due > dayEnd && !t.done
            "overdue" -> due != null && due < now && !t.done
            "done" -> t.done
            else -> true
        }
    }

    fun dp(ctx: Context, value: Int): Int =
        (value * ctx.resources.displayMetrics.density).toInt()
}
