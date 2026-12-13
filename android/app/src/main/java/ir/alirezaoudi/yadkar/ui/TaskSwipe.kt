package ir.alirezaoudi.yadkar.ui

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.animation.doOnEnd
import androidx.core.content.res.ResourcesCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.SwipeAction
import ir.alirezaoudi.yadkar.data.SwipePrefs
import ir.alirezaoudi.yadkar.data.Task
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

object TaskSwipe {
    fun attach(
        recycler: RecyclerView,
        taskAt: (Int) -> Task?,
        enabled: () -> Boolean,
        fire: (Task, SwipeAction, View) -> Unit,
    ) {
        val listener = SwipeListener(recycler, taskAt, enabled, fire)
        recycler.addOnItemTouchListener(listener)
        recycler.addItemDecoration(listener)
        recycler.addOnChildAttachStateChangeListener(listener)
    }

    fun settings(group: LinearLayout, prefs: SwipePrefs = SwipePrefs.load(group.context)) {
        val context = group.context
        fun row(right: Boolean, title: Int, icon: Int) {
            val view = LayoutInflater.from(context).inflate(R.layout.item_setting_row, group, false)
            view.findViewById<ImageView>(R.id.rowIcon).setImageResource(icon)
            view.findViewById<TextView>(R.id.rowTitle).setText(title)
            val subtitle = view.findViewById<TextView>(R.id.rowSubtitle)
            subtitle.visibility = View.VISIBLE
            subtitle.setText(if (right) prefs.right.label else prefs.left.label)
            view.setOnClickListener {
                val current = SwipePrefs.load(context)
                val selected = if (right) current.right else current.left
                val actions = SwipeAction.entries
                val labels = actions.map { context.getString(it.label) }.toTypedArray()
                MaterialAlertDialogBuilder(context)
                    .setTitle(title)
                    .setSingleChoiceItems(labels, selected.ordinal) { dialog, index ->
                        val action = actions[index]
                        val next = if (right) current.copy(right = action) else current.copy(left = action)
                        SwipePrefs.save(context, next)
                        subtitle.setText(action.label)
                        dialog.dismiss()
                    }
                    .setNegativeButton(R.string.close, null)
                    .show()
            }
            group.addView(view)
        }
        row(true, R.string.swipe_right, R.drawable.ic_chevron_right)
        row(false, R.string.swipe_left, R.drawable.ic_chevron_left)
    }

    /** Like ItemDecoration.onDraw: the canvas and the card's layout bounds are in list space. */
    fun draw(canvas: Canvas, card: View, dx: Float, action: SwipeAction) {
        if (action != SwipeAction.NONE && dx != 0f) Backdrop(card, action).draw(canvas, dx)
    }
}

private val SwipeAction.label: Int get() = when (this) {
    SwipeAction.COMPLETE -> R.string.swipe_complete
    SwipeAction.DELETE -> R.string.swipe_delete
    SwipeAction.SNOOZE -> R.string.swipe_snooze
    SwipeAction.PIN -> R.string.swipe_pin
    SwipeAction.NONE -> R.string.swipe_none
}

/** Rightward motion uncovers the physical LEFT edge, including on RTL screens. */
internal fun revealLeft(left: Float, right: Float, dx: Float) =
    if (dx > 0f) left else maxOf(left, right + dx)

