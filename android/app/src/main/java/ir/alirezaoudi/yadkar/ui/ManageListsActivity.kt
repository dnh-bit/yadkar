package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.appcompat.app.AppCompatActivity
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db

/**
 * Projects / tags manager. Names are derived from tasks, so "add" only explains
 * how a new name comes into existence; tapping an existing name renames every
 * task that uses it. The behaviour is the old one, wrapped in brand rows.
 */
class ManageListsActivity : AppCompatActivity() {

    private lateinit var db: Db
    private lateinit var listView: ListView
    private val mode: String by lazy { intent.getStringExtra("mode") ?: "projects" }
    private var data: List<String> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = Db(this)
        setContentView(R.layout.activity_manage_lists)

        findViewById<TextView>(R.id.tvListsTitle).text =
            getString(if (mode == "tags") R.string.tags_label else R.string.projects)

        listView = findViewById(R.id.listNames)
        listView.adapter = object : BaseAdapter() {
            override fun getCount(): Int = data.size + 1
            override fun getItem(position: Int): Any = if (position < data.size) data[position] else ""
            override fun getItemId(position: Int): Long = position.toLong()
            override fun isEnabled(position: Int): Boolean = true

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: LayoutInflater.from(this@ManageListsActivity)
                    .inflate(R.layout.item_list_name, parent, false)
                val tv = v.findViewById<TextView>(R.id.nameText)
                val chevron = v.findViewById<View>(R.id.nameChevron)
                if (position < data.size) {
                    tv.text = data[position]
                    tv.setTextColor(getColor(R.color.md_on_surface))
                    chevron.visibility = View.VISIBLE
                } else {
                    tv.text = "+ " + getString(R.string.add)
                    tv.setTextColor(getColor(R.color.md_primary))
                    chevron.visibility = View.GONE
                }
                return v
            }
        }
        listView.setOnItemClickListener { _, _, pos, _ ->
            if (pos == data.size) onAdd() else onRename(data[pos])
        }
        refresh()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::db.isInitialized) db.close()
    }

    private fun items(): List<String> {
        val all = db.query("deleted=0")
        return if (mode == "tags") {
            all.flatMap { it.tags }.distinct().sorted()
        } else {
            all.map { it.project }.distinct().sorted()
        }
    }

    private fun refresh() {
        data = items()
        (listView.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private fun onAdd() {
        val et = EditText(this)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.add)
            .setView(et)
            .setPositiveButton(R.string.save) { _, _ ->
                if (et.text.toString().trim().isNotEmpty()) {
                    Toast.makeText(
                        this,
                        if (mode == "projects") R.string.lists_add_project_hint else R.string.lists_add_tag_hint,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun onRename(old: String) {
        val et = EditText(this).apply {
            setText(old)
            setSelection(old.length)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rename)
            .setView(et)
            .setPositiveButton(R.string.save) { _, _ ->
                val nv = et.text.toString().trim()
                if (nv.isNotEmpty() && nv != old) {
                    val tasks = db.query("deleted=0")
                    for (t in tasks) {
                        if (mode == "projects" && t.project == old) db.updateTask(t.copy(project = nv))
                        if (mode == "tags" && old in t.tags) {
                            db.updateTask(t.copy(tags = t.tags.map { if (it == old) nv else it }))
                        }
                    }
                    refresh()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
