package ir.alirezaoudi.yadkar.screenshots

import ir.alirezaoudi.yadkar.data.Priority
import ir.alirezaoudi.yadkar.data.Subtask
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
            subtasks = listOf(
                Subtask(title = "مرور فصل چهارم", done = true, sortOrder = 0),
                Subtask(title = "بارگذاری فایل نهایی", sortOrder = 1),
                Subtask(title = "ارسال برای استاد", sortOrder = 2),
            ),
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

    /**
     * Worst-case rows for the screenshot harness: content that is easy to clip, overflow or
     * overlap. Each task isolates one stress: a two-line title, a long single-line note, six
     * tags, a long project name and a task with every field populated.
     */
    fun edgeTasks(now: Long = System.currentTimeMillis()): List<Task> = listOf(
        Task(
            id = 201,
            title = "تحویل پروژهٔ پایانی درس ریاضی گسسته به همراه ارائهٔ شفاهی و دفترچهٔ محاسبات",
            notes = "دقیقاً همهٔ فصل‌ها را مرور کنم.",
            dueMillis = at(0, 18),
            hasTime = true,
            priority = Priority.URGENT,
            project = "دانشگاه",
            tags = listOf("پایان‌ترم"),
            remindMillis = at(0, 17, 30),
            pinned = true,
            createdAt = now - 6 * DAY,
        ),
        Task(
            id = 202,
            title = "یادداشت بلند",
            notes = "این یادداشت عمداً بلند است تا رفتار ellipsize و ارتفاع کارت وقتی متن یادداشت از عرض کارت بیشتر می‌شود بررسی شود؛ جمله ادامه دارد و ادامه دارد.",
            dueMillis = at(1, 9),
            hasTime = true,
            priority = Priority.MEDIUM,
            project = "خانه",
            createdAt = now - 3 * DAY,
        ),
        Task(
            id = 203,
            title = "برچسب‌های زیاد",
            dueMillis = at(2, 12),
            priority = Priority.HIGH,
            project = "خرید",
            tags = listOf("خانه", "خرید", "هفتگی", "خانواده", "مالی", "برنامه‌ریزی"),
            createdAt = now - 2 * DAY,
        ),
        Task(
            id = 204,
            title = "نام پروژهٔ بلند",
            dueMillis = at(0, 20),
            hasTime = true,
            priority = Priority.LOW,
            project = "پروژهٔ مشترک دانشکدهٔ علوم پایه با گروه ۲۴ دانشگاه فرهنگیان",
            createdAt = now - DAY,
        ),
        Task(
            id = 205,
            title = "همهٔ فیلدها پر",
            notes = "سنجش هم‌زمان سنجاق، برچسب، پروژه، اولویت، زمان و یادآوری در یک کارت.",
            dueMillis = at(0, 22, 15),
            hasTime = true,
            priority = Priority.URGENT,
            project = "یادکار",
            tags = listOf("آزمون", "چیدمان", "بصری"),
            remindMillis = at(0, 21, 30),
            pinned = true,
            repeatDays = 7,
            createdAt = now - 2 * DAY,
        ),
    )

    /** [edgeTasks] plus two finished rows so the «کارها» header numbers stay realistic. */
    fun edgeTasksFull(now: Long = System.currentTimeMillis()): List<Task> =
        edgeTasks(now) + tasks(now).filter { it.done }

    /** The palette shown in the screenshots — one colour per tag, like a real user would pick. */
    val tagColors: Map<String, String> = linkedMapOf(
        "پایان‌ترم" to "#EF4444",
        "درس" to "#2563EB",
        "تماس" to "#14B8A6",
        "قبض" to "#F59E0B",
        "جلسه" to "#A855F7",
    )

    /**
     * Cards that exercise every colour path at once: coloured tags, a tag with no colour, a long
     * tag, and a done card (whose chips dim). This is what the tags_colors_* shots render.
     */
    fun coloredTagTasks(now: Long = System.currentTimeMillis()): List<Task> = listOf(
        Task(
            id = 301,
            title = "تحویل پروژهٔ پایانی درس ریاضی",
            notes = "فصل ۴ و ۵ را کامل کنم و فایل را روی سامانه بارگذاری کنم.",
            dueMillis = at(0, 18),
            hasTime = true,
            priority = Priority.URGENT,
            project = "دانشگاه",
            tags = listOf("پایان‌ترم", "درس"),
            remindMillis = at(0, 17, 30),
        ),
        Task(
            id = 302,
            title = "جلسهٔ گروه ۲۴ دربارهٔ پوستر",
            dueMillis = at(0, 10),
            hasTime = true,
            priority = Priority.MEDIUM,
            project = "گروه",
            tags = listOf("جلسه", "بدون‌رنگ"),
        ),
        Task(
            id = 303,
            title = "پرداخت قبض اینترنت",
            dueMillis = at(4, 12),
            priority = Priority.HIGH,
            project = "خانه",
            tags = listOf("قبض"),
        ),
        Task(
            id = 304,
            title = "تماس با استاد دربارهٔ تاریخ امتحان",
            dueMillis = at(-2, 16),
            hasTime = true,
            priority = Priority.HIGH,
            project = "دانشگاه",
            tags = listOf("تماس", "درس", "برنامه‌ریزی هفتگی"),
        ),
        Task(
            id = 305,
            title = "نوشتن گزارش هفتگی",
            dueMillis = at(-1, 12),
            priority = Priority.LOW,
            project = "گروه",
            tags = listOf("جلسه", "درس"),
            done = true,
            doneAt = at(-1, 21),
        ),
    )
}
