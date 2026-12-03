package ir.alirezaoudi.yadkar.screenshots

import android.content.Context
import android.view.View
import android.view.ViewGroup
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.Snapshot
import app.cash.paparazzi.SnapshotHandler
import com.android.resources.LayoutDirection
import com.android.resources.NightMode
import org.junit.Assume
import org.junit.Rule
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Shared scaffolding for the visual-QA screenshots.
 *
 * Paparazzi renders the real layouts with LayoutLib on the JVM (no emulator, no device), using a
 * Pixel-sized portrait screen with RTL layout and a Persian locale so the shots look like the app
 * on an Iranian phone. Every screen is a plain layout inflated through [paparazzi] and filled with
 * sample data by hand, because the app's Fragments and Activities open
 * [ir.alirezaoudi.yadkar.data.Db] or touch system services that LayoutLib does not have.
 *
 * PNGs land in `app/build/screenshots/` named `<TestClass>_<snapshot>.png`, so the CI artifact is
 * readable without opening Paparazzi's HTML report.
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

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = light,
        theme = "Theme.Yadkar",
        supportsRtl = true,
        snapshotHandler = PngWriter(
            // The plugin exposes the module build dir; falling back keeps a plain `gradle test` working.
            File(System.getProperty("paparazzi.build.dir") ?: "build", "screenshots"),
        ),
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

    /** The same screen again with `values-night` in effect. */
    protected fun shotDark(name: String, build: () -> View) {
        paparazzi.unsafeUpdateConfig(deviceConfig = dark, theme = "Theme.Yadkar")
        try {
            paparazzi.snapshot(build(), name)
        } finally {
            paparazzi.unsafeUpdateConfig(deviceConfig = light, theme = "Theme.Yadkar")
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

    private class PngWriter(private val dir: File) : SnapshotHandler {
        override fun newFrameHandler(
            snapshot: Snapshot,
            frameCount: Int,
            fps: Int,
        ): SnapshotHandler.FrameHandler = object : SnapshotHandler.FrameHandler {
            override fun handle(image: BufferedImage) {
                dir.mkdirs()
                val label = snapshot.name ?: snapshot.testName.methodName
                ImageIO.write(image, "png", File(dir, "${snapshot.testName.className}_$label.png"))
            }

            override fun close() = Unit
        }

        override fun close() = Unit
    }
}
