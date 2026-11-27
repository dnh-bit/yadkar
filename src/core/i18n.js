/**
 * i18n — Persian-first, English second. No external deps.
 */
import { faDigits, normalizeDigits } from './text.js';

export const LANGS = ['fa', 'en'];

const STRINGS = {
  fa: {
    appName: 'یادکار',
    tagline: 'یادآوری و برنامه‌ریزی کارهای شخصی',
    // nav
    inbox: 'صندوق ورودی', today: 'امروز', upcoming: 'پیش‌رو', overdue: 'عقب‌افتاده',
    next7: '۷ روز آینده', calendar: 'تقویم', kanban: 'کانبان', projects: 'پروژه‌ها',
    tags: 'برچسب‌ها', completed: 'انجام‌شده', trash: 'زباله‌دان', stats: 'آمار',
    settings: 'تنظیمات', all: 'همه', archived: 'بایگانی',
    // actions
    addTask: 'افزودن کار', newTask: 'کار جدید', save: 'ذخیره', cancel: 'لغو', delete: 'حذف',
    restore: 'بازگردانی', edit: 'ویرایش', complete: 'انجام شد', reopen: 'بازکردن',
    pin: 'پین', unpin: 'برداشتن پین', archive: 'بایگانی', search: 'جستجو…',
    exportData: 'خروجی پشتیبان (JSON)', importData: 'وارد کردن پشتیبان',
    emptyTrash: 'پاک‌سازی زباله‌دان', clearFilters: 'پاک کردن فیلترها',
    // fields
    title: 'عنوان', notes: 'یادداشت', dueDate: 'تاریخ مهلت', dueTime: 'ساعت',
    allDay: 'تمام‌روز', priority: 'اولویت', project: 'پروژه', projectName: 'نام پروژه',
    tagList: 'برچسب‌ها (با کاما جدا کنید)', tagsField: 'برچسب‌ها',
    recurrence: 'تکرار', noRecurrence: 'بدون تکرار', daily: 'هر روز', weekly: 'هر هفته',
    monthly: 'هر ماه', yearly: 'هر سال', everyN: 'هر', reminder: 'یادآوری',
    reminders: 'یادآوری‌ها', subtasks: 'زیرکارها', addSubtask: 'افزودن زیرکار',
    estimateMinutes: 'زمان تخمینی (دقیقه)', startDate: 'تاریخ شروع',
    // priorities
    prio_none: 'عادی', prio_low: 'کم', prio_medium: 'متوسط', prio_high: 'زیاد', prio_urgent: 'فوری',
    // status kanban
    status_todo: 'انجام‌نشده', status_doing: 'در حال انجام', status_done: 'انجام‌شده',
    // reminders options
    remindAtTime: 'در لحظه', remind5: '۵ دقیقه قبل', remind15: '۱۵ دقیقه قبل',
    remind30: '۳۰ دقیقه قبل', remind60: '۱ ساعت قبل', remind1440: '۱ روز قبل',
    snooze: 'تعویق', snooze15: '۱۵ دقیقه', snooze60: '۱ ساعت', snooze1440: '۱ روز',
    notificationTitle: 'یادکار', noTasks: 'کاری نیست 🎉', noResults: 'نتیجه‌ای نیست',
    quickAddPlaceholder: 'مثلاً: خرید نان فردا ساعت ۵',
    // settings
    language: 'زبان', theme: 'پوسته', themeLight: 'روشن', themeDark: 'تاریک', themeAuto: 'خودکار',
    calendarSystem: 'تقویم', calJalali: 'شمسی', calGregorian: 'میلادی',
    firstDayOfWeek: 'شروع هفته', saturday: 'شنبه', sunday: 'یکشنبه', monday: 'دوشنبه',
    notifications: 'اعلان‌ها', enableNotifications: 'فعال کردن اعلان‌های مرورگر',
    // stats
    completedInRange: 'انجام‌شده در ۷ روز', streak: 'روز پیاپی', completionRate: 'نرخ تکمیل',
    activeCount: 'فعال', overdueCount: 'عقب‌افتاده', estimateTotal: 'زمان تخمینی',
    dueTodayCount: 'سررسید امروز', // misc
    // misc
    sort: 'مرتب‌سازی', sortManual: 'دستی', sortDue: 'مهلت', sortPriority: 'اولویت',
    sortCreated: 'تاریخ ایجاد', sortTitle: 'عنوان', sortProject: 'پروژه',
    filterPriority: 'اولویت', filterProject: 'پروژه', filterTag: 'برچسب', filterStatus: 'وضعیت',
    todaySection: 'امروز', tomorrowSection: 'فردا', overdueSection: 'عقب‌افتاده', noDateSection: 'بدون مهلت',
    createdAt: 'ایجاد', updatedAt: 'ویرایش', completedAt: 'انجام',
    confirmDeleteForever: 'حذف برای همیشه؟', confirmEmptyTrash: 'پاک‌سازی همهٔ زباله‌دان؟',
    minutes: 'دقیقه', hours: 'ساعت', days: 'روز', weeks: 'هفته',
    progress: 'پیشرفت', subtasksProgress: 'زیرکارها', noProject: 'بدون پروژه',
    undo: 'برگردان', done: 'تمام', moveTo: 'انتقال به',
    updateAvailable: 'نسخهٔ جدید موجود است', updateLatest: 'به‌روز است', updateCheckFailed: 'بررسی به‌روزرسانی ناموفق',
  },
  en: {
    appName: 'Yadkar', tagline: 'Personal reminders & task planner',
    inbox: 'Inbox', today: 'Today', upcoming: 'Upcoming', overdue: 'Overdue',
    next7: 'Next 7 days', calendar: 'Calendar', kanban: 'Kanban', projects: 'Projects',
    tags: 'Tags', completed: 'Completed', trash: 'Trash', stats: 'Stats',
    settings: 'Settings', all: 'All', archived: 'Archived',
    addTask: 'Add task', newTask: 'New task', save: 'Save', cancel: 'Cancel', delete: 'Delete',
    restore: 'Restore', edit: 'Edit', complete: 'Complete', reopen: 'Reopen',
    pin: 'Pin', unpin: 'Unpin', archive: 'Archive', search: 'Search…',
    exportData: 'Export backup (JSON)', importData: 'Import backup',
    emptyTrash: 'Empty trash', clearFilters: 'Clear filters',
    title: 'Title', notes: 'Notes', dueDate: 'Due date', dueTime: 'Time',
    allDay: 'All day', priority: 'Priority', project: 'Project', projectName: 'Project name',
    tagList: 'Tags (comma separated)', tagsField: 'Tags',
    recurrence: 'Repeat', noRecurrence: 'No repeat', daily: 'Daily', weekly: 'Weekly',
    monthly: 'Monthly', yearly: 'Yearly', everyN: 'Every', reminder: 'Reminder',
    reminders: 'Reminders', subtasks: 'Subtasks', addSubtask: 'Add subtask',
    estimateMinutes: 'Estimate (minutes)', startDate: 'Start date',
    prio_none: 'None', prio_low: 'Low', prio_medium: 'Medium', prio_high: 'High', prio_urgent: 'Urgent',
    status_todo: 'To do', status_doing: 'Doing', status_done: 'Done',
    remindAtTime: 'At time', remind5: '5 min before', remind15: '15 min before',
    remind30: '30 min before', remind60: '1 hour before', remind1440: '1 day before',
    snooze: 'Snooze', snooze15: '15 min', snooze60: '1 hour', snooze1440: '1 day',
    notificationTitle: 'Yadkar', noTasks: 'Nothing here 🎉', noResults: 'No results',
    quickAddPlaceholder: 'e.g. buy milk tomorrow 5pm',
    language: 'Language', theme: 'Theme', themeLight: 'Light', themeDark: 'Dark', themeAuto: 'Auto',
    calendarSystem: 'Calendar', calJalali: 'Jalali (Persian)', calGregorian: 'Gregorian',
    firstDayOfWeek: 'First day of week', saturday: 'Saturday', sunday: 'Sunday', monday: 'Monday',
    notifications: 'Notifications', enableNotifications: 'Enable browser notifications',
    completedInRange: 'Done in 7 days', streak: 'Day streak', completionRate: 'Completion rate',
    activeCount: 'Active', overdueCount: 'Overdue', estimateTotal: 'Estimate',
    dueTodayCount: 'Due today',
    sort: 'Sort', sortManual: 'Manual', sortDue: 'Due', sortPriority: 'Priority',
    sortCreated: 'Created', sortTitle: 'Title', sortProject: 'Project',
    filterPriority: 'Priority', filterProject: 'Project', filterTag: 'Tag', filterStatus: 'Status',
    todaySection: 'Today', tomorrowSection: 'Tomorrow', overdueSection: 'Overdue', noDateSection: 'No date',
    createdAt: 'Created', updatedAt: 'Updated', completedAt: 'Completed',
    confirmDeleteForever: 'Delete forever?', confirmEmptyTrash: 'Empty entire trash?',
    minutes: 'min', hours: 'hr', days: 'd', weeks: 'w',
    progress: 'Progress', subtasksProgress: 'Subtasks', noProject: 'No project',
    undo: 'Undo', done: 'Done', moveTo: 'Move to',
    updateAvailable: 'Update available', updateLatest: 'Up to date', updateCheckFailed: 'Update check failed',
  },
};

export function t(key, lang = 'fa', vars = null) {
  const table = STRINGS[lang] ?? STRINGS.fa;
  let s = table[key] ?? STRINGS.fa[key] ?? key;
  if (vars) for (const [k, v] of Object.entries(vars)) s = s.replaceAll(`{${k}}`, String(v));
  return s;
}

/** Localize digits per language. */
export function localizeDigits(str, lang) {
  return lang === 'fa' ? faDigits(normalizeDigits(str)) : normalizeDigits(str);
}

export function weekdayNames(lang, firstDayOfWeek = 6) {
  const fa = ['یکشنبه', 'دوشنبه', 'سه‌شنبه', 'چهارشنبه', 'پنجشنبه', 'جمعه', 'شنبه'];
  const en = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
  const names = lang === 'fa' ? fa : en;
  const out = [];
  for (let i = 0; i < 7; i++) out.push(names[(firstDayOfWeek + i) % 7]);
  return out;
}

export function direction(lang) { return lang === 'fa' ? 'rtl' : 'ltr'; }
