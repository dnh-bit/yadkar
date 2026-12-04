package ir.alirezaoudi.yadkar.data

/**
 * Tag colours: parsing, the Material palette, and the tint/contrast maths.
 *
 * Everything here is plain Kotlin on ARGB ints so it can be unit-tested on the JVM. The rule the
 * UI follows is the one that keeps chips readable in both themes: the chip gets a *tinted*
 * background (the tag colour blended into the surface) and the text uses the tag colour itself,
 * darkened (light theme) or lightened (dark theme) until it clears a 4.5:1 contrast ratio against
 * that background. White text on a light tag colour — the naive approach — fails for half of the
 * palette.
 */
object TagColors {

    /** 12 ready-made colours, close to the Material tonal palette. */
    val PALETTE: List<Int> = listOf(
        0xFFEF4444.toInt(), // قرمز
        0xFFF97316.toInt(), // نارنجی
        0xFFF59E0B.toInt(), // کهربایی
        0xFFEAB308.toInt(), // زرد
        0xFF84CC16.toInt(), // لیمویی
        0xFF22C55E.toInt(), // سبز
        0xFF14B8A6.toInt(), // فیروزه‌ای
        0xFF0EA5E9.toInt(), // آبی روشن
        0xFF2563EB.toInt(), // آبی
        0xFF6366F1.toInt(), // نیلی
        0xFFA855F7.toInt(), // بنفش
        0xFFEC4899.toInt(), // صورتی
    )

    /** Minimum contrast the chip text must reach against its own background. */
    const val MIN_CONTRAST = 4.5

    private val HEX = Regex("^#[0-9a-fA-F]{6}$")

    /** "#RRGGBB" (case-insensitive) → opaque ARGB, or null when the string is not a colour. */
    fun parse(hex: String?): Int? {
        val s = hex?.trim() ?: return null
        if (!HEX.matches(s)) return null
        return (0xFF000000 or s.substring(1).toLong(16)).toInt()
    }

    fun isValid(hex: String?): Boolean = parse(hex) != null

    /** ARGB → "#RRGGBB", the only form the server stores. */
    fun toHex(color: Int): String = String.format("#%06X", color and 0xFFFFFF)

    /** Colour of [tag] in [colors], or null when the tag has no colour (default appearance). */
    fun resolve(tag: String, colors: Map<String, String>): Int? = parse(colors[tag])

    /** Same lookup, but accepting only entries whose stored value is a valid colour. */
    fun sanitize(colors: Map<String, String>): Map<String, String> =
        colors.mapNotNull { (tag, hex) -> parse(hex)?.let { tag to toHex(it) } }.toMap()

    // ------------------------------------------------------------------ maths

    /** Channel-wise blend: [overlay] at [alpha] (0..1) on top of [base]. */
    fun blend(base: Int, overlay: Int, alpha: Float): Int {
        val a = alpha.coerceIn(0f, 1f)
        fun mix(b: Int, o: Int) = ((b * (1 - a)) + (o * a)).toInt().coerceIn(0, 255)
        return argb(
            mix(base.red(), overlay.red()),
            mix(base.green(), overlay.green()),
            mix(base.blue(), overlay.blue()),
        )
    }

    /** WCAG relative luminance. */
    fun luminance(color: Int): Double {
        fun ch(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch(color.red()) + 0.7152 * ch(color.green()) + 0.0722 * ch(color.blue())
    }

    /** WCAG contrast ratio, 1.0 … 21.0. */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    data class ChipColors(val background: Int, val foreground: Int)

    /**
     * Chip colours for one tag colour on a [surface].
     *
     * The background is a light tint of the tag colour (16% in light, 24% in dark — a tint that
     * subtle would be invisible on the near-black dark surface). The foreground starts as the tag
     * colour and is pushed towards black or white until it is readable on that tint.
     */
    fun chipColors(tagColor: Int, surface: Int, darkTheme: Boolean): ChipColors {
        val bg = blend(surface, tagColor, if (darkTheme) 0.24f else 0.16f)
        val towards = if (darkTheme) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        var fg = tagColor
        var step = 0
        while (contrast(fg, bg) < MIN_CONTRAST && step < 20) {
            step++
            fg = blend(tagColor, towards, step * 0.05f)
        }
        // Still short after 20 steps means the tint is pathological; pure black/white always wins.
        if (contrast(fg, bg) < MIN_CONTRAST) fg = towards
        return ChipColors(background = bg, foreground = fg)
    }

    /** The colour of the swatch ring in the picker: the tag colour itself, readable on a card. */
    fun pickerSwatch(color: Int, darkTheme: Boolean): ChipColors {
        val onCard = if (darkTheme) 0xFF14111C.toInt() else 0xFFFFFFFF.toInt()
        return ChipColors(background = color, foreground = if (contrast(color, onCard) >= 3.0) color else blend(color, onCard, 0.35f))
    }

    private fun argb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun Int.red(): Int = (this shr 16) and 0xFF
    private fun Int.green(): Int = (this shr 8) and 0xFF
    private fun Int.blue(): Int = this and 0xFF
}
