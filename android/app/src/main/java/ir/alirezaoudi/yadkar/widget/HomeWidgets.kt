package ir.alirezaoudi.yadkar.widget

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.RemoteViews
import android.widget.Toast
import ir.alirezaoudi.yadkar.MainActivity
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.reminder.ReminderLogic
import ir.alirezaoudi.yadkar.ui.TaskActions
import java.util.concurrent.Executors

class TodayWidget : YadkarProvider()
class QuickWidget : YadkarProvider()

abstract class YadkarProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = HomeWidgets.request(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        HomeWidgets.request(context)
    override fun onDisabled(context: Context) = HomeWidgets.request(context)
}

internal object HomeWidgets {
    const val ADD = "ir.alirezaoudi.yadkar.widget.ADD"
    const val COMPLETE = "ir.alirezaoudi.yadkar.widget.COMPLETE"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun request(ctx: Context) {
        ctx.sendBroadcast(Intent(ctx, WidgetEvents::class.java))
    }

    fun refresh(ctx: Context) {
        val manager = AppWidgetManager.getInstance(ctx) ?: return
        val today = manager.getAppWidgetIds(ComponentName(ctx, TodayWidget::class.java))
        val quick = manager.getAppWidgetIds(ComponentName(ctx, QuickWidget::class.java))
        val alarms = ctx.getSystemService(AlarmManager::class.java)
        val midnight = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, WidgetEvents::class.java), FLAGS)
        if (today.isEmpty() && quick.isEmpty()) {
            alarms.cancel(midnight)
            return
        }
        val now = System.currentTimeMillis()
        // DATE_CHANGED can be missed when the process is cold. No exact-alarm permission required.
        alarms.set(AlarmManager.RTC, WidgetDay.nextMidnight(now), midnight)
        val day = ctx.readWidgetDay(now)
        val style = WidgetStyle.create(ctx)
        val open = PendingIntent.getActivity(ctx, 0, main(ctx), FLAGS)
        val add = PendingIntent.getActivity(ctx, 1, main(ctx).setAction(ADD), FLAGS)
        fun update(id: Int, compact: Boolean) {
            val options = manager.getAppWidgetOptions(id)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val layout = if (compact) R.layout.widget_quick else R.layout.widget_today
            val views = RemoteViews(ctx.packageName, layout)
            val heightKey = if (ctx.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
                AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
            style.bind(RemoteTarget(views), day, compact, width, options.getInt(heightKey, 180))
            views.setOnClickPendingIntent(if (compact) R.id.wCard else R.id.wHeader, open)
            views.setOnClickPendingIntent(R.id.wAdd, add)
            if (!compact) {
                views.setOnClickPendingIntent(R.id.wEmpty, open)
                // Extras alone don't distinguish factories in the launcher's adapter cache.
                val service = Intent(ctx, TodayRowsService::class.java).apply {
                    data = Uri.parse("yadkar://today/$id")
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                }
                views.setRemoteAdapter(R.id.wList, service)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val template = PendingIntent.getActivity(ctx, id, Intent(ctx, WidgetClick::class.java)
                    .setAction("ir.alirezaoudi.yadkar.widget.ROW").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
                views.setPendingIntentTemplate(R.id.wList, template)
            }
            manager.updateAppWidget(id, views)
        }
        quick.forEach { update(it, true) }
        today.forEach { update(it, false) }
        if (today.isNotEmpty()) manager.notifyAppWidgetViewDataChanged(today, R.id.wList)
    }

    fun main(ctx: Context) = Intent(ctx, MainActivity::class.java).addFlags(
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}

/** One template per ListView. Route both kinds of tap without launching UI from a receiver. */
class WidgetClick : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val id = intent.getLongExtra(ID, -1)
        if (state == null && id > 0) {
            if (intent.getBooleanExtra(DONE, false)) {
                sendBroadcast(Intent(this, WidgetEvents::class.java).setAction(HomeWidgets.COMPLETE)
                    .putExtra(ID, id).putExtra(STAMP, intent.getLongExtra(STAMP, -1)))
            } else {
                startActivity(HomeWidgets.main(this).putExtra(ReminderLogic.EXTRA_TASK_ID, id))
            }
        }
        finish()
    }
    companion object {
        const val ID = "widget_row_id"
        const val STAMP = "widget_stamp"
        const val DONE = "widget_done"
    }
}

class WidgetEvents : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        worker.execute {
            try {
                if (intent.action == HomeWidgets.COMPLETE) {
                    val id = intent.getLongExtra(WidgetClick.ID, -1)
                    val stamp = intent.getLongExtra(WidgetClick.STAMP, -1)
                    val changes = TaskActions.apply(app, setOf(id), TaskActions.Action.COMPLETE, expectedStamp = stamp)
                    if (changes.isNotEmpty()) {
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(app, R.string.widget_done, Toast.LENGTH_SHORT).show()
                        }
                        // The same post-commit hook as every other completion requests the refresh.
                        return@execute
                    }
                }
                HomeWidgets.refresh(app)
            } catch (e: Exception) {
                Log.e("YadkarWidgets", "Could not process widget update", e)
            } finally {
                pending.finish()
            }
        }
    }
    companion object {
        private val worker = Executors.newSingleThreadExecutor()
    }
}
