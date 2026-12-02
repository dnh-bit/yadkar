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
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.AgentApi
import ir.alirezaoudi.yadkar.data.Backup
import ir.alirezaoudi.yadkar.data.Db
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.concurrent.thread

class SettingsActivity : AppCompatActivity() {
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        val db = Db(this)
        val json = Backup.exportJson(db.allTasksForBackup())
        contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        Toast.makeText(this, getString(R.string.backup_export_ok), Toast.LENGTH_SHORT).show()
    }
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val text = contentResolver.openInputStream(uri)?.use { ins ->
            BufferedReader(InputStreamReader(ins, Charsets.UTF_8)).readText()
        } ?: return@registerForActivityResult
        runCatching { Backup.parseJson(text) }.onSuccess { res ->
            AlertDialog.Builder(this)
                .setTitle(R.string.backup_import_confirm_title)
                .setMessage(getString(R.string.backup_import_confirm_body, res.tasks.size, res.sourceVersion))
                .setPositiveButton(R.string.backup_restore) { _, _ ->
                    Db(this).replaceAllTasks(res.tasks)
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
        title = getString(R.string.settings)
        val entries = listOf(
            Entry(getString(R.string.reminder_health)) {
                startActivity(Intent(this, ReminderHealthActivity::class.java))
            },
            Entry(getString(R.string.backup_export)) { exportLauncher.launch("yadkar-backup.json") },
            Entry(getString(R.string.backup_import)) { importLauncher.launch(arrayOf("application/json", "text/*", "*/*")) },
            Entry(getString(R.string.backup_auto)) { showAutoBackupDialog() },
            Entry(getString(R.string.agent_api)) { showAgentApiDialog() },
            Entry(getString(R.string.settings_notif)) {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            },
            Entry(getString(R.string.settings_exact)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try {
                        startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                        )
                    } catch (_: Exception) {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    }
                }
            },
            Entry(getString(R.string.settings_battery)) {
                try {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                    )
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            },
            Entry(getString(R.string.manage_lists) + " - " + getString(R.string.projects)) {
                startActivity(Intent(this, ManageListsActivity::class.java).putExtra("mode", "projects"))
            },
            Entry(getString(R.string.manage_lists) + " - " + getString(R.string.tags_label)) {
                startActivity(Intent(this, ManageListsActivity::class.java).putExtra("mode", "tags"))
            },
            Entry(getString(R.string.settings_about)) {
                AlertDialog.Builder(this).setTitle(R.string.settings_about).setMessage(R.string.about_body)
                    .setPositiveButton("باشه", null).show()
            }
        )
        val lv = ListView(this)
        lv.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, entries.map { it.label })
        lv.setOnItemClickListener { _, _, pos, _ -> entries.getOrNull(pos)?.onClick?.invoke() }
        setContentView(lv)
    }

    private class Entry(val label: String, val onClick: () -> Unit)

    private fun showAutoBackupDialog() {
        val prefs = getSharedPreferences("yadkar", MODE_PRIVATE)
        val cur = prefs.getString("auto_backup", "off") ?: "off"
        val keys = listOf("off", "daily", "weekly")
        val labels = arrayOf(getString(R.string.backup_auto_off), getString(R.string.backup_auto_daily), getString(R.string.backup_auto_weekly))
        var sel = keys.indexOf(cur).coerceAtLeast(0)
        AlertDialog.Builder(this).setTitle(R.string.backup_auto).setSingleChoiceItems(labels, sel) { _, w -> sel = w }
            .setPositiveButton(R.string.save) { _, _ ->
                prefs.edit().putString("auto_backup", keys[sel]).apply()
                Toast.makeText(this, labels[sel], Toast.LENGTH_SHORT).show()
            }.setNegativeButton(R.string.cancel, null).show()
    }

    private fun showAgentApiDialog() {
        val ctx = this
        val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }
        val cont = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(4)) }

        val urlInput = EditText(ctx).apply {
            hint = getString(R.string.agent_server_url_hint)
            setText(AgentApi.serverUrl(ctx))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        cont.addView(TextView(ctx).apply { text = getString(R.string.agent_server_url) })
        cont.addView(urlInput)

        val status = TextView(ctx).apply { textSize = 13f; setPadding(0, dp(8), 0, dp(4)) }
        val keyView = TextView(ctx).apply {
            textSize = 12f; setPadding(0, dp(4), 0, dp(4))
            setTextIsSelectable(true)
        }
        cont.addView(status)
        cont.addView(keyView)

        var revealed = false
        fun refresh() {
            val has = AgentApi.isRegistered(ctx)
            status.text = getString(R.string.agent_status) + ": " + if (has) getString(R.string.agent_registered) else getString(R.string.agent_not_registered)
            val k = AgentApi.apiKey(ctx)
            keyView.text = if (!has) getString(R.string.agent_no_key)
            else getString(R.string.agent_key_label) + ": " + if (revealed) k else (AgentApi.prefix(ctx).ifBlank { k.take(12) } + "••••••••")
        }
        refresh()

        val dlg = AlertDialog.Builder(ctx)
            .setTitle(R.string.agent_api)
            .setView(cont)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .create()

        dlg.setOnShowListener {
            // extra actions as neutral + custom buttons via list is clunky; use three buttons
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).text = getString(R.string.save)
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                AgentApi.setServerUrl(ctx, urlInput.text.toString())
                Toast.makeText(ctx, R.string.agent_saved, Toast.LENGTH_SHORT).show()
            }
            dlg.getButton(AlertDialog.BUTTON_NEGATIVE).text = getString(R.string.cancel)
        }

        // action buttons row below
        val actions = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, 0) }
        fun addAction(label: Int, fn: () -> Unit) {
            val b = android.widget.Button(ctx).apply { text = getString(label); setOnClickListener { fn() } }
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
            if (base.isBlank()) { Toast.makeText(ctx, R.string.agent_server_url_hint, Toast.LENGTH_SHORT).show(); return@addAction }
            AgentApi.setServerUrl(ctx, base)
            Toast.makeText(ctx, R.string.agent_registering, Toast.LENGTH_SHORT).show()
            thread {
                runCatching { AgentApi.bootstrap(ctx, base) }
                    .onSuccess { r ->
                        AgentApi.saveKey(ctx, r)
                        runOnUiThread {
                            revealed = true
                            refresh()
                            AlertDialog.Builder(ctx).setTitle(R.string.agent_key_created).setMessage(r.apiKey)
                                .setPositiveButton(R.string.agent_copy) { _, _ ->
                                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("yadkar_api_key", r.apiKey))
                                    Toast.makeText(ctx, R.string.agent_copied, Toast.LENGTH_SHORT).show()
                                }.setNegativeButton(R.string.cancel, null).show()
                        }
                    }
                    .onFailure { e ->
                        runOnUiThread { Toast.makeText(ctx, getString(R.string.agent_error) + ": " + (e.message ?: ""), Toast.LENGTH_LONG).show() }
                    }
            }
        }
        addAction(R.string.agent_new_key) {
            val base = urlInput.text.toString().trim().trimEnd('/')
            val oldKey = AgentApi.apiKey(ctx); val oldId = AgentApi.keyId(ctx)
            if (base.isBlank()) { Toast.makeText(ctx, R.string.agent_server_url_hint, Toast.LENGTH_SHORT).show(); return@addAction }
            Toast.makeText(ctx, R.string.agent_registering, Toast.LENGTH_SHORT).show()
            thread {
                runCatching {
                    val r = AgentApi.bootstrap(ctx, base)
                    if (oldKey.isNotBlank() && oldId.isNotBlank()) runCatching { AgentApi.revoke(ctx, base, oldKey, oldId) }
                    r
                }.onSuccess { r ->
                    AgentApi.saveKey(ctx, r)
                    runOnUiThread {
                        revealed = true; refresh()
                        AlertDialog.Builder(ctx).setTitle(R.string.agent_key_created).setMessage(r.apiKey)
                            .setPositiveButton(R.string.agent_copy) { _, _ ->
                                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("yadkar_api_key", r.apiKey))
                                Toast.makeText(ctx, R.string.agent_copied, Toast.LENGTH_SHORT).show()
                            }.setNegativeButton(R.string.cancel, null).show()
                    }
                }.onFailure { e -> runOnUiThread { Toast.makeText(ctx, getString(R.string.agent_error) + ": " + (e.message ?: ""), Toast.LENGTH_LONG).show() } }
            }
        }
        addAction(R.string.agent_revoke) {
            val base = urlInput.text.toString().trim().trimEnd('/')
            val k = AgentApi.apiKey(ctx); val id = AgentApi.keyId(ctx)
            if (k.isBlank() || id.isBlank()) { Toast.makeText(ctx, R.string.agent_no_key, Toast.LENGTH_SHORT).show(); return@addAction }
            thread {
                val ok = runCatching { AgentApi.revoke(ctx, base, k, id) }.getOrDefault(false)
                runOnUiThread {
                    if (ok) { AgentApi.clearKey(ctx); refresh(); Toast.makeText(ctx, R.string.agent_revoked, Toast.LENGTH_SHORT).show() }
                    else Toast.makeText(ctx, R.string.agent_error, Toast.LENGTH_LONG).show()
                }
            }
        }

        cont.addView(actions)
        dlg.show()
    }
}
