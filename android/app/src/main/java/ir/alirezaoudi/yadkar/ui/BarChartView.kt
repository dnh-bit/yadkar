package ir.alirezaoudi.yadkar.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import ir.alirezaoudi.yadkar.R
import kotlin.math.max

/**
 * Rounded weekly bar chart with value labels. Drawn in code so it always matches the
 * brand palette (light and dark).
 */
class BarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val regularTypeface =
        ResourcesCompat.getFont(context, R.font.vazirmatn_regular)
    private val mediumTypeface =
        ResourcesCompat.getFont(context, R.font.vazirmatn_medium)

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 11f * resources.displayMetrics.scaledDensity
        color = ContextCompat.getColor(context, R.color.md_on_surface_variant)
        // Canvas text does not pick up the theme font, so the chart asks for Vazirmatn itself.
        typeface = regularTypeface
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 11f * resources.displayMetrics.scaledDensity
        color = ContextCompat.getColor(context, R.color.md_on_surface)
        typeface = mediumTypeface
        isFakeBoldText = true
    }

    private var labels: List<String> = emptyList()
    private var values: List<Int> = emptyList()

    init {
        barPaint.color = ContextCompat.getColor(context, R.color.chart_bar)
        trackPaint.color = ContextCompat.getColor(context, R.color.chart_track)
    }

    fun submit(newLabels: List<String>, newValues: List<Int>) {
        labels = newLabels
        values = newValues
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return

        val labelHeight = textPaint.textSize * 1.8f
        // Reserve a full value-label line above the tallest bar: the label is drawn at
        // barTop - 6f, so a bar that reaches chartTop would push its label off the canvas.
        val chartTop = valuePaint.textSize * 1.7f
        val chartBottom = height - labelHeight
        val count = values.size
        val slot = width.toFloat() / max(count, 1)
        val barWidth = minOf(slot * 0.42f, 22f * resources.displayMetrics.density)
        val maxValue = max(values.maxOrNull() ?: 0, 1)

        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        values.forEachIndexed { index, value ->
            // In RTL the oldest week sits on the right, so the axis reads like the rest of the app.
            val visual = if (rtl) count - 1 - index else index
            val centerX = slot * visual + slot / 2f
            val left = centerX - barWidth / 2f
            val right = centerX + barWidth / 2f

            val track = RectF(left, chartTop, right, chartBottom)
            canvas.drawRoundRect(track, barWidth / 2f, barWidth / 2f, trackPaint)

            val ratio = value.toFloat() / maxValue
            val barTop = chartBottom - (chartBottom - chartTop) * ratio
            if (value > 0) {
                val bar = RectF(left, barTop, right, chartBottom)
                canvas.drawRoundRect(bar, barWidth / 2f, barWidth / 2f, barPaint)
                // The gap scales with the text: a fixed 6px offset closes up at larger system
                // font sizes and the digits end up sitting on the bar cap.
                canvas.drawText(
                    Format.fa(value),
                    centerX,
                    barTop - valuePaint.textSize * 0.22f,
                    valuePaint
                )
            }


            val label = labels.getOrNull(index).orEmpty()
            canvas.drawText(label, centerX, height - 4f, textPaint)
        }
    }
}
