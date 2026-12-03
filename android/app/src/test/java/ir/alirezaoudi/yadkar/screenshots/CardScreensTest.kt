package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import ir.alirezaoudi.yadkar.R
import org.junit.Test

/** A single task card on its own: normal, done, plus the whole component set. */
class CardScreensTest : ScreenshotTestBase() {

    @Test
    fun card_states_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shot("card_states_light", ScreenFiller.cardColumn(context, Samples.cardPair(now)))
    }

    @Test
    fun card_states_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotDark("card_states_dark") { ScreenFiller.cardColumn(context, Samples.cardPair(now)) }
    }

    @Test
    fun card_all_priorities() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shot("card_all_priorities", ScreenFiller.cardColumn(context, Samples.tasks(now).take(6)))
    }
}
