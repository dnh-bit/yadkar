package ir.alirezaoudi.yadkar.data

import android.content.Context

enum class SwipeAction { COMPLETE, DELETE, SNOOZE, PIN, NONE }

data class SwipePrefs(
    val right: SwipeAction = SwipeAction.COMPLETE,
    val left: SwipeAction = SwipeAction.DELETE,
) {
    /** Physical screen coordinates: never swap these for RTL. */
    fun actionFor(dx: Float, done: Boolean): SwipeAction {
        val action = when {
            dx > 0f -> right
            dx < 0f -> left
            else -> SwipeAction.NONE
        }
        if (done && (action == SwipeAction.COMPLETE || action == SwipeAction.SNOOZE)) {
            return SwipeAction.NONE
        }
        return action
    }

    companion object {
        private const val RIGHT = "swipe_right"
        private const val LEFT = "swipe_left"

        internal fun decode(right: String?, left: String?): SwipePrefs {
            val defaults = SwipePrefs()
            return SwipePrefs(
                SwipeAction.entries.firstOrNull { it.name == right } ?: defaults.right,
                SwipeAction.entries.firstOrNull { it.name == left } ?: defaults.left,
            )
        }

        fun load(ctx: Context): SwipePrefs {
            val prefs = ctx.getSharedPreferences("yadkar", Context.MODE_PRIVATE)
            return decode(prefs.getString(RIGHT, null), prefs.getString(LEFT, null))
        }

        fun save(ctx: Context, value: SwipePrefs) {
            ctx.getSharedPreferences("yadkar", Context.MODE_PRIVATE).edit()
                .putString(RIGHT, value.right.name)
                .putString(LEFT, value.left.name)
                .apply()
        }
    }
}
