package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.Accent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.pow

/** Check the shipped XML (not a second copy of the palette) without an emulator. */
class AppearancePaletteTest {
    private fun styles(folder: String): Map<String, Map<String, String>> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$folder/appearance.xml"))
        val styles = document.getElementsByTagName("style")
        return (0 until styles.length).associate { i ->
            val style = styles.item(i) as Element
            val items = style.getElementsByTagName("item")
            style.getAttribute("name") to (0 until items.length).associate { j ->
                val item = items.item(j) as Element
                item.getAttribute("name") to item.textContent
            }
        }
    }

    private fun luminance(hex: String): Double {
        val (r, g, b) = hex.removePrefix("#").chunked(2).map {
            val c = it.toInt(16) / 255.0
            if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return r * 0.2126 + g * 0.7152 + b * 0.0722
    }

    @Test fun accentsHaveDistinctReadableDayAndNightRoles() {
        for (folder in listOf("values", "values-night")) {
            val styles = styles(folder)
            val primary = Accent.entries.map { accent ->
                val palette = styles.getValue("Accent_${accent.key}")
                for (role in listOf("Primary", "Secondary", "Tertiary")) {
                    for (suffix in listOf("", "Container")) {
                        val background = luminance(palette.getValue("color$role$suffix"))
                        val foreground = luminance(palette.getValue("colorOn$role$suffix"))
                        val ratio = (maxOf(background, foreground) + 0.05) / (minOf(background, foreground) + 0.05)
                        assertTrue("$folder $accent $role$suffix: $ratio", ratio >= 4.5)
                    }
                }
                palette.getValue("colorPrimary")
            }
            assertEquals(8, primary.distinct().size)
            if (folder == "values") assertEquals("#7C5CFF", primary.first())
        }
    }

    @Test fun amoledUsesBlackSurfacesWithVisibleBoundaries() {
        val black = styles("values").getValue("AppearanceAmoled")
        for (role in listOf("android:colorBackground", "android:windowBackground", "android:statusBarColor",
            "android:navigationBarColor", "colorSurface", "colorSurfaceContainer", "colorSurfaceContainerLowest")) {
            assertEquals(role, "#000000", black[role])
        }
        assertTrue(luminance(black.getValue("colorOutlineVariant")) > 0.05)
        assertTrue(luminance(black.getValue("colorOnSurface")) > 0.7)
    }
}
