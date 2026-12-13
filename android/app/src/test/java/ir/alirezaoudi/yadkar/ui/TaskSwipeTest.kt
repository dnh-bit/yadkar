package ir.alirezaoudi.yadkar.ui

import ir.alirezaoudi.yadkar.data.SwipeAction
import ir.alirezaoudi.yadkar.data.SwipePrefs
import ir.alirezaoudi.yadkar.data.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TaskSwipeTest {
    private val task = Task(id = 5, title = "کار")
    private val prefs = SwipePrefs()

    @Test fun rtlRightSwipeRevealsLeftEdgeAndViceVersa() {
        // A padded RecyclerView: the card spans x=16..336.
        assertEquals(16f, revealLeft(16f, 336f, 90f), 0f)
        assertEquals(246f, revealLeft(16f, 336f, -90f), 0f)
    }

    @Test fun waitForSlopThenYieldDiagonalScrollAndLongPress() {
        fun decide(x: Float, y: Float, elapsed: Long = 50) =
            swipeIntent(x, y, slop = 8, elapsed = elapsed, longPress = 500)
        assertEquals(SwipeIntent.WAIT, decide(6f, 1f))
        assertEquals(SwipeIntent.YIELD, decide(3f, -10f))
        assertEquals(SwipeIntent.YIELD, decide(-18f, 17f))
        assertEquals(SwipeIntent.YIELD, decide(30f, 2f, 500))
        assertEquals(SwipeIntent.DRAG, decide(30f, 2f))
        assertEquals(SwipeIntent.DRAG, decide(-30f, -2f))
    }

    @Test fun rightDragCannotTurnIntoADeleteWhenCrossingTheOrigin() {
        val drag = SwipeDrag(task, prefs, firstDx = 12f, threshold = 100f)
        assertEquals(SwipeAction.COMPLETE, drag.action)
        assertEquals(0f, drag.offset(-150f), 0f)
        assertNull(drag.target(task, drag.offset(-150f)))
        assertNull(drag.target(task, drag.offset(99f)))
        assertSame(task, drag.target(task, drag.offset(100f)))
    }

    @Test fun settlingOnlyDispatchesToTheSameStillEligibleTask() {
        val drag = SwipeDrag(task, prefs, firstDx = 12f, threshold = 100f)
        val offset = drag.offset(240f)
        assertNull(drag.target(null, offset))
        assertNull(drag.target(task.copy(id = 6), offset))
        assertNull(drag.target(task.copy(done = true), offset))
        val updated = task.copy(title = "ویرایش")
        assertSame(updated, drag.target(updated, offset))
    }

    @Test fun physicalLeftCanBeDisabledOrDeleteEvenOnADoneTask() {
        val done = task.copy(done = true)
        val off = SwipeDrag(done, prefs.copy(left = SwipeAction.NONE), -10f, 100f)
        assertEquals(0f, off.offset(-200f), 0f)
        assertNull(off.target(done, -200f))
        val drag = SwipeDrag(done, prefs, -10f, 100f)
        assertEquals(SwipeAction.DELETE, drag.action)
        assertNull(drag.target(done, drag.offset(-90f)))
        assertSame(done, drag.target(done, drag.offset(-110f)))
    }
}
