package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.TagColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Colour logic only — no Android framework, no database. These are the rules the card and the
 * picker rely on: parse, resolve, blend, and the contrast guarantee that keeps a chip readable in
 * both themes.
 */
class TagColorsTest {

    private val lightSurface = 0xFFFFFFFF.toInt()
    private val darkSurface = 0xFF14111C.toInt()

    @Test
    fun parses_rrggbb_and_rejects_everything_else() {
        assertEquals(0xFF2563EB.toInt(), TagColors.parse("#2563EB"))
        assertEquals(0xFF2563EB.toInt(), TagColors.parse("#2563eb"))
        assertEquals(0xFF2563EB.toInt(), TagColors.parse("  #2563EB "))
        assertNull(TagColors.parse("#abc"))
        assertNull(TagColors.parse("2563EB"))
        assertNull(TagColors.parse("#GGGGGG"))
        assertNull(TagColors.parse("#2563EB00"))
        assertNull(TagColors.parse(""))
        assertNull(TagColors.parse(null))
    }

    @Test
    fun hex_roundtrips_through_argb() {
        for (color in TagColors.PALETTE) {
            assertEquals(color, TagColors.parse(TagColors.toHex(color)))
            assertTrue(TagColors.toHex(color).matches(Regex("^#[0-9A-F]{6}$")))
        }
    }

    @Test
    fun resolve_returns_null_for_a_tag_without_colour() {
        val map = mapOf("درس" to "#2563EB", "خراب" to "not-a-colour")
        assertEquals(0xFF2563EB.toInt(), TagColors.resolve("درس", map))
        // A colourless tag keeps the default appearance instead of throwing or rendering black.
        assertNull(TagColors.resolve("خانه", map))
        assertNull(TagColors.resolve("خراب", map))
        assertNull(TagColors.resolve("درس", emptyMap()))
    }

    @Test
    fun sanitize_drops_invalid_entries_and_normalises_case() {
        val clean = TagColors.sanitize(mapOf("a" to "#abcdef", "b" to "nope", "c" to "#12345"))
        assertEquals(mapOf("a" to "#ABCDEF"), clean)
    }

    @Test
    fun setting_and_clearing_a_colour_changes_the_resolved_value() {
        var map = mapOf<String, String>()
        map = map + ("درس" to "#2563EB")
        assertNotNull(TagColors.resolve("درس", map))
        // Clearing is modelled as removing the entry, exactly what Db.clearTagColor's tombstone
        // resolves to after the next pull.
        map = map - "درس"
        assertNull(TagColors.resolve("درس", map))
    }

    @Test
    fun chip_colours_reach_the_contrast_floor_in_both_themes() {
        for (color in TagColors.PALETTE) {
            val l = TagColors.chipColors(color, lightSurface, darkTheme = false)
            val d = TagColors.chipColors(color, darkSurface, darkTheme = true)
            assertTrue(
                "light contrast failed for ${TagColors.toHex(color)}: ${TagColors.contrast(l.foreground, l.background)}",
                TagColors.contrast(l.foreground, l.background) >= TagColors.MIN_CONTRAST,
            )
            assertTrue(
                "dark contrast failed for ${TagColors.toHex(color)}: ${TagColors.contrast(d.foreground, d.background)}",
                TagColors.contrast(d.foreground, d.background) >= TagColors.MIN_CONTRAST,
            )
        }
    }

    @Test
    fun chip_background_is_a_tint_not_the_raw_colour() {
        val yellow = 0xFFEAB308.toInt()
        val c = TagColors.chipColors(yellow, lightSurface, darkTheme = false)
        // The tint must be lighter than the raw colour on a white card; white-on-yellow is the
        // failure mode this exists to prevent.
        assertTrue(TagColors.contrast(c.background, lightSurface) < TagColors.contrast(yellow, lightSurface))
        assertTrue(TagColors.contrast(c.foreground, c.background) >= TagColors.MIN_CONTRAST)
    }

    @Test
    fun dark_theme_tint_is_visible_on_the_dark_surface() {
        val c = TagColors.chipColors(0xFF2563EB.toInt(), darkSurface, darkTheme = true)
        // A 16% tint on a near-black surface is invisible, so the dark path uses more of the colour.
        assertTrue(TagColors.contrast(c.background, darkSurface) > 1.05)
    }

    @Test
    fun contrast_extremes_are_sane() {
        assertEquals(21.0, TagColors.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
        assertEquals(1.0, TagColors.contrast(0xFF7C5CFF.toInt(), 0xFF7C5CFF.toInt()), 0.001)
    }

    @Test
    fun blend_is_channel_wise_and_clamped() {
        assertEquals(0xFFFFFFFF.toInt(), TagColors.blend(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0f))
        assertEquals(0xFF000000.toInt(), TagColors.blend(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 1f))
        val mid = TagColors.blend(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0.5f)
        assertEquals(0xFF7F7F7FU.toInt() and 0xFFFFFF, mid and 0xFFFFFF)
    }

    @Test
    fun palette_has_twelve_distinct_opaque_colours() {
        assertEquals(12, TagColors.PALETTE.size)
        assertEquals(12, TagColors.PALETTE.toSet().size)
        assertTrue(TagColors.PALETTE.all { (it ushr 24) == 0xFF })
    }
}
