package ir.alirezaoudi.yadkar

import android.content.SharedPreferences
import ir.alirezaoudi.yadkar.data.Accent
import ir.alirezaoudi.yadkar.data.Appearance
import ir.alirezaoudi.yadkar.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class AppearanceTest {
    private val values = mutableMapOf<String, Any>()
    private val pending = mutableMapOf<String, String>()

    // Exercise the production read/write path on the JVM, without an Android Context.
    private val prefs = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(SharedPreferences::class.java, SharedPreferences.Editor::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getAll" -> values.toMap()
            "edit" -> proxy
            "putString" -> { pending[args[0] as String] = args[1] as String; proxy }
            "apply" -> { values.putAll(pending); pending.clear() }
            else -> error("Unexpected call: $method")
        }
    } as SharedPreferences

    @Test fun existingInstallsFollowSystemWithBrandPurple() {
        assertEquals(Appearance(ThemeMode.SYSTEM, Accent.PURPLE), Appearance.load(prefs))
        assertEquals(Appearance(), Appearance.load(prefs))
        assertEquals(8, Accent.entries.size)
    }

    @Test fun onlySystemModeTracksTheDeviceAndAmoledAlwaysUsesNightResources() {
        assertEquals(null, ThemeMode.SYSTEM.nightOverride)
        assertEquals(false, ThemeMode.LIGHT.nightOverride)
        assertEquals(true, ThemeMode.DARK.nightOverride)
        assertEquals(true, ThemeMode.AMOLED.nightOverride)
    }

    @Test fun everyCombinationRoundTripsWithoutChangingOtherSettings() {
        values["display_density"] = "compact"
        for (mode in ThemeMode.entries) for (accent in Accent.entries) {
            val chosen = Appearance(mode, accent)
            Appearance.save(prefs, chosen)
            assertEquals(chosen, Appearance.load(prefs))
            assertEquals("compact", values["display_density"])
        }
    }

    @Test fun unknownOrMalformedKeysFallBackIndependently() {
        values["appearance_mode"] = "future"
        values["appearance_accent"] = "teal"
        assertEquals(Appearance(ThemeMode.SYSTEM, Accent.TEAL), Appearance.load(prefs))
        values["appearance_mode"] = "amoled"
        values["appearance_accent"] = 42
        assertEquals(Appearance(ThemeMode.AMOLED, Accent.PURPLE), Appearance.load(prefs))
    }
}
