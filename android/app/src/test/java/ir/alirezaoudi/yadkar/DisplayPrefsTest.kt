package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.Density
import ir.alirezaoudi.yadkar.data.DisplayPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The display settings are presentation only, so the parts worth pinning down are the arithmetic
 * (sizes, clamping) and the guarantee that the defaults reproduce the old screen exactly.
 */
class DisplayPrefsTest {

    @Test fun defaults_reproduce_the_previous_look() {
        val d = DisplayPrefs()
        assertEquals(Density.NORMAL, d.density)
        assertEquals(1f, d.fontScale, 0.0001f)
        assertTrue(d.showNotes)
        assertTrue(d.showSubtaskProgress)
        // The old card title came from a 17sp style, so the default must not change it.
        assertEquals(17f, d.titleSp(), 0.0001f)
    }

    @Test fun density_changes_title_size_and_padding() {
        assertTrue(Density.COMPACT.titleSp < Density.NORMAL.titleSp)
        assertTrue(Density.NORMAL.titleSp < Density.LARGE.titleSp)
        assertTrue(Density.COMPACT.cardPaddingDp < Density.LARGE.cardPaddingDp)
    }

    @Test fun font_scale_multiplies_the_density_size() {
        val d = DisplayPrefs(density = Density.LARGE, fontScale = 1.2f)
        assertEquals(24f, d.titleSp(), 0.0001f)
        assertEquals(18f, d.notesSp(), 0.0001f)
    }

    @Test fun scale_is_clamped_to_a_slider_step() {
        // Anything an old stored value or a rounding error produces snaps to a real step.
        assertEquals(0.85f, DisplayPrefs.clampScale(0.1f), 0.0001f)
        assertEquals(1.3f, DisplayPrefs.clampScale(4f), 0.0001f)
        assertEquals(1.05f, DisplayPrefs.clampScale(1.04f), 0.0001f)
    }

    @Test fun steps_cover_the_documented_range() {
        val steps = DisplayPrefs.FONT_STEPS
        assertEquals(0.85f, steps.first(), 0.0001f)
        assertEquals(1.30f, steps.last(), 0.0001f)
        assertEquals(10, steps.size)
        // Every step is exactly 0.05 apart, so the picker never shows a surprising number.
        steps.zipWithNext().forEach { (a, b) -> assertEquals(0.05f, b - a, 0.0001f) }
    }

    @Test fun hiding_the_helpers_is_independent_of_density() {
        val hidden = DisplayPrefs(showNotes = false, showSubtaskProgress = false)
        assertFalse(hidden.showNotes)
        assertFalse(hidden.showSubtaskProgress)
        // Hiding a preview must not resize the card: the title size is untouched.
        assertEquals(DisplayPrefs().titleSp(), hidden.titleSp(), 0.0001f)
    }
}
