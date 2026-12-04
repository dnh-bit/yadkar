package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.chip.ChipGroup
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.ui.TagColorGrid
import org.junit.Test

/**
 * Tag colours: the same cards in both themes, the «برچسب‌ها» manager with its swatches, and the
 * palette sheet.
 *
 * The point of the light/dark pair is the contrast rule: every chip has to stay readable, so a
 * yellow tag must not turn into white text on a pale yellow pill.
 */
class TagColorScreensTest : ScreenshotTestBase() {

    /** Cards with coloured tags, in the light theme. */
    @Test
    fun tags_colors_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shot("tags_colors_light", ScreenFiller.cardColumn(context, Samples.coloredTagTasks(now), Samples.tagColors))
    }

    /** The same cards with values-night in effect. */
    @Test
    fun tags_colors_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotDark("tags_colors_dark") {
            ScreenFiller.cardColumn(context, Samples.coloredTagTasks(now), Samples.tagColors)
        }
    }

    /** The palette sheet: swatch grid, the «بدون رنگ» row and the live chip preview. */
    @Test
    fun tag_color_picker_light() {
        assumeEnabled()
        shot("tag_color_picker_light", pickerSheet("درس", "#2563EB"))
    }

    @Test
    fun tag_color_picker_dark() {
        assumeEnabled()
        shotDark("tag_color_picker_dark") { pickerSheet("درس", "#2563EB") }
    }

    /** The tag manager, where a tap opens the palette. */
    @Test
    fun tag_manager_light() {
        assumeEnabled()
        val tags: List<Pair<String, String?>> =
            Samples.tagColors.entries.map { it.key to it.value } + ("بدون‌رنگ" to null)
        shot("tag_manager_light", ScreenFiller.tagColorsScreen(inflate(R.layout.activity_manage_lists), tags))
    }

    /**
     * The sheet layout, filled exactly as [ir.alirezaoudi.yadkar.ui.TagColorSheet] fills it, but
     * inflated directly: LayoutLib cannot run a BottomSheetDialogFragment.
     */
    private fun pickerSheet(tag: String, current: String?): View {
        val root = inflate<View>(R.layout.sheet_tag_color, matchHeight = false)
        root.setBackgroundColor(ContextCompat.getColor(context, R.color.md_surface))
        root.findViewById<TextView>(R.id.tvColorTitle).text =
            context.getString(R.string.tag_color_title, tag)
        root.findViewById<View>(R.id.ivNoColorCheck).visibility =
            if (current == null) View.VISIBLE else View.INVISIBLE
        TagColorGrid.previewChip(context, root.findViewById<ChipGroup>(R.id.previewGroup), tag, current)
        TagColorGrid.fill(root.findViewById<GridLayout>(R.id.swatchGrid), current) { }
        return root
    }
}