/** Resolve the font and tinted vector once per drag, not once per frame. */
private class Backdrop(private val card: View, action: SwipeAction) {
    private val dp = card.resources.displayMetrics.density
    private val radius = card.resources.getDimension(R.dimen.radius_lg)
    private val label = card.context.getString(action.label)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(card.context, R.font.vazirmatn_medium)
        textSize = card.resources.getDimension(R.dimen.swipe_label)
        textAlign = Paint.Align.CENTER
    }
    private val style = when (action) {
        SwipeAction.COMPLETE -> R.color.swipe_complete to R.drawable.ic_check
        SwipeAction.DELETE -> R.color.swipe_delete to R.drawable.ic_delete
        SwipeAction.SNOOZE -> R.color.swipe_snooze to R.drawable.ic_clock
        SwipeAction.PIN -> R.color.swipe_pin to R.drawable.ic_swipe_pin
        SwipeAction.NONE -> error("No backdrop for a disabled direction")
    }
    private val color = card.context.getColor(style.first)
    private val icon = card.context.getDrawable(style.second)?.mutate()?.apply { setTint(Color.WHITE) }

    fun draw(canvas: Canvas, dx: Float) {
        val width = minOf(abs(dx), card.width.toFloat())
        val left = card.left.toFloat()
        val right = card.right.toFloat()
        val top = card.y
        val bottom = top + card.height
        val edge = revealLeft(left, right, dx)
        val save = canvas.save()
        canvas.clipRect(edge, top, edge + width, bottom)
        paint.color = color
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint)

        val cx = edge + width / 2f
        val cy = (top + bottom) / 2f
        val size = minOf(26 * dp, width * .7f, card.height * .44f)
        val line = paint.descent() - paint.ascent()
        val gap = 2 * dp
        val showLabel = width >= paint.measureText(label) + 12 * dp && card.height >= size + line + gap * 2
        val y = cy - (size + if (showLabel) line + gap else 0f) / 2f
        icon?.setBounds((cx - size / 2).roundToInt(), y.roundToInt(),
            (cx + size / 2).roundToInt(), (y + size).roundToInt())
        icon?.draw(canvas)
        if (showLabel) {
            paint.color = Color.WHITE
            canvas.drawText(label, cx, y + size + gap - paint.ascent(), paint)
        }
        canvas.restoreToCount(save)
    }
}

internal enum class SwipeIntent { WAIT, DRAG, YIELD }

internal fun swipeIntent(dx: Float, dy: Float, slop: Int, elapsed: Long, longPress: Int) = when {
    elapsed >= longPress -> SwipeIntent.YIELD
    maxOf(abs(dx), abs(dy)) <= slop -> SwipeIntent.WAIT
    abs(dx) > abs(dy) * 1.5f -> SwipeIntent.DRAG
    else -> SwipeIntent.YIELD
}

/** Lock the first direction: dragging back through zero must never arm the opposite action. */
internal class SwipeDrag(
    task: Task,
    private val prefs: SwipePrefs,
    firstDx: Float,
    val threshold: Float,
) {
    private val id = task.id
    val direction = firstDx.sign
    val action = prefs.actionFor(firstDx, task.done)

    fun offset(dx: Float): Float {
        if (action == SwipeAction.NONE || dx.sign != direction) return 0f
        val extra = (abs(dx) - threshold).coerceIn(0f, threshold * 2f)
        return direction * (minOf(abs(dx), threshold) + extra * 0.2f)
    }

    fun target(current: Task?, offset: Float): Task? = current?.takeIf {
        it.id == id && action != SwipeAction.NONE && offset * direction >= threshold &&
            prefs.actionFor(offset, it.done) == action
    }
}

