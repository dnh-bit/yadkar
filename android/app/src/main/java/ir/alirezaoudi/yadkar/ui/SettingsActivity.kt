package ir.alirezaoudi.yadkar.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.appcompat.app.AppCompatActivity
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.AgentApi
import ir.alirezaoudi.yadkar.data.Backup
import ir.alirezaoudi.yadkar.data.Db
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.concurrent.thread

/**
 * Settings: grouped brand rows (reminders / lists / data / agent) plus an about card.
 * Row behaviour is unchanged from the old list-of-strings version — only the shell is new.
 */
class SettingsActivity : AppCompatActivity() {

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            val db = Db(this)
            val json = try {
                Backup.exportJson(db.allTasksForBackup())
            } finally {
                db.close()
            }
            contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            Toast.makeText(this, getString(R.string.backup_export_ok), Toast.LENGTH_SHORT).show()
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val text = contentResolver.openInputStream(uri)?.use { ins ->
                BufferedReader(InputStreamReader(ins, Charsets.UTF_8)).readText()
            } ?: return@registerForActivityResult
            runCatching { Backup.parseJson(text) }.onSuccess { res ->
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.backup_import_confirm_title)
                    .setMessage(getString(R.string.backup_import_confirm_body, res.tasks.size, res.sourceVersion))
                    .setPositiveButton(R.string.backup_restore) { _, _ ->
                        val db = Db(this)
                        try {
                            db.replaceAllTasks(res.tasks)
                        } finally {
                            db.close()
                        }
                        Toast.makeText(this, getString(R.string.backup_import_ok, res.tasks.size), Toast.LENGTH_LONG).show()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }.onFailure {
                Toast.makeText(this, getString(R.string.backup_import_fail), Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        findViewById<TextView>(R.id.tvVersion).text =
            getString(R.string.settings_version, Format.fa(appVersion()))

        val reminders = findViewById<LinearLayout>(R.id.groupReminders)
        row(reminders, R.drawable.ic_bell, R.string.reminder_health, R.string.settings_health_desc) {
            startActivity(Intent(this, ReminderHealthActivity::class.java))
        }
        row(reminders, R.drawable.ic_alarm, R.string.settings_notif, R.string.settings_notif_desc) {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        }
        row(reminders, R.drawable.ic_clock, R.string.settings_exact, R.string.settings_exact_desc) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                    )
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            }
        }
        row(reminders, R.drawable.ic_check, R.string.settings_battery, R.string.settings_battery_desc) {
            try {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }

        val lists = findViewById<LinearLayout>(R.id.groupLists)
        row(lists, R.drawable.ic_tasks, R.string.projects, R.string.settings_projects_desc) {
            startActivity(Intent(this, ManageListsActivity::class.java).putExtra("mode", "projects"))
        }
        row(lists, R.drawable.ic_tune, R.string.tags_label, R.string.settings_tags_desc) {
            startActivity(Intent(this, ManageListsActivity::class.java).putExtra("mode", "tags"))
        }

        val data = findViewById<LinearLayout>(R.id.groupData)
        row(data, R.drawable.ic_export, R.string.backup_export, R.string.settings_backup_export_desc) {
            exportLauncher.launch("yadkar-backup.json")
        }
        row(data, R.drawable.ic_import, R.string.backup_import, R.string.settings_backup_import_desc) {
            importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
        }
        row(data, R.drawable.ic_clock, R.string.backup_auto, R.string.settings_backup_auto_desc) {
            showAutoBackupDialog()
        }

        val agent = findViewById<LinearLayout>(R.id.groupAgent)
        row(agent, R.drawable.ic_key, R.string.agent_api, R.string.settings_agent_desc) {
            showAgentApiDialog()
        }

        findViewById<View>(R.id.btnAbout).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_about)
                .setMessage(R.string.about_body)
                .setPositiveButton(R.string.close, null)
                .show()
        }
    }

    private fun appVersion(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    }.getOrDefault("")

    private fun row(
        parent: LinearLayout,
        iconRes: Int,
        titleRes: Int,
        subtitleRes: Int,
        onClick: () -> Unit
    ) {
        val v = LayoutInflater.from(this).inflate(R.layout.item_setting_row, parent, false)
        v.findViewById<ImageView>(R.id.rowIcon).setImageResource(iconRes)
        v.findViewById<TextView>(R.id.rowTitle).setText(titleRes)
        v.findViewById<TextView>(R.id.rowSubtitle).apply {
            setText(subtitleRes)
            visibility = View.VISIBLE
        }
        v.setOnClickListener { onClick() }
        parent.addView(v)
    }

    private fun showAutoBackupDialog() {
        val prefs = getSharedPreferences("yadkar", MODE_PRIVATE)
        val cur = prefs.getString("auto_backup", "off") ?: "off"
        val keys = listOf("off", "daily", "weekly")
        val labels = arrayOf(
            getString(R.string.backup_auto_off),
            getString(R.string.backup_auto_daily),
            getString(R.string.backup_auto_weekly)
        )
        val sel = keys.indexOf(cur).coerceAtLeast(0)
        var picked = sel
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_auto)
            .setSingleChoiceItems(labels, sel) { _, w -> picked = w }
            .setPositiveButton(R.string.save) { _, _ ->
                prefs.edit().putString("auto_backup", keys[picked]).apply()
                Toast.makeText(this, labels[picked], Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAgentApiDialog() {
        val ctx = this
        val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }
        val cont = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }

        val urlInput = EditText(ctx).apply {
            hint = getString(R.string.agent_server_url_hint)
            setText(AgentApi.serverUrl(ctx))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        cont.addView(TextView(ctx).apply { text = getString(R.string.agent_server_url) })
        cont.addView(urlInput)

        val status = TextView(ctx).apply { textSize = 13f; setPadding(0, dp(8), 0, dp(4)) }
        val keyView = TextView(ctx).apply {
            textSize = 12f
            setPadding(0, dp(4), 0, dp(4))
            setTextIsSelectable(true)
        }
        cont.addView(status)
        cont.addView(keyView)

        var revealed = false
        fun refresh() {
            val has = AgentApi.isRegistered(ctx)
            status.text = getString(R.string.agent_status) + ": " +
                if (has) getString(R.string.agent_registered) else getString(R.string.agent_not_registered)
            val k = AgentApi.apiKey(ctx)
            keyView.text = if (!has) getString(R.string.agent_no_key)
            else getString(R.string.agent_key_label) + ": " +
                if (revealed) k else (AgentApi.prefix(ctx).ifBlank { k.take(12) } + "••••••••")
        }
        refresh()

        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        fun addAction(label: Int, fn: () -> Unit) {
            val b = com.google.android.material.button.MaterialButton(ctx).apply {
                setText(label)
                setOnClickListener { fn() }
            }
            actions.addView(b)
        }
        addAction(R.string.agent_show) { revealed = !revealed; refresh() }
        addAction(R.string.agent_copy) {
            val k = AgentApi.apiKey(ctx)
            if (k.isBlank()) Toast.makeText(ctx, R.string.agent_no_key, Toast.LENGTH_SHORT).show()
            else {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("yadkar_api_key", k))
                Toast.makeText(ctx, R.string.agent_copied, Toast.LENGTH_SHORT).show()
            }
        }
        addAction(R.string.agent_register) {
            val base = urlInput.text.toString().trim().trimEnd('/')
            if (base.isBlank()) {
                Toast.makeText(ctx, R.string.agent_server_url_hint, Toast.LENGTH_SHORT).show()
                return@addAction
            }
            AgentApi.setServerUrl(ctx, base)
            Toast.makeText(ctx, R.string.agent_registering, Toast.LENGTH_SHORT).show()
            thread {
                runCatching { AgentApi.bootstrap(ctx, base) }
                    .onSuccess { r ->
                        AgentApi.saveKey(ctx, r)
                        runOnUiThread {
                            revealed = true
                            refresh()
                            MaterialAlertDialogBuilder(ctx)
                                .setTitle(R.string.agent_key_created)
                                .setMessage(r.apiKey)
                                .setPositiveButton(R.string.agent_copy) { _, _ ->
                                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("yadkar_api_key", r.apiKey))
                                    Toast.makeText(ctx, R.string.agent_copied, Toast.LENGTH_SHORT).show()
                                }
                                .setNegativeButton(R.string.cancel, null)
                                .show()
                        }
                    }
                    .onFailure { e ->
                        runOnUiThread {
                            Toast.makeText(
                                ctx,
                                getString(R.string.agent_error) + ": " + (e.message ?: ""),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }
        }
        addAction(R.string.agent_new_key) {
            val base = urlInput.text.toString().trim().trimEnd('/')
            val oldKey = AgentApi.apiKey(ctx)
            val oldId = AgentApi.keyId(ctx)
            if (base.isBlank()) {
                Toast.makeText(ctx, R.string.agent_server_url_hint, Toast.LENGTH_SHORT).show()
                return@addAction
            }
            Toast.makeText(ctx, R.string.agent_registering, Toast.LENGTH_SHORT).show()
            thread {
                runCatching {
                    val r = AgentApi.bootstrap(ctx, base)
                    if (oldKey.isNotBlank() && oldId.isNotBlank()) {
                        runCatching { AgentApi.revoke(ctx, base, oldKey, oldId) }
                    }
                    r
                }.onSuccess { r ->
                    AgentApi.saveKey(ctx, r)
                    runOnUiThread {
                        revealed = true
                        refresh()
                        MaterialAlertDialogBuilder(ctx)
                            .setTitle(R.string.agent_key_created)
                            .setMessage(r.apiKey)
                            .setPositiveButton(R.string.agent_copy) { _, _ ->
                                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("yadkar_api_key", r.apiKey))
                                Toast.makeText(ctx, R.string.agent_copied, Toast.LENGTH_SHORT).show()
                            }
                            .setNegativeButton(R.string.cancel, null)
                            .show()
                    }
                }.onFailure { e ->
                    runOnUiThread {
                        Toast.makeText(
                            ctx,
                            getString(R.string.agent_error) + ": " + (e.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
        addAction(R.string.agent_revoke) {
            val base = urlInput.text.toString().trim().trimEnd('/')
            val k = AgentApi.apiKey(ctx)
            val id = AgentApi.keyId(ctx)
            if (k.isBlank() || id.isBlank()) {
                Toast.makeText(ctx, R.string.agent_no_key, Toast.LENGTH_SHORT).show()
                return@addAction
            }
            thread {
                val ok = runCatching { AgentApi.revoke(ctx, base, k, id) }.getOrDefault(false)
                runOnUiThread {
                    if (ok) {
                        AgentApi.clearKey(ctx)
                        refresh()
                        Toast.makeText(ctx, R.string.agent_revoked, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(ctx, R.string.agent_error, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        cont.addView(actions)

        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.agent_api)
            .setView(cont)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                AgentApi.setServerUrl(ctx, urlInput.text.toString())
                Toast.makeText(ctx, R.string.agent_saved, Toast.LENGTH_SHORT).show()
            }
            .show()
    }
}
