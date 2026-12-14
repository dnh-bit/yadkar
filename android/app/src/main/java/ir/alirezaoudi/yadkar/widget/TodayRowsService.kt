package ir.alirezaoudi.yadkar.widget

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.PersianDisplay
import ir.alirezaoudi.yadkar.data.Stats

internal fun Context.readWidgetDay(now: Long = System.currentTimeMillis()): WidgetDay {
    val tasks = Db(this).use { db ->
        db.query("deleted=0 AND archived=0 AND dueMillis BETWEEN ? AND ?",
            arrayOf(Stats.dayStart(now).toString(), Stats.dayEnd(now).toString()))
    }
    return WidgetDay.from(tasks, now, PersianDisplay.load(this).digits)
}

class TodayRowsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Rows(applicationContext)

    private class Rows(private val ctx: Context) : RemoteViewsFactory {
        private data class Snapshot(val rows: List<WidgetDay.Row>, val style: WidgetStyle)
        @Volatile private var snapshot: Snapshot? = null
        override fun onCreate() = onDataSetChanged()
        override fun onDataSetChanged() {
            snapshot = Snapshot(ctx.readWidgetDay().rows, WidgetStyle.create(ctx))
        }
        override fun onDestroy() { snapshot = null }
        override fun getCount() = snapshot?.rows?.size ?: 0
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun hasStableIds() = true
        override fun getItemId(position: Int) = snapshot?.rows?.getOrNull(position)?.task?.id ?: -1L
        override fun getViewAt(position: Int): RemoteViews? {
            val current = snapshot ?: return null
            val row = current.rows.getOrNull(position) ?: return null
            val views = RemoteViews(ctx.packageName, R.layout.widget_row)
            current.style.bindRow(RemoteTarget(views), row)
            fun click(done: Boolean) = Intent().putExtra(WidgetClick.ID, row.task.id)
                .putExtra(WidgetClick.DONE, done).putExtra(WidgetClick.STAMP, row.task.updatedAt)
            views.setContentDescription(R.id.wCheck, ctx.getString(R.string.widget_check, row.task.title))
            views.setOnClickFillInIntent(R.id.wCheck, click(true))
            views.setOnClickFillInIntent(R.id.wOpen, click(false))
            views.setOnClickFillInIntent(R.id.wPriority, click(false))
            return views
        }
    }
}
