package ir.alirezaoudi.yadkar.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import ir.alirezaoudi.yadkar.R

/**
 * 12×7 completion heatmap (last 12 weeks). Columns are weeks, rows are days.
 */
class HeatmapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cells: List<Int> = emptyList()
    private val emptyColor = ContextCompat.getColor(context, R.color.heat_empty)
    private val lowColor = ContextCompat.getColor(context, R.color.heat_low)
    private val midColor = ContextCompat.getColor(context, R.color.heat_mid)
    private val highColor = ContextCompat.getColor(context, R.color.heat_high)

    private val days = 84
    private val columns = 12

    fun submit(counts: List<Int>) {
        cells = counts
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (cells.isEmpty()) return

        val gap = 3f * resources.displayMetrics.density
        val cell = (width - gap * (columns - 1)) / columns
        val rows = days / columns
        val heightNeeded = (cell + gap) * rows - gap
        val topOffset = (height - heightNeeded) / 2f
        val radius = cell / 3.2f

        for (i in 0 until minOf(cells.size, days)) {
            val col = i / rows
            val row = i % rows
            // Oldest week first in LTR, first-from-the-right in RTL.
            val visualCol = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) columns - 1 - col else col
            val left = visualCol * (cell + gap)
            val top = topOffset + row * (cell + gap)
            paint.color = when {
                cells[i] <= 0 -> emptyColor
                cells[i] == 1 -> lowColor
                cells[i] <= 3 -> midColor
                else -> highColor
            }
            canvas.drawRoundRect(RectF(left, top, left + cell, top + cell), radius, radius, paint)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val gap = 3f * resources.displayMetrics.density
        val cell = (width - gap * (columns - 1)) / columns
        val rows = days / columns
        val height = ((cell + gap) * rows - gap + gap * 2).toInt()
        setMeasuredDimension(width, height)
    }
}
