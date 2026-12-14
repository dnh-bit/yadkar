package ir.alirezaoudi.yadkar.data

import android.content.Context

/** Only apply to app-generated labels. User data, wire values and date keys are not labels. */
enum class Digits(val key: String, private val zero: Char) {
    PERSIAN("persian", '۰'), LATIN("latin", '0');

    fun format(value: String) = buildString(value.length) {
        for (ch in value) append(when (ch) {
            in '0'..'9' -> zero + (ch - '0')
            in '۰'..'۹' -> zero + (ch - '۰')
            in '٠'..'٩' -> zero + (ch - '٠')
            else -> ch
        })
    }
}

/** Jalali weekday indices stay Saturday-based; only their display slots rotate. */
enum class WeekStart(val key: String, val index: Int) {
    SATURDAY("saturday", 0), SUNDAY("sunday", 1), MONDAY("monday", 2);
    fun leading(weekday: Int) = (weekday + 7 - index) % 7
    fun <T> order(labels: List<T>) = labels.drop(index) + labels.take(index)
}

data class PersianDisplay(val digits: Digits = Digits.PERSIAN, val week: WeekStart = WeekStart.SATURDAY) {
    fun save(ctx: Context) {
        ctx.getSharedPreferences("yadkar", Context.MODE_PRIVATE).edit()
            .putString(DIGITS, digits.key).putString(WEEK, week.key).apply()
    }
    companion object {
        private const val DIGITS = "display_digits"
        private const val WEEK = "display_week_start"
        fun changed(key: String?) = key == DIGITS || key == WEEK || key == null
        fun decode(digits: String?, week: String?) = PersianDisplay(
            Digits.entries.firstOrNull { it.key == digits } ?: Digits.PERSIAN,
            WeekStart.entries.firstOrNull { it.key == week } ?: WeekStart.SATURDAY,
        )
        fun load(ctx: Context): PersianDisplay {
            val prefs = ctx.getSharedPreferences("yadkar", Context.MODE_PRIVATE)
            return decode(prefs.getString(DIGITS, null), prefs.getString(WEEK, null))
        }
    }
}
