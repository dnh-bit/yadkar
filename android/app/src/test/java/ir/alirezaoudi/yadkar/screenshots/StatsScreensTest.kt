package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import ir.alirezaoudi.yadkar.R
import org.junit.Test

/** Stats: cards, streak, weekly bars and the 12-week heatmap, plus the empty variant. */
class StatsScreensTest : ScreenshotTestBase() {

    @Test
    fun stats_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotFull("stats_light") {
            ScreenFillerScreens.stats(inflate<View>(R.layout.fragment_stats), Samples.statsTasks(now), now)
        }
    }

    @Test
    fun stats_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotFullDark("stats_dark") {
            ScreenFillerScreens.stats(inflate<View>(R.layout.fragment_stats), Samples.statsTasks(now), now)
        }
    }

    @Test
    fun stats_empty() {
        assumeEnabled()
        shotFull("stats_empty") { ScreenFillerScreens.stats(inflate<View>(R.layout.fragment_stats), emptyList()) }
    }
}
