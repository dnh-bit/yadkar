package ir.alirezaoudi.yadkar.screenshots

import android.content.Context
import android.view.View
import android.view.ViewGroup
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.LayoutDirection
import com.android.resources.NightMode
import org.junit.Assume
import org.junit.Rule

/**
 * Shared scaffolding for the visual-QA screenshots.
 *
 * Paparazzi renders the real layouts with LayoutLib on the JVM (no emulator, no device), using a
 * Pixel-sized portrait screen with RTL layout and a Persian locale so the shots look like the app
 * on an Iranian phone. Every screen is a plain layout inflated through [paparazzi] and filled with
 * sample data by hand, because the app's Fragments and Activities open
 * [ir.alirezaoudi.yadkar.data.Db] or touch system services that LayoutLib does not have.
 *
 * Paparazzi's default handler files each PNG under `build/reports/paparazzi/<variant>/images/` by
 * content hash and keeps the snapshot names in the generated run scripts; the Screenshots
 * workflow maps the two
 * back to readable names, so the artifact needs no HTML report.
 */
abstract class ScreenshotTestBase {

    protected val light: DeviceConfig = DeviceConfig.PIXEL.copy(
        screenWidth = 1080,
        screenHeight = 2280,
        softButtons = false,
        layoutDirection = LayoutDirection.RTL,
        locale = "fa-rIR",
        nightMode = NightMode.NOTNIGHT,
    )

    protected val dark: DeviceConfig = light.copy(nightMode = NightMode.NIGHT)

    /**
     * Scrolling screens (stats, settings) are taller than one phone screen; this renders the whole
     * page so nothing is cut off in review.
     */
    protected val tall: DeviceConfig = light.copy(screenHeight = 3400)

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = light,
        theme = "Theme.Yadkar",
        supportsRtl = true,
        // Without this Paparazzi shrinks every frame to a 1000 px thumbnail, which is useless
        // for spotting 12 sp text issues.
        useDeviceResolution = true,
    )

    protected val context: Context get() = paparazzi.context

    /**
     * Inflates a production layout. Paparazzi inflates without a parent, so `match_parent` on the
     * root would be dropped; the layout params are re-applied here so the screen fills the device.
     */
    protected fun <T : View> inflate(layoutId: Int, matchHeight: Boolean = true): T {
        val view = paparazzi.layoutInflater.inflate(layoutId, null, false) as T
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            if (matchHeight) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        return view
    }

    /** One snapshot in the light theme. */
    protected fun shot(name: String, view: View) {
        paparazzi.snapshot(view, name)
    }

    /** Same, for screens that must be built after the config is in place. */
    protected fun shot(name: String, build: () -> View) {
        paparazzi.snapshot(build(), name)
    }

    /** A scrolling screen rendered top to bottom, without a phone-height crop. */
    protected fun shotFull(name: String, build: () -> View) {
        config(tall, fresh = false)
        try {
            paparazzi.snapshot(build(), name)
        } finally {
            config(light, fresh = false)
        }
    }

    /** [shotFull] in the dark theme. */
    protected fun shotFullDark(name: String, build: () -> View) {
        config(tall.copy(nightMode = NightMode.NIGHT), fresh = false)
        try {
            paparazzi.snapshot(build(), name)
        } finally {
            config(light, fresh = false)
        }
    }

    /** The same screen again with `values-night` in effect. */
    protected fun shotDark(name: String, build: () -> View) {
        config(dark)
        try {
            paparazzi.snapshot(build(), name)
        } finally {
            config(light)
        }
    }

    private fun config(device: DeviceConfig, fresh: Boolean = true) {
        if (fresh) paparazzi.unsafeUpdateConfig(deviceConfig = device, theme = "Theme.Yadkar")
        else paparazzi.unsafeUpdateConfig(deviceConfig = device)
    }

    /**
     * A screen rendered with the system font size raised — the setting that actually breaks
     * Android layouts, because every text grows while paddings, fixed heights and chip rows do
     * not. Restores the default config afterwards so the next shot is unaffected.
     */
    protected fun shotScaled(
        name: String,
        scale: Float = 1.3f,
        dark: Boolean = false,
        tallScreen: Boolean = false,
        build: () -> View,
    ) {
        val base = if (tallScreen) tall else light
        val cfg = base.copy(
            fontScale = scale,
            nightMode = if (dark) NightMode.NIGHT else NightMode.NOTNIGHT,
        )
        config(cfg)
        try {
            paparazzi.snapshot(build(), name)
        } finally {
            config(light)
        }
    }

    /**
     * Guard for the regular CI run: the Gradle task excludes this package unless
     * `-Pyadkar.screenshots=true`, and this keeps the class inert even if it is executed.
     */
    protected fun assumeEnabled() {
        Assume.assumeTrue(
            "screenshot tests are opt-in: gradle testDebugUnitTest -Pyadkar.screenshots=true",
            System.getProperty("yadkar.screenshots") == "true",
        )
    }

}
