package ir.alirezaoudi.yadkar.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Backup
import ir.alirezaoudi.yadkar.data.Db
import java.io.BufferedReader
import java.io.InputStreamReader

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
        val items = listOf(
            getString(R.string.backup_export),
            getString(R.string.backup_import),
            getString(R.string.backup_auto),
            getString(R.string.settings_notif),
            getString(R.string.settings_exact),
            getString(R.string.settings_battery),
            getString(R.string.manage_lists) + " - " + getString(R.string.projects),
            getString(R.string.manage_lists) + " - " + getString(R.string.tags_label),
            getString(R.string.settings_about)
        )
        val lv = ListView(this)
        lv.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, items)
        lv.setOnItemClickListener { _, _, pos, _ ->
            when (pos) {
                0 -> exportLauncher.launch("yadkar-backup.json")
                1 -> importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                2 -> showAutoBackupDialog()
                3 -> startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                4 -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                5 -> try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
                     catch (_: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                6 -> startActivity(Intent(this, ManageListsActivity::class.java).putExtra("mode","projects"))
                7 -> startActivity(Intent(this, ManageListsActivity::class.java).putExtra("mode","tags"))
                8 -> AlertDialog.Builder(this).setTitle(R.string.settings_about).setMessage(R.string.about_body)
                    .setPositiveButton("باشه", null).show()
            }
        }
        setContentView(lv)
    }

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
}

