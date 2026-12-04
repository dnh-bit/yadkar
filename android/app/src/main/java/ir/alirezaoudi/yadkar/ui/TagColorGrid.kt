package ir.alirezaoudi.yadkar.ui

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import androidx.core.content.ContextCompat
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.TagColors

/**
 * Renders tag colours: the chip on a task card, the swatch grid in the palette, and the preview.
 *
 * Kept out of the adapter and the sheet so both use one code path — and so the visual harness can
 * build the palette for a screenshot without starting a Fragment (LayoutLib cannot).
 */
object TagColorGrid {

    /**
     * Colours one tag chip.
     *
     * `color == null` is a tag the user has not coloured: it keeps the neutral chip, because the
     * colour is an accent and a card should never look half-styled.
     */
    fun tintChip(chip: Chip, color: Int?, surface: Int, darkTheme: Boolean) {
        if (color == null) {
            val bg = ContextCompat.getColor(chip.context, R.color.priority_none_container)
            chip.chipBackgroundColor = ColorStateList.valueOf(bg)
            chip.setTextColor(ContextCompat.getColor(chip.context, R.color.priority_none))
            chip.chipStrokeColor = ColorStateList.valueOf(bg)
            chip.chipStrokeWidth = 0f
            return
        }
        val c = TagColors.chipColors(color, surface, darkTheme)
        chip.chipBackgroundColor = ColorStateList.valueOf(c.background)
        chip.setTextColor(c.foreground)
        // A hairline stroke in the tag colour keeps the chip from dissolving into the card when
        // the tint is very pale.
        chip.chipStrokeColor = ColorStateList.valueOf(TagColors.blend(c.background, c.foreground, 0.35f))
        chip.chipStrokeWidth = chip.resources.displayMetrics.density
    }

    /** A tag chip built from the shared layout, so the picker previews what a card shows. */
    fun chip(ctx: Context, tag: String, color: Int?, parent: ViewGroup? = null): Chip {
        val chip = LayoutInflater.from(ctx).inflate(R.layout.item_tag_chip, parent, false) as Chip
        chip.text = "#$tag"
        tintChip(chip, color, surfaceOf(ctx), isDark(ctx))
        return chip
    }

    /** Fills [grid] with one round swatch per palette colour; the current one gets a ring. */
    fun fill(grid: GridLayout, current: String?, sizeDp: Int = 44, gapDp: Int = 8, onPick: (String) -> Unit) {
        val ctx = grid.context
        grid.removeAllViews()
        val size = dp(ctx, sizeDp)
        val gap = dp(ctx, gapDp)
        for (color in TagColors.PALETTE) {
            val hex = TagColors.toHex(color)
            val ring = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
                // The chosen swatch gets a ring in the on-surface colour: it reads on white and on
                // near-black, unlike a white ring which would vanish on a light sheet.
                if (hex == current) {
                    setStroke(dp(ctx, 3), ContextCompat.getColor(ctx, R.color.md_on_surface))
                }
            }
            val swatch = View(ctx).apply {
                background = ring
                contentDescription = hex
                layoutParams = GridLayout.LayoutParams().apply {
                    width = size
                    height = size
                    setMargins(gap, gap, gap, gap)
                }
                setOnClickListener { onPick(hex) }
            }
            grid.addView(swatch)
        }
    }

    /** The chip preview inside the palette sheet. */
    fun previewChip(ctx: Context, group: ChipGroup, tag: String, hex: String?) {
        group.removeAllViews()
        group.addView(chip(ctx, tag, TagColors.parse(hex), group))
        group.visibility = ViewGroup.VISIBLE
    }

    /** The surface the card is drawn on — what a tint has to be legible against. */
    fun surfaceOf(ctx: Context): Int {
        val tv = TypedValue()
        if (ctx.theme.resolveAttribute(com.google.android.material.R.attr.colorSurface, tv, true)) {
            // `data` holds a literal colour; a resource-backed attr puts the id in `resourceId`.
            if (tv.resourceId != 0) return ContextCompat.getColor(ctx, tv.resourceId)
            if (tv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) return tv.data
        }
        return ContextCompat.getColor(ctx, R.color.md_surface)
    }

    fun isDark(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

    private fun dp(ctx: Context, value: Int): Int =
        (value * ctx.resources.displayMetrics.density).toInt()
}
