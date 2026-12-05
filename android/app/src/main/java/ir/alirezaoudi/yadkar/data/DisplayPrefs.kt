package ir.alirezaoudi.yadkar.data

import android.content.Context
import android.content.SharedPreferences

/**
 * How the task list is drawn. Everything here is presentation only: the reminder engine and the
 * sync payload never read it, so changing a preference can never alter when a task fires or what
 * leaves the device.
 *
 * The defaults reproduce the list exactly as it looked before these settings existed, so an
 * existing install upgrades into an identical screen.
 */
data class DisplayPrefs(
    val density: Density = Density.NORMAL,
    val fontScale: Float = 1f,
    val showNotes: Boolean = true,
    val showSubtaskProgress: Boolean = true,
) {
    /** The card title size, in sp, for this density and scale. */
    fun titleSp(): Float = density.titleSp * fontScale

    /** Vertical padding inside a card, in dp. */
    fun cardPaddingDp(): Int = density.cardPaddingDp

    /** The notes preview size, in sp. */
    fun notesSp(): Float = density.notesSp * fontScale

    companion object {
        /** Kept in step with the slider in the settings screen. */
        val FONT_STEPS: List<Float> = (0..9).map { 0.85f + it * 0.05f }

        fun clampScale(value: Float): Float =
            FONT_STEPS.minByOrNull { kotlin.math.abs(it - value) } ?: 1f

        private const val PREF = "yadkar"
        private const val K_DENSITY = "display_density"
        private const val K_SCALE = "display_font_scale"
        private const val K_NOTES = "display_show_notes"
        private const val K_SUBTASKS = "display_show_subtasks"

        private fun prefs(ctx: Context): SharedPreferences =
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

        fun load(ctx: Context): DisplayPrefs {
            val p = prefs(ctx)
            val density = Density.entries.firstOrNull { it.key == p.getString(K_DENSITY, null) }
                ?: Density.NORMAL
            return DisplayPrefs(
                density = density,
                fontScale = clampScale(p.getFloat(K_SCALE, 1f)),
                showNotes = p.getBoolean(K_NOTES, true),
                showSubtaskProgress = p.getBoolean(K_SUBTASKS, true),
            )
        }

        fun save(ctx: Context, prefsValue: DisplayPrefs) {
            prefs(ctx).edit()
                .putString(K_DENSITY, prefsValue.density.key)
                .putFloat(K_SCALE, clampScale(prefsValue.fontScale))
                .putBoolean(K_NOTES, prefsValue.showNotes)
                .putBoolean(K_SUBTASKS, prefsValue.showSubtaskProgress)
                .apply()
        }
    }
}

/** Title and body sizes plus the in-card padding for one density step. */
enum class Density(
    val key: String,
    val titleSp: Float,
    val notesSp: Float,
    val cardPaddingDp: Int,
) {
    COMPACT("compact", 15f, 12f, 10),
    NORMAL("normal", 17f, 13f, 14),
    LARGE("large", 20f, 15f, 18),
}
