package ir.alirezaoudi.yadkar.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SwipePrefsTest {
    @Test fun rtlUsesPhysicalMotionNotStartAndEnd() {
        // MotionEvent.x increases to the right even in a Persian RTL layout.
        val prefs = SwipePrefs()
        assertEquals(SwipeAction.COMPLETE, prefs.actionFor(80f, done = false))
        assertEquals(SwipeAction.DELETE, prefs.actionFor(-80f, done = false))
        assertEquals(SwipeAction.NONE, prefs.actionFor(0f, done = false))
    }

    @Test fun storedActionsAreIndependentAndUnknownValuesFallBackPerSide() {
        assertEquals(SwipePrefs(), SwipePrefs.decode(null, null))
        assertEquals(SwipePrefs(), SwipePrefs.decode("?", ""))
        for (action in SwipeAction.entries) {
            val prefs = SwipePrefs.decode(action.name, "?")
            assertEquals(action, prefs.actionFor(20f, done = false))
            assertEquals(SwipeAction.DELETE, prefs.left)
            assertEquals(SwipePrefs(left = action), SwipePrefs.decode(null, action.name))
        }
    }

    @Test fun completedCardsBlockCompletionAndSnoozeOnly() {
        val prefs = SwipePrefs(right = SwipeAction.SNOOZE, left = SwipeAction.COMPLETE)
        assertEquals(SwipeAction.NONE, prefs.actionFor(20f, done = true))
        assertEquals(SwipeAction.NONE, prefs.actionFor(-20f, done = true))
        assertEquals(SwipeAction.SNOOZE, prefs.actionFor(20f, done = false))
        val other = SwipePrefs(right = SwipeAction.DELETE, left = SwipeAction.PIN)
        assertEquals(SwipeAction.DELETE, other.actionFor(20f, done = true))
        assertEquals(SwipeAction.PIN, other.actionFor(-20f, done = true))
    }
}
