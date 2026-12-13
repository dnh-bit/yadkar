package ir.alirezaoudi.yadkar.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.animation.doOnEnd
import com.google.android.material.R.attr
import kotlin.math.min

/** Same baseline, width and wrapping throughout the sweep, including ellipsized titles. */
class TaskTitle(context: Context, attrs: AttributeSet) : AppCompatTextView(context, attrs) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    var fraction = 0f
        set(value) { field = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (fraction <= 0f) return
        val text = layout ?: return
        line.color = currentTextColor
        line.strokeWidth = textSize * .055f
        val lines = min(text.lineCount, maxLines)
        for (i in 0 until lines) {
            val progress = (fraction * lines - i).coerceIn(0f, 1f)
            val left = totalPaddingLeft + text.getLineLeft(i)
            val right = totalPaddingLeft + text.getLineRight(i)
            val y = totalPaddingTop + text.getLineBaseline(i) - textSize * .29f
            val start = if (text.getParagraphDirection(i) < 0) right else left
            canvas.drawLine(start, y, start + (right + left - 2 * start) * progress, y, line)
        }
    }
}

/** Let the normal selector own both resting states and accessibility. During the transition
 * draw the expanding disc and check in the existing button bounds, without remeasurement. */
class TaskCheck(context: Context, attrs: AttributeSet) : AppCompatCheckBox(context, attrs) {
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.themeColor(attr.colorPrimary) }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.themeColor(attr.colorOnPrimary)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    var fill = 1f
        set(value) { field = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        if (fill >= 1f || !isChecked) return super.onDraw(canvas)
        val size = buttonDrawable?.intrinsicWidth?.toFloat() ?: return
        val x = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - size / 2 else size / 2
        val y = height / 2f
        val r = size * .355f
        canvas.drawCircle(x, y, r * min(fill * 2.5f, 1f), disc)
        val p = (fill - .35f).coerceAtLeast(0f) / .65f
        if (p <= 0) return
        val first = min(p * 3f, 1f)
        tick.strokeWidth = size * .09f
        path.rewind()
        path.moveTo(x - .52f * r, y)
        path.lineTo(x + (-.52f + first * .36f) * r, y + first * .36f * r)
        if (first == 1f) {
            val last = (p * 3f - 1f) / 2f
            path.lineTo(x + (-.16f + last * .72f) * r, y + (.36f - last * .72f) * r)
        }
        canvas.drawPath(path, tick)
    }
}

internal const val COMPLETE_MS = 320L

internal class CompletionMotion(private val card: View, private val check: TaskCheck, private val title: TaskTitle) {
    private var animator: ValueAnimator? = null
    fun reset(done: Boolean) {
        animator?.cancel()
        animator = null
        card.alpha = 1f
        card.scaleX = 1f
        card.scaleY = 1f
        check.fill = 1f
        title.fraction = if (done) 1f else 0f
        title.alpha = if (done) .55f else 1f
    }

    fun start() {
        animator?.cancel()
        val animation = ValueAnimator.ofFloat(0f, 1f)
        animator = animation
        animation.duration = COMPLETE_MS
        animation.addUpdateListener {
            val p = it.animatedFraction
            check.fill = min(1f, p * 1.65f)
            title.fraction = ((p - .12f) / .88f).coerceAtLeast(0f)
            title.alpha = 1f - .45f * p
            val pulse = 4f * p * (1f - p)
            card.alpha = 1f - .14f * pulse
            card.scaleX = 1f - .012f * pulse
            card.scaleY = card.scaleX
        }
        animation.doOnEnd { animator = null }
        animation.start()
    }
}
