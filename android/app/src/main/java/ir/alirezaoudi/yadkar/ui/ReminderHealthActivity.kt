package ir.alirezaoudi.yadkar.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.Jalali
import ir.alirezaoudi.yadkar.reminder.ReminderLogic
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler
import java.util.Calendar
import java.util.Locale

/**
 * "Reminder health": live proof on the device that notifications, exact alarms and
 * battery exemption are in place, plus a list of the alarms the app has scheduled.
 */
class ReminderHealthActivity : ThemedActivity() {
    private var lastExact = false

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reminder_health)
        title = getString(R.string.reminder_health)

        findViewById<MaterialButton>(R.id.btnNotifFix).setOnClickListener { fixNotifications() }
        findViewById<MaterialButton>(R.id.btnExactFix).setOnClickListener { fixExactAlarms() }
        findViewById<MaterialButton>(R.id.btnBatteryFix).setOnClickListener { fixBattery() }

        findViewById<MaterialButton>(R.id.btnTestNotification).setOnClickListener {
            val task = ReminderLogic.testTask(System.currentTimeMillis(), 0)
            val sent = ReminderScheduler.notifyNow(this, task)
            Toast.makeText(
                this,
                if (sent) R.string.health_test_notification_sent else R.string.health_test_notification_blocked,
                Toast.LENGTH_LONG
            ).show()
        }

        findViewById<MaterialButton>(R.id.btnTestReminder).text = Format.fa(getString(R.string.health_test_reminder))
        findViewById<MaterialButton>(R.id.btnTestReminder).setOnClickListener {
            if (!ReminderScheduler.notificationsEnabled(this)) {
                Toast.makeText(this, R.string.health_test_notification_blocked, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val at = System.currentTimeMillis() + 60_000L
            ReminderScheduler.scheduleAt(this, ReminderLogic.TEST_TASK_ID, at)
            Toast.makeText(this, Format.fa(getString(R.string.health_test_reminder_scheduled)), Toast.LENGTH_LONG).show()
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        val exact = ReminderScheduler.canExactAlarms(this)
        // Coming back from the system screen where the user just granted exact alarms: rebuild everything.
        if (exact && !lastExact) ReminderScheduler.rescheduleAll(this)
        lastExact = exact
        refresh()
    }

    private fun refresh() {
        val notifOk = ReminderScheduler.notificationsEnabled(this)
        setStatus(findViewById(R.id.tvNotifStatus), notifOk, getString(notifStatusRes()))
        findViewById<MaterialButton>(R.id.btnNotifFix).visibility = if (notifOk) View.GONE else View.VISIBLE

        val exactOk = ReminderScheduler.canExactAlarms(this)
        setStatus(
            findViewById(R.id.tvExactStatus),
            exactOk,
            getString(if (exactOk) R.string.health_exact_on else R.string.health_exact_off)
        )
        findViewById<MaterialButton>(R.id.btnExactFix).visibility =
            if (exactOk || Build.VERSION.SDK_INT < 31) View.GONE else View.VISIBLE

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val batteryOk = pm.isIgnoringBatteryOptimizations(packageName)
        setStatus(
            findViewById(R.id.tvBatteryStatus),
            batteryOk,
            getString(if (batteryOk) R.string.health_battery_on else R.string.health_battery_off)
        )
        findViewById<MaterialButton>(R.id.btnBatteryFix).visibility = if (batteryOk) View.GONE else View.VISIBLE

        renderAlarms()
    }

    private fun notifStatusRes(): Int {
        if (!ReminderScheduler.canPostNotifications(this)) return R.string.health_notif_off_perm
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return R.string.health_notif_off_disabled
        if (!ReminderScheduler.channelEnabled(this)) return R.string.health_notif_off_channel
        return R.string.health_notif_on
    }

    private fun setStatus(tv: TextView, ok: Boolean, text: String) {
        tv.text = text
        tv.setTextColor(ContextCompat.getColor(this, if (ok) R.color.status_ok else R.color.status_warn))
    }

    private fun renderAlarms() {
        val container = findViewById<LinearLayout>(R.id.layoutAlarms)
        container.removeAllViews()
        val db = Db(this)
        val tasks = try {
            db.query("1=1", null, "id ASC")
        } finally {
            db.close()
        }
        val now = System.currentTimeMillis()
        val settings = ir.alirezaoudi.yadkar.reminder.NagSettings.load(this)
        findViewById<TextView>(R.id.nagStatus).text = getString(R.string.nag_status,
            getString(if (settings.enabled) R.string.nag_on else R.string.nag_off),
            Format.fa(settings.minutes), Format.fa(settings.limit))
        val upcoming = ReminderScheduler.pending(this, tasks, now)
        findViewById<TextView>(R.id.tvAlarmsEmpty).visibility =
            if (upcoming.isEmpty()) View.VISIBLE else View.GONE
        for ((task, at, number) in upcoming) {
            val row = layoutInflater.inflate(R.layout.item_alarm_row, container, false)
            row.findViewById<TextView>(R.id.alarmTitle).text = task.title
            val prefix = if (number > 0) ReminderScheduler.repeatLabel(this, number, settings.limit) + "\n" else ""
            row.findViewById<TextView>(R.id.alarmWhen).text = prefix + formatAlarm(at, now)
            container.addView(row)
        }
    }

    private fun formatAlarm(at: Long, now: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = at }
        val j = Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        val dow = c.get(Calendar.DAY_OF_WEEK)
        val weekday = Jalali.WEEKDAYS_FA[if (dow == Calendar.SATURDAY) 0 else dow]
        val clock = String.format(Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
        val date = "$weekday ${fa(j[2])} ${Jalali.MONTHS_FA[j[1] - 1]}، ${fa(clock)}"
        val delay = ReminderLogic.relativeDelay(at, now)
        val relative = when (delay.unit) {
            ReminderLogic.RelativeUnit.MINUTES -> getString(R.string.health_in_minutes, fa(delay.value))
            ReminderLogic.RelativeUnit.HOURS -> getString(R.string.health_in_hours, fa(delay.value))
            ReminderLogic.RelativeUnit.DAYS -> getString(R.string.health_in_days, fa(delay.value))
        }
        return "$date · $relative"
    }

    private fun fa(value: Any): String = Format.fa(value.toString())

    private fun fixNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !ReminderScheduler.canPostNotifications(this)) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
            return
        }
        if (Build.VERSION.SDK_INT >= 26) {
            startActivity(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, ReminderScheduler.CHANNEL_ID)
            )
        }
    }

    private fun fixExactAlarms() {
        if (Build.VERSION.SDK_INT < 31) return
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
            )
        } catch (_: Exception) {
            openAppDetails()
        }
    }

    private fun fixBattery() {
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun openAppDetails() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        )
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
