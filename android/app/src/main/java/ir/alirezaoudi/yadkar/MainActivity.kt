package ir.alirezaoudi.yadkar

import android.Manifest
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import ir.alirezaoudi.yadkar.data.AutoBackup
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler
import ir.alirezaoudi.yadkar.ui.CalendarFragment
import ir.alirezaoudi.yadkar.ui.EditTaskSheet
import ir.alirezaoudi.yadkar.ui.StatsFragment
import ir.alirezaoudi.yadkar.ui.TaskActions
import ir.alirezaoudi.yadkar.ui.TasksFragment
import ir.alirezaoudi.yadkar.ui.ThemedActivity

class MainActivity : ThemedActivity(), EditTaskSheet.Parent, EditTaskSheet.UndoHost {
    private lateinit var pager: ViewPager2
    private lateinit var bottomNav: BottomNavigationView
    private val REQ_NOTIF = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ReminderScheduler.createChannel(this)
        setContentView(R.layout.activity_main)
        requestNotificationPermissionIfNeeded()
        maybeShowBatteryHint()
        maybeAutoRegisterAgent()

        pager = findViewById(R.id.pager)
        bottomNav = findViewById(R.id.bottomNav)
        val fab = findViewById<FloatingActionButton>(R.id.fab)

        pager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = 4
            override fun createFragment(pos: Int): Fragment = when (pos) {
                0 -> TasksFragment.newInstance("all")
                1 -> TasksFragment.newInstance("today")
                2 -> CalendarFragment()
                else -> StatsFragment()
            }
        }
        pager.isUserInputEnabled = false
        pager.offscreenPageLimit = 3

        bottomNav.setOnItemSelectedListener { item ->
            pager.currentItem = when (item.itemId) {
                R.id.nav_tasks -> 0
                R.id.nav_today -> 1
                R.id.nav_calendar -> 2
                else -> 3
            }
            true
        }

        fab.setOnClickListener { EditTaskSheet().show(supportFragmentManager, "edit") }
        handleNotificationIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    /** Tapping a reminder opens the task that fired instead of just the app. */
    private fun handleNotificationIntent(intent: Intent?) {
        val i = intent ?: return
        if (i.action == ir.alirezaoudi.yadkar.widget.HomeWidgets.ADD) {
            i.action = null
            pager.post {
                if (!isFinishing && !isDestroyed && !supportFragmentManager.isStateSaved &&
                    supportFragmentManager.findFragmentByTag("edit") == null) {
                    EditTaskSheet().show(supportFragmentManager, "edit")
                }
            }
            return
        }
        val id = i.getLongExtra(ir.alirezaoudi.yadkar.reminder.ReminderLogic.EXTRA_TASK_ID, 0L)
        if (id <= 0L) return
        i.removeExtra(ir.alirezaoudi.yadkar.reminder.ReminderLogic.EXTRA_TASK_ID)
        pager.setCurrentItem(0, false)
        bottomNav.selectedItemId = R.id.nav_tasks
        pager.post {
            if (isFinishing || isDestroyed) return@post
            if (supportFragmentManager.findFragmentByTag("edit") != null) return@post
            EditTaskSheet.newInstance(id).show(supportFragmentManager, "edit")
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) {
            AutoBackup.maybeRun(applicationContext)
        }
        // Notification actions (done/snooze) write to the DB while the app is in background.
        if (::pager.isInitialized) onSaved()
        syncQuietly()
    }

    /**
     * Pull/push in the background when the agent key exists. The throttle keeps this cheap on
     * every resume, and a pull that changed rows refreshes the visible lists in place.
     */
    private fun syncQuietly() {
        if (!ir.alirezaoudi.yadkar.data.AgentApi.isRegistered(this)) return
        ir.alirezaoudi.yadkar.data.SyncEngine.syncThrottled(this) {
            runOnUiThread { if (!isFinishing && !isDestroyed) onSaved() }
        }
    }

    /**
     * A deletion is undoable from the screen that still has a list to show. The sheet hands the task
     * over before it dismisses, so the Snackbar survives the dismissal.
     */
    override fun onTaskDeleted(task: Task) {
        val root = findViewById<View>(R.id.root) ?: return
        Snackbar.make(root, getString(R.string.task_deleted), Snackbar.LENGTH_LONG)
            .setAction(R.string.undo) {
                TaskActions.undoDelete(this, task)
                onSaved()
            }
            .show()
    }

    override fun onSaved() {
        // FragmentManager order is not the pager order, especially after a theme change.
        supportFragmentManager.fragments.filter { it.view != null }.forEach {
            when (it) {
                is TasksFragment -> it.reload()
                is CalendarFragment -> it.reload()
                is StatsFragment -> it.reload()
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (granted) return
        val prefs = getSharedPreferences("yadkar", MODE_PRIVATE)
        // Ask once per install; afterwards the reminder-health screen offers a fix button.
        if (prefs.getBoolean("notif_perm_asked", false)) return
        prefs.edit().putBoolean("notif_perm_asked", true).apply()
        ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF && grantResults.isNotEmpty() && grantResults[0] != PackageManager.PERMISSION_GRANTED) {
            MaterialAlertDialogBuilder(this)
                .setMessage(R.string.notif_perm_denied)
                .setPositiveButton(R.string.open_settings) { _, _ ->
                    val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    startActivity(i)
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun maybeShowBatteryHint() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        val prefs = getSharedPreferences("yadkar", MODE_PRIVATE)
        if (prefs.getBoolean("battery_hint_shown", false)) return
        prefs.edit().putBoolean("battery_hint_shown", true).apply()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.battery_hint_title)
            .setMessage(R.string.battery_hint_body)
            .setPositiveButton(R.string.open_settings) { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun maybeAutoRegisterAgent() {
        val base = ir.alirezaoudi.yadkar.data.AgentApi.serverUrl(this)
        if (base.isBlank()) return
        if (ir.alirezaoudi.yadkar.data.AgentApi.isRegistered(this)) return
        val prefs = getSharedPreferences("yadkar", MODE_PRIVATE)
        if (prefs.getBoolean("agent_auto_tried", false)) return
        prefs.edit().putBoolean("agent_auto_tried", true).apply()
        kotlin.concurrent.thread {
            runCatching { ir.alirezaoudi.yadkar.data.AgentApi.bootstrap(this, base) }
                .onSuccess { r ->
                    if (!ir.alirezaoudi.yadkar.data.AgentApi.saveKey(this, base, r)) return@onSuccess
                    ir.alirezaoudi.yadkar.data.SyncEngine.syncAsync(this) {
                        runOnUiThread { if (!isFinishing && !isDestroyed) onSaved() }
                    }
                }
        }
    }
}
