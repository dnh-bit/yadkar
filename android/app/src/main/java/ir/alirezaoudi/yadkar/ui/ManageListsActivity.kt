package ir.alirezaoudi.yadkar.ui

import android.graphics.drawable.GradientDrawable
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
import ir.alirezaoudi.yadkar.data.SyncEngine
import ir.alirezaoudi.yadkar.data.TagColors

/**
 * Projects / tags manager. Names are derived from tasks, so "add" only explains
 * how a new name comes into existence; tapping an existing name renames every
 * task that uses it. The behaviour is the old one, wrapped in brand rows.
 *
 * Tags additionally carry a colour, so on that screen a tap opens the palette
 * ([TagColorSheet]) and the row shows the current colour as a swatch. Renaming moved to the long
 * press, because colour is the far more frequent action here.
 */
class ManageListsActivity : AppCompatActivity() {

    private lateinit var db: Db
    private lateinit var listView: ListView
    private val mode: String by lazy { intent.getStringExtra("mode") ?: "projects" }
    private var data: List<String> = emptyList()
    private var colors: Map<String, String> = emptyMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = Db(this)
        setContentView(R.layout.activity_manage_lists)

        findViewById<TextView>(R.id.tvListsTitle).text =
            getString(if (mode == "tags") R.string.tags_label else R.string.projects)
        findViewById<TextView>(R.id.tvListsHint).setText(
            if (mode == "tags") R.string.lists_tags_hint else R.string.lists_hint
        )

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
                val dot = v.findViewById<View>(R.id.nameColorDot)
                if (position < data.size) {
                    val name = data[position]
                    tv.text = name
                    tv.setTextColor(getColor(R.color.md_on_surface))
                    chevron.visibility = View.VISIBLE
                    if (mode == "tags") {
                        // A colourless tag shows a hollow ring, so "no colour" is a visible state
                        // rather than a swatch that simply is not there.
                        val color = TagColors.parse(colors[name])
                        dot.visibility = View.VISIBLE
                        dot.background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            if (color != null) {
                                setColor(color)
                            } else {
                                setColor(0x00000000)
                                setStroke(dp(1.5f), getColor(R.color.md_outline))
                            }
                        }
                    } else {
                        dot.visibility = View.GONE
                    }
                } else {
                    tv.text = "+ " + getString(R.string.add)
                    tv.setTextColor(getColor(R.color.md_primary))
                    chevron.visibility = View.GONE
                    dot.visibility = View.GONE
                }
                return v
            }
        }
        listView.setOnItemClickListener { _, _, pos, _ ->
            if (pos == data.size) onAdd() else onRowTap(data[pos])
        }
        listView.setOnItemLongClickListener { _, _, pos, _ ->
            if (pos < data.size) {
                onRename(data[pos])
                true
            } else {
                false
            }
        }
        supportFragmentManager.setFragmentResultListener(TagColorSheet.RESULT_KEY, this) { _, result ->
            onColorPicked(
                result.getString(TagColorSheet.ARG_TAG).orEmpty(),
                result.getString(TagColorSheet.ARG_COLOR)?.takeIf { TagColors.isValid(it) },
            )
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
        colors = db.tagColors()
        (listView.adapter as BaseAdapter).notifyDataSetChanged()
    }

    /** Tags open the palette; projects keep the rename dialog they always had. */
    private fun onRowTap(name: String) {
        if (mode != "tags") {
            onRename(name)
            return
        }
        TagColorSheet.newInstance(name, colors[name])
            .show(supportFragmentManager, "tag-color")
    }

    /**
     * Result of the palette. Registered in onCreate (not after show()) so a tap that lands after
     * the activity was recreated still saves.
     */
    private fun onColorPicked(tag: String, color: String?) {
        if (tag.isEmpty()) return
        if (color == null) db.clearTagColor(tag) else db.setTagColor(tag, color)
        refresh()
        // Colour changes are tiny; push right away so the server (and any agent reading it) sees
        // the same palette without waiting for the next full sync.
        SyncEngine.pushAsync(this)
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
                    // The colour belongs to the name, so it follows the rename instead of
                    // silently detaching from the tag the user just renamed.
                    if (mode == "tags") {
                        db.tagColor(old)?.let {
                            db.setTagColor(nv, it)
                            db.clearTagColor(old)
                        }
                    }
                    refresh()
                    SyncEngine.pushAsync(this)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
