package ir.alirezaoudi.yadkar.screenshots

import ir.alirezaoudi.yadkar.data.Priority
import ir.alirezaoudi.yadkar.data.Task
import java.util.Calendar

/**
 * Realistic Persian sample data for the screenshots. Everything is relative to "now" so the
 * shots keep showing امروز / عقب‌افتاده no matter which day CI runs.
 */
object Samples {

    private const val DAY = 24 * 60 * 60 * 1000L

    private fun at(dayOffset: Int, hour: Int = 12, minute: Int = 0): Long =
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    /** The full task list shown on the «کارها» tab. */
    fun tasks(now: Long = System.currentTimeMillis()): List<Task> = listOf(
        Task(
            id = 1,
            title = "تحویل پروژهٔ پایانی درس ریاضی",
            notes = "فصل ۴ و ۵ را کامل کنم و فایل را روی سامانه بارگذاری کنم.",
            dueMillis = at(0, 18),
            hasTime = true,
            priority = Priority.URGENT,
            project = "دانشگاه",
            tags = listOf("پایان‌ترم", "درس"),
            remindMillis = at(0, 17, 30),
            pinned = true,
        ),
        Task(
            id = 2,
            title = "خرید دفتر و خودکار برای کلاس",
            dueMillis = at(0, 10),
            priority = Priority.MEDIUM,
            project = "خرید",
            createdAt = now - 5 * DAY,
        ),
        Task(
            id = 3,
            title = "تماس با استاد دربارهٔ تاریخ امتحان",
            notes = "سؤال‌های فصل آخر را هم بپرسم.",
            dueMillis = at(-2, 16),
            hasTime = true,
            priority = Priority.HIGH,
            project = "دانشگاه",
            tags = listOf("تماس"),
            createdAt = now - 4 * DAY,
        ),
        Task(
            id = 4,
            title = "مرور جزوهٔ برنامه‌نویسی",
            dueMillis = at(1, 9),
            hasTime = true,
            priority = Priority.LOW,
            project = "مطالعه",
            createdAt = now - 3 * DAY,
        ),
        Task(
            id = 5,
            title = "پرداخت قبض اینترنت",
            dueMillis = at(4, 12),
            priority = Priority.HIGH,
            project = "خانه",
            tags = listOf("قبض"),
            remindMillis = at(3, 20),
            createdAt = now - 2 * DAY,
        ),
        Task(
            id = 6,
            title = "جلسهٔ گروه ۲۴ دربارهٔ پوستر",
            notes = "ساعت ۱۰ در دانشکده، ساعت را از قبل هماهنگ کنم.",
            dueMillis = at(0, 10),
            hasTime = true,
            project = "گروه",
            tags = listOf("جلسه"),
            createdAt = now - 2 * DAY,
        ),
        Task(
            id = 7,
            title = "ویرایش فایل‌های اپ یادکار",
            dueMillis = at(2, 15),
            priority = Priority.MEDIUM,
            project = "یادکار",
            createdAt = now - DAY,
        ),
        Task(
            id = 8,
            title = "نوشتن گزارش هفتگی",
            dueMillis = at(-1, 12),
            priority = Priority.LOW,
            project = "گروه",
            done = true,
            doneAt = at(-1, 21),
            createdAt = now - 6 * DAY,
        ),
        Task(
            id = 9,
            title = "تمرین فارسی با خانواده",
            dueMillis = at(0, 21),
            hasTime = true,
            project = "خانه",
            done = true,
            doneAt = at(0, 9),
            createdAt = now - 6 * DAY,
        ),
    )

    /** A done task and an open one, side by side for the single-card shot. */
    fun cardPair(now: Long = System.currentTimeMillis()): List<Task> = listOf(
        tasks(now)[0],
        tasks(now)[7],
    )

    /** Completion events spread over the last eight weeks so the charts have shape. */
    fun history(now: Long = System.currentTimeMillis()): List<Task> {
        val pattern = listOf(3, 0, 2, 5, 1, 0, 4, 2, 6, 0, 1, 3, 2, 0, 0, 4, 5, 1, 2, 3, 0, 2, 1, 4)
        val out = ArrayList<Task>(pattern.size)
        pattern.forEachIndexed { index, count ->
            repeat(count) { n ->
                val done = at(-index, 20, n * 7)
                out += Task(
                    id = 100L + index * 10 + n,
                    title = "کار انجام‌شدهٔ ${index + 1}",
                    dueMillis = done,
                    done = true,
                    doneAt = done,
                    createdAt = done - DAY,
                )
            }
        }
        return out
    }

    /** Everything the stats screen needs: open work, overdue work and history. */
    fun statsTasks(now: Long = System.currentTimeMillis()): List<Task> =
        tasks(now) + history(now)
}
