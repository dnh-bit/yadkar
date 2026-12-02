package ir.alirezaoudi.yadkar.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.ListView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import ir.alirezaoudi.yadkar.R

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.settings)
        val items = listOf(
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
                0 -> {
                    val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    startActivity(i)
                }
                1 -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                    }
                }
                2 -> {
                    try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
                    catch (_: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
                3 -> startActivity(Intent(this, ManageListsActivity::class.java).putExtra("mode","projects"))
                4 -> startActivity(Intent(this, ManageListsActivity::class.java).putExtra("mode","tags"))
                5 -> AlertDialog.Builder(this).setTitle(R.string.settings_about).setMessage(R.string.about_body)
                    .setPositiveButton("باشه", null).show()
            }
        }
        setContentView(lv)
    }
}