/** Own only translationX. ItemTouchHelper's successful swipes would dismiss the holder. */
private class SwipeListener(
    private val list: RecyclerView,
    private val taskAt: (Int) -> Task?,
    private val enabled: () -> Boolean,
    private val fire: (Task, SwipeAction, View) -> Unit,
) : RecyclerView.ItemDecoration(), RecyclerView.OnItemTouchListener,
    RecyclerView.OnChildAttachStateChangeListener {

    private val slop = ViewConfiguration.get(list.context).scaledTouchSlop
    private val bounds = Rect()
    private var active: Touch? = null

    private inner class Touch(val card: View, val id: Long, val x: Float, val y: Float) {
        var drag: SwipeDrag? = null
        var backdrop: Backdrop? = null
        var animator: ValueAnimator? = null

        fun current(): Task? {
            if (!card.isAttachedToWindow || card.parent !== list || !enabled()) return null
            val position = list.getChildAdapterPosition(card)
            if (position == RecyclerView.NO_POSITION) return null
            return taskAt(position)?.takeIf { it.id == id }
        }

        fun translate(dx: Float) {
            card.translationX = dx
            list.invalidate()
        }

        fun move(dx: Float) {
            val gesture = drag ?: return
            val next = gesture.offset(dx)
            if (abs(next) >= gesture.threshold && abs(card.translationX) < gesture.threshold) {
                card.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            translate(next)
        }

        fun settle(released: Boolean) {
            val gesture = drag ?: return
            val offset = card.translationX
            val commit = released && gesture.target(current(), offset) != null
            if (offset == 0f) return clear()
            // Do not share ViewPropertyAnimator with the card's press and RecyclerView animations.
            val animation = ValueAnimator.ofFloat(offset, 0f)
            animator = animation
            animation.duration = if (commit) 160L else 220L
            animation.interpolator = OvershootInterpolator(if (commit) 0f else 1.1f)
            animation.addUpdateListener { translate(it.animatedValue as Float) }
            animation.doOnEnd {
                if (active !== this) return@doOnEnd
                animator = null
                clear()
                // Positions may have moved while settling. Never act on the old index or a new task.
                if (commit) gesture.target(current(), offset)?.let { fire(it, gesture.action, card) }
            }
            animation.start()
        }

        fun clear() {
            active = null // cancel() also invokes onAnimationEnd
            animator?.cancel()
            if (drag != null) translate(0f)
        }
    }

    private fun hit(card: View, id: Int, e: MotionEvent): Boolean {
        val child = card.findViewById<View>(id) ?: return false
        if (!child.isShown) return false
        child.getDrawingRect(bounds)
        list.offsetDescendantRectToMyCoords(child, bounds)
        return bounds.contains(e.x.toInt(), e.y.toInt())
    }

    private fun begin(e: MotionEvent): Touch? {
        if (list.scrollState != RecyclerView.SCROLL_STATE_IDLE || !enabled()) return null
        val card = list.findChildViewUnder(e.x, e.y) ?: return null
        if (card.id != R.id.taskCard || card.translationX != 0f ||
            card.findViewById<View>(R.id.cb_done) == null ||
            hit(card, R.id.cb_done, e) || hit(card, R.id.tv_subtask_progress, e)) return null
        val position = list.getChildAdapterPosition(card)
        if (position == RecyclerView.NO_POSITION) return null
        val task = taskAt(position) ?: return null
        return Touch(card, task.id, e.x, e.y)
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        if (active?.animator != null) return false
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            active?.clear()
            active = begin(e)
            return false
        }
        val touch = active ?: return false
        if (e.actionMasked != MotionEvent.ACTION_MOVE || e.pointerCount != 1 ||
            rv.scrollState != RecyclerView.SCROLL_STATE_IDLE) {
            touch.clear()
            return false
        }
        val dx = e.x - touch.x
        val intent = swipeIntent(dx, e.y - touch.y, slop, e.eventTime - e.downTime,
            ViewConfiguration.getLongPressTimeout())
        if (intent == SwipeIntent.WAIT) return false
        val task = touch.current()
        if (intent == SwipeIntent.YIELD || task == null) {
            touch.clear()
            return false
        }
        val threshold = minOf(touch.card.width * .32f, 112 * rv.resources.displayMetrics.density)
        val drag = SwipeDrag(task, SwipePrefs.load(rv.context), dx, threshold)
        if (drag.action == SwipeAction.NONE) {
            // Consume a deliberate horizontal drag without turning it into a tap or long press.
            touch.clear()
            return true
        }
        touch.drag = drag
        touch.backdrop = Backdrop(touch.card, drag.action)
        rv.parent?.requestDisallowInterceptTouchEvent(true)
        touch.move(dx)
        return true
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        val touch = active ?: return
        if (touch.animator != null) return
        when {
            e.pointerCount != 1 || e.actionMasked == MotionEvent.ACTION_CANCEL -> touch.settle(false)
            touch.current() == null -> touch.clear()
            e.actionMasked == MotionEvent.ACTION_MOVE -> touch.move(e.x - touch.x)
            e.actionMasked == MotionEvent.ACTION_UP -> {
                touch.move(e.x - touch.x)
                touch.settle(true)
            }
        }
    }

    override fun onDraw(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val touch = active ?: return
        val dx = touch.card.translationX
        if (dx.sign == touch.drag?.direction) touch.backdrop?.draw(c, dx)
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && active?.drag == null) active?.clear()
    }

    override fun onChildViewDetachedFromWindow(view: View) {
        if (active?.card === view) active?.clear()
    }

    override fun onChildViewAttachedToWindow(view: View) = Unit
}
