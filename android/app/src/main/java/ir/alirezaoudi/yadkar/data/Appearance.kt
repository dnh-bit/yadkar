package ir.alirezaoudi.yadkar.data

import android.content.Context
import android.content.SharedPreferences

enum class ThemeMode(val key: String, val nightOverride: Boolean?) {
    SYSTEM("system", null), LIGHT("light", false), DARK("dark", true), AMOLED("amoled", true)
}

enum class Accent(val key: String) {
    PURPLE("purple"), BLUE("blue"), CYAN("cyan"), TEAL("teal"),
    GREEN("green"), ORANGE("orange"), RED("red"), PINK("pink")
}

/** Device-local presentation settings. Persist stable keys, not enum ordinals. */
data class Appearance(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.PURPLE,
) {
    companion object {
        private const val MODE = "appearance_mode"
        private const val ACCENT = "appearance_accent"

        internal fun preferences(ctx: Context): SharedPreferences =
            ctx.getSharedPreferences("yadkar", Context.MODE_PRIVATE)

        internal fun isAppearanceKey(key: String?) = key == null || key == MODE || key == ACCENT

        fun load(ctx: Context) = load(preferences(ctx))

        internal fun load(prefs: SharedPreferences): Appearance {
            val values = prefs.all
            return Appearance(
                ThemeMode.entries.firstOrNull { it.key == values[MODE] } ?: ThemeMode.SYSTEM,
                Accent.entries.firstOrNull { it.key == values[ACCENT] } ?: Accent.PURPLE,
            )
        }

        fun save(ctx: Context, value: Appearance) = save(preferences(ctx), value)

        internal fun save(prefs: SharedPreferences, value: Appearance) {
            prefs.edit().putString(MODE, value.mode.key).putString(ACCENT, value.accent.key).apply()
        }
    }
}
