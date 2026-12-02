package ir.alirezaoudi.yadkar.ui

import android.app.AlertDialog
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Db

class ManageListsActivity : AppCompatActivity() {
    private lateinit var db: Db
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = Db(this)
        val listView = ListView(this)
        val mode = intent.getStringExtra("mode") ?: "projects"
        title = if (mode=="tags") getString(R.string.tags_label) else getString(R.string.projects)

        fun items(): MutableList<String> {
            val all = db.query("deleted=0")
            return if (mode=="tags") all.flatMap { it.tags }.distinct().sorted().toMutableList()
            else all.map { it.project }.distinct().sorted().toMutableList()
        }

        fun refresh() {
            val data = items()
            listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, data + listOf("+ " + getString(R.string.add)))
            listView.setOnItemClickListener { _, _, pos, _ ->
                if (pos == data.size) {
                    val et = EditText(this)
                    AlertDialog.Builder(this).setTitle(R.string.add).setView(et)
                        .setPositiveButton(R.string.save) { _, _ ->
                            val v = et.text.toString().trim()
                            if (v.isNotEmpty()) {
                                if (mode=="projects") {
                                    // create a placeholder task? No. Projects/tags are derived from tasks. We'll rename by updating tasks; adding means just inform.
                                    Toast.makeText(this, "پروژه هنگام ذخیرهٔ تسک ایجاد می‌شود", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(this, "برچسب هنگام ذخیرهٔ تسک ایجاد می‌شود", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }.setNegativeButton(R.string.cancel, null).show()
                } else {
                    val old = data[pos]
                    val et = EditText(this).apply { setText(old) }
                    AlertDialog.Builder(this).setTitle(R.string.rename).setView(et)
                        .setPositiveButton(R.string.save) { _, _ ->
                            val nv = et.text.toString().trim()
                            if (nv.isNotEmpty() && nv != old) {
                                val tasks = db.query("deleted=0")
                                for (t in tasks) {
                                    if (mode=="projects" && t.project == old) db.updateTask(t.copy(project = nv))
                                    if (mode=="tags" && old in t.tags) db.updateTask(t.copy(tags = t.tags.map { if (it==old) nv else it }))
                                }
                                refresh()
                            }
                        }
                        .setNegativeButton(R.string.cancel, null).show()
                }
            }
        }
        refresh()
        setContentView(listView)
    }
}
