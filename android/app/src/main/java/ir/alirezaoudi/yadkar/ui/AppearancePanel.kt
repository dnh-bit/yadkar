package ir.alirezaoudi.yadkar.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import com.google.android.material.R.attr
import com.google.android.material.color.MaterialColors
import com.google.android.material.radiobutton.MaterialRadioButton
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Accent
import ir.alirezaoudi.yadkar.data.Appearance
import ir.alirezaoudi.yadkar.data.ThemeMode
import kotlin.math.roundToInt

@ColorInt
internal fun Context.themeColor(@AttrRes role: Int): Int = MaterialColors.getColor(this, role, "Yadkar")

object AppearancePanel {
    private data class Swatch(val style: Int, val label: Int, val seed: Int)

    // These seeds generate the XML palettes. Show the same swatches in both night modes.
    private fun Accent.swatch() = when (this) {
        Accent.PURPLE -> Swatch(R.style.Accent_purple, R.string.accent_purple, 0x7C5CFF)
        Accent.BLUE -> Swatch(R.style.Accent_blue, R.string.accent_blue, 0x2962FF)
        Accent.CYAN -> Swatch(R.style.Accent_cyan, R.string.accent_cyan, 0x0099CC)
        Accent.TEAL -> Swatch(R.style.Accent_teal, R.string.accent_teal, 0x009688)
        Accent.GREEN -> Swatch(R.style.Accent_green, R.string.accent_green, 0x388E3C)
        Accent.ORANGE -> Swatch(R.style.Accent_orange, R.string.accent_orange, 0xF57C00)
        Accent.RED -> Swatch(R.style.Accent_red, R.string.accent_red, 0xD32F2F)
        Accent.PINK -> Swatch(R.style.Accent_pink, R.string.accent_pink, 0xDB2777)
    }

    /** [ctx] already has the right night configuration. No global state or preference reads. */
    fun applyTheme(ctx: Context, current: Appearance) {
        ctx.theme.applyStyle(current.accent.swatch().style, true)
        if (current.mode == ThemeMode.AMOLED) ctx.theme.applyStyle(R.style.AppearanceAmoled, true)
    }

    fun bind(group: LinearLayout, current: Appearance, onChange: (Appearance) -> Unit) {
        val ctx = group.context
        group.removeAllViews()
        group.layoutDirection = View.LAYOUT_DIRECTION_RTL
        group.orientation = LinearLayout.VERTICAL
        val modes = RadioGroup(ctx)
        for (mode in ThemeMode.entries) {
            val button = MaterialRadioButton(ctx).apply {
                id = View.generateViewId()
                isSaveEnabled = false // the persisted choice wins over restored view state
                setTextAppearance(R.style.TextAppearance_Yadkar_Body)
                setTextColor(ctx.themeColor(attr.colorOnSurface))
                setText(when (mode) {
                    ThemeMode.SYSTEM -> R.string.appearance_system
                    ThemeMode.LIGHT -> R.string.appearance_light
                    ThemeMode.DARK -> R.string.appearance_dark
                    ThemeMode.AMOLED -> R.string.appearance_amoled
                })
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                textDirection = View.TEXT_DIRECTION_RTL
                minHeight = resources.getDimensionPixelSize(R.dimen.touch_target)
                setOnClickListener { if (mode != current.mode) onChange(current.copy(mode = mode)) }
            }
            modes.addView(button, MATCH_PARENT, WRAP_CONTENT)
            if (mode == current.mode) modes.check(button.id)
        }
        group.addView(modes, MATCH_PARENT, WRAP_CONTENT)
        group.addView(View(ctx).apply { setBackgroundColor(ctx.themeColor(attr.colorOutlineVariant)) },
            MATCH_PARENT, ctx.dp(1))
        group.addView(TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_Yadkar_Section)
            setTextColor(ctx.themeColor(attr.colorOnSurface))
            setText(R.string.appearance_accent)
            gravity = Gravity.START
            setPaddingRelative(ctx.dp(8), ctx.dp(12), ctx.dp(8), ctx.dp(6))
        }, MATCH_PARENT, WRAP_CONTENT)

        // Two weighted rows keep 48dp targets even on a 320dp screen.
        for (accents in Accent.entries.chunked(4)) {
            val row = LinearLayout(ctx)
            for (accent in accents) {
                val choice = circle(ctx, accent.swatch(), accent == current.accent)
                choice.setOnClickListener { if (accent != current.accent) onChange(current.copy(accent = accent)) }
                row.addView(choice, LinearLayout.LayoutParams(0, ctx.dp(52), 1f))
            }
            group.addView(row, MATCH_PARENT, WRAP_CONTENT)
        }
    }

    private fun circle(ctx: Context, swatch: Swatch, selected: Boolean): View = FrameLayout(ctx).apply {
        contentDescription = ctx.getString(swatch.label)
        isFocusable = true
        isSelected = selected
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = RadioButton::class.java.name
                info.isCheckable = true
                info.isChecked = selected
            }
        }
        val ripple = TypedValue()
        ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
        setBackgroundResource(ripple.resourceId)
        val fill = Color.BLACK or swatch.seed
        if (selected) {
            addView(View(ctx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setStroke(ctx.dp(2), ctx.themeColor(attr.colorOnSurface))
                }
            }, FrameLayout.LayoutParams(ctx.dp(44), ctx.dp(44), Gravity.CENTER))
        }
        addView(ImageView(ctx).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(fill)
            }
            if (selected) {
                scaleType = ImageView.ScaleType.CENTER
                setImageResource(R.drawable.ic_check)
                val ink = if (ColorUtils.calculateContrast(Color.WHITE, fill) >= 4.5) Color.WHITE else Color.BLACK
                imageTintList = ColorStateList.valueOf(ink)
            }
        }, FrameLayout.LayoutParams(ctx.dp(34), ctx.dp(34), Gravity.CENTER))
    }

    private fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}
