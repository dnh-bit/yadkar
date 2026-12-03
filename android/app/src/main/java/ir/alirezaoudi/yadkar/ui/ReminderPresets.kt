package ir.alirezaoudi.yadkar.ui

import android.content.Context
import ir.alirezaoudi.yadkar.R

/**
 * The reminder preset table: minutes-before-due values and the Persian labels for them.
 *
 * Kept out of [ReminderSheet] so the screenshot filler and the unit tests can read the same list
 * without touching the fragment class, and so the sheet and the saved-state restore can never
 * disagree about what «۱۵ دقیقه قبل» means.
 */
object ReminderPresets {

    /** `null` offset = بدون یادآوری; 0 = هنگام سررسید; otherwise minutes before the due time. */
    fun presets(ctx: Context): List<Pair<String, Int?>> = listOf(
        ctx.getString(R.string.reminder_none) to null,
        ctx.getString(R.string.remind_at_due) to 0,
        ctx.getString(R.string.remind_before_minutes, Format.fa(15)) to 15,
        ctx.getString(R.string.remind_before_minutes, Format.fa(30)) to 30,
        ctx.getString(R.string.remind_before_hours, Format.fa(1)) to 60,
        ctx.getString(R.string.remind_before_hours, Format.fa(2)) to 120,
        ctx.getString(R.string.remind_before_days, Format.fa(1)) to 60 * 24,
    )

    /** True when [offset] matches one of the presets (0 included). */
    fun isPreset(ctx: Context, offset: Int): Boolean = presets(ctx).any { it.second == offset }

    /** Label for a stored offset; unknown offsets are described as «… قبل» in the same wording. */
    fun labelFor(ctx: Context, offset: Int?): String {
        if (offset == null) return ctx.getString(R.string.reminder_none)
        presets(ctx).firstOrNull { it.second == offset }?.let { return it.first }
        return when {
            offset % (60 * 24) == 0 ->
                ctx.getString(R.string.remind_before_days, Format.fa(offset / (60 * 24)))
            offset % 60 == 0 ->
                ctx.getString(R.string.remind_before_hours, Format.fa(offset / 60))
            else ->
                ctx.getString(R.string.remind_before_minutes, Format.fa(offset))
        }
    }
}
