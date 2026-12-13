package ir.alirezaoudi.yadkar.screenshots

import android.graphics.Canvas
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Accent
import ir.alirezaoudi.yadkar.data.Appearance
import ir.alirezaoudi.yadkar.data.SwipeAction
import ir.alirezaoudi.yadkar.data.ThemeMode
import ir.alirezaoudi.yadkar.ui.AppearancePanel
import ir.alirezaoudi.yadkar.ui.TaskCardAdapter
import ir.alirezaoudi.yadkar.ui.TaskSwipe
import ir.alirezaoudi.yadkar.ui.renderSelectionBar
import org.junit.Test

class StageAScreensTest : ScreenshotTestBase() {
    private fun settings(mode: ThemeMode, accent: Accent): View {
        val appearance = Appearance(mode, accent)
        AppearancePanel.applyTheme(context, appearance)
        return ScreenFillerScreens.settings(inflate(R.layout.activity_settings), appearance)
    }

    @Test fun appearanceLight() {
        assumeEnabled()
        shot("appearance_light") { settings(ThemeMode.LIGHT, Accent.PURPLE) }
    }
    @Test fun appearanceDark() {
        assumeEnabled()
        shotDark("appearance_dark") { settings(ThemeMode.DARK, Accent.BLUE) }
    }
    @Test fun appearanceAmoled() {
        assumeEnabled()
        shotDark("appearance_amoled") { settings(ThemeMode.AMOLED, Accent.TEAL) }
    }

    private fun list(): View {
        AppearancePanel.applyTheme(context, Appearance(ThemeMode.AMOLED, Accent.TEAL))
        return ScreenFiller.tasksScreen(inflate(R.layout.fragment_tasks), Samples.tasks(), R.string.tab_tasks, grouped = true)
    }

    @Test fun amoledTasks() {
        assumeEnabled()
        shotDark("tasks_amoled_teal") { list() }
    }

    @Test fun selection() {
        assumeEnabled()
        shotDark("selection_amoled") {
            val root = list()
            val adapter = root.findViewById<RecyclerView>(R.id.rv_tasks).adapter as TaskCardAdapter
            val ids = (0 until adapter.itemCount).mapNotNull { adapter.taskAt(it)?.id }.take(3).toSet()
            check(ids.size == 3)
            adapter.setSelection(ids)
            renderSelectionBar(root, ids.size, true)
            root
        }
    }

    @Test fun swipe() {
        assumeEnabled()
        shotDark("swipe_rtl") {
            val root = list()
            root.findViewById<RecyclerView>(R.id.rv_tasks).addItemDecoration(object : RecyclerView.ItemDecoration() {
                override fun onDraw(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
                    val rows = (0 until parent.childCount).map { parent.getChildAt(it) }.filter { it.id == R.id.taskCard }
                    rows.take(2).forEachIndexed { i, card ->
                        val dx = card.width * (if (i == 0) .32f else -.32f)
                        card.translationX = dx
                        TaskSwipe.draw(c, card, dx, if (i == 0) SwipeAction.COMPLETE else SwipeAction.DELETE)
                    }
                }
            })
            root
        }
    }
}
