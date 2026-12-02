package ir.alirezaoudi.yadkar.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Rebuilds alarms after boot, app update, clock/timezone change and after the user
 * grants the exact-alarm permission (Android 12+).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (!ReminderLogic.shouldRescheduleOnBoot(intent.action)) return
        runCatching {
            ReminderScheduler.createChannel(ctx)
            ReminderScheduler.rescheduleAll(ctx)
        }
    }
}
