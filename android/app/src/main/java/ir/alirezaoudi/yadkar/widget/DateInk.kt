package ir.alirezaoudi.yadkar.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.TypedValue
import androidx.core.content.res.ResourcesCompat
import ir.alirezaoudi.yadkar.R
import kotlin.math.ceil

/** A launcher can inflate TextView in a restricted context that skips app font resources.
 * Only shape the small, bounded date heading here. Keep all dynamic collection text native. */
internal fun Context.dateInk(date: String, color: Int, sizeSp: Float): Bitmap? {
    val font = ResourcesCompat.getFont(this, R.font.vazirmatn_bold) ?: return null
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = font
        this.color = color
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, resources.displayMetrics).coerceAtMost(90f)
    }
    val width = ceil(Layout.getDesiredWidth(date, paint)).toInt() + 4
    val line = StaticLayout.Builder.obtain(date, 0, date.length, paint, width)
        .setTextDirection(TextDirectionHeuristics.RTL).setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setIncludePad(false).setMaxLines(1).build()
    return Bitmap.createBitmap(resources.displayMetrics, width + 4, line.height + 4, Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it)
        canvas.translate(2f, 2f)
        line.draw(canvas)
    }
}
