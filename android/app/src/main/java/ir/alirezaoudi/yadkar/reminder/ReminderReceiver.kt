package ir.alirezaoudi.yadkar.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ir.alirezaoudi.yadkar.data.Db

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra("taskId", -1)
        if (id == -1L) return
        val task = Db(ctx).getTask(id) ?: return
        if (task.done || task.deleted) return
        ReminderScheduler.notifyNow(ctx, task)
    }
}
