# یادکار (Yadkar)

<div dir="rtl">

**برنامهٔ یادآوری و برنامه‌ریزی کارهای شخصی — قدرتمند، آفلاین، بدون وابستگی، فارسی‌اول.**

یادکار یک **PWA** (Progressive Web App) و یک پوستهٔ **اندروید WebView** است که روی هر دستگاهی اجرا می‌شود،
کاملاً آفلاین کار می‌کند، **هیچ سروری ندارد** و داده‌های تو فقط روی خودِ دستگاهت باقی می‌مانند.
بدون `npm install`، بدون مرحلهٔ build برای اجرا، صفر وابستگی شخص‌ثالث، بدون ردیابی و تله‌متری.

</div>

**Personal reminders & task planner — powerful, offline-first, zero-dependency, Persian-first.**
A PWA + Android WebView shell. Runs anywhere, works fully offline, **no backend**; your data stays on your device.
No `npm install`, no build step to run, zero third-party runtime dependencies, no tracking/telemetry.

![CI](https://github.com/dnh-bit/yadkar/actions/workflows/ci.yml/badge.svg)
![Android APK](https://github.com/dnh-bit/yadkar/actions/workflows/android.yml/badge.svg)
![License](https://img.shields.io/badge/license-MIT-green)
![Version](https://img.shields.io/badge/version-0.0.1-blue)
![Zero deps](https://img.shields.io/badge/dependencies-0-brightgreen)
![PWA](https://img.shields.io/badge/PWA-offline-5A0FC8)
![Android](https://img.shields.io/badge/Android-APK-3DDC84)
![Language](https://img.shields.io/badge/i18n-fa%20%2F%20en-orange)

**دانلود انتشار / Release:** نسخهٔ تازه هنوز منتشر نشده — پس از انتشار، لینک آخرین ریلیز روی صفحهٔ [Releases](https://github.com/dnh-bit/yadkar/releases) قرار می‌گیرد (نسخه‌بندی از `0.0.1` و `versionCode 1` بازنشانی شده است؛ تاریخچه در [CHANGELOG.md](CHANGELOG.md)).

---

## 📸 نماگرفت‌ها / Screenshots

| صندوق ورودی / Inbox | کانبان / Kanban |
|---|---|
| ![Inbox](docs/screenshots/inbox.png) | ![Kanban](docs/screenshots/kanban.png) |
| **تقویم شمسی / Jalali calendar** | **آمار / Stats** |
| ![Calendar](docs/screenshots/calendar.png) | ![Stats](docs/screenshots/stats.png) |

*(نماگرفت‌ها واقعی از خودِ اپ با دادهٔ نمونه گرفته شده‌اند.)*

---

## فهرست مطالب / Contents

- [ویژگی‌ها / Features](#-ویژگی‌ها--features)
- [افزودن سریع زبان طبیعی / Natural-language quick add](#-افزودن-سریع-زبان-طبیعی--natural-language-quick-add)
- [نماها / Views](#-نماها--views)
- [اجرا / Run](#-اجرا--run)
- [نصب اپ اندروید / Android APK](#-نصب-اپ-اندروید-apk--android-apk)
- [تست / Tests](#-تست--tests)
- [پشتیبان / Backup](#-پشتیبان--backup)
- [ساخت / Build](#-ساخت--build)
- [معماری / Architecture](#-معماری--architecture)
- [میانبرهای صفحه‌کلید / Keyboard shortcuts](#-میانبرهای-صفحه‌کلید--keyboard-shortcuts)
- [حریم خصوصی و امنیت / Privacy & security](#-حریم-خصوصی-و-امنیت--privacy--security)
- [پیکربندی / Configuration](#-پیکربندی--configuration)
- [پشته / Stack](#-پشته--stack)
- [مشارکت / Contributing](#-مشارکت--contributing)
- [مجوز / License](#-مجوز--license)

---

## ✨ ویژگی‌ها / Features

### کارها / Tasks
- **عنوان، یادداشت، مهلت** (تاریخ + ساعت یا تمام‌روز)، **تاریخ شروع**، **اولویت ۵ سطحی** (عادی/کم/متوسط/زیاد/فوری).
- **پروژه**، **برچسب‌ها** (چندگانه)، **پین**، **بایگانی**، **زباله‌دان با بازگردانی**، **حذف برای همیشه**.
- **زیرکارها (Subtasks)** با پیشرفت نمایشی، **زمان تخمینی**، **مرتب‌سازی دستی**، **کانبان** (انجام‌نشده / در حال انجام / انجام‌شده).
- وضعیت **انجام‌شده/بازکردن**، مهرهای زمانی **ایجاد/ویرایش/انجام**.

### 🔁 تکرار / Recurrence
- **روزانه**، **هفتگی** (انتخاب روزهای هفته)، **ماهانه** (روز ماه با کلمپ به ماه‌های کوتاه)، **سالانه**.
- **هر N** (هر ۲ روز، هر ۳ هفته، هر ۶ ماه…)، پایان با **تاریخ** یا **تعداد نمونه**.
- مبنای زمان‌بندی: **بر مهلت** یا **بر زمان تکمیل**.
- انجامِ یک نمونهٔ تکرارشونده → **نمونهٔ بعدی خودکار ساخته می‌شود** (مهلت جابه‌جا، یادآوری‌ها ریست، سابقهٔ تکمیل شمرده می‌شود).

### 🔔 یادآوری‌ها / Reminders
- **چند یادآوری به ازای هر کار**: در لحظه / ۵ / ۱۵ / ۳۰ دقیقه قبل / ۱ ساعت قبل / ۱ روز قبل (یا offset دلخواه / زمان مطلق).
- **اعلان مرورگر** (Notification API) + **اعلان درون‌برنامه‌ای**، **تعویق (Snooze)** ۱۵دقیقه/۱ساعت/۱روز.
- **بدون ارسال تکراری** (fired state ماندگار + dedupe)، **پنجرهٔ مهرِ زمانی** برای زمانی که برنامه بسته بوده، کار کامل‌شده را نادیده می‌گیرد.
- منطق یادآوری **خالص** (بدون API مرورگر در هسته) و کاملاً تست‌شده.

### 📅 تقویم / Calendar
- **تقویم شمسی (جلالی) دقیق** + **میلادی**، سوییچ‌پذیر. تبدیل با الگوریتم **Borkowski** (مطابق `jalaali-js`، **۰ اختلاف** با کتابخانهٔ مرجع).
- **نمای ماهانه**، شروع هفته قابل‌تنظیم (شنبه/یکشنبه/دوشنبه)، افزودن کار با کلیک روی روز، نمایش مهلت‌ها.
- نام ماه‌های شمسی (فارسی/انگلیسی)، هفتهٔ شمسی از شنبه.

### 🔍 جستجو و فیلتر / Search & filter
- **جستجوی نرمال‌شدهٔ فارسی**: ي/ى→ی، ك→ک، ة→ه، آ/أ/إ→ا، حذف اعراب و کشیده، **نیم‌فاصله**→فاصله، **ارقام فارسی/عربی‌هندی**→لاتین، کوچک‌نویسی لاتین. همهٔ کلمات باید مطابقت داشته باشند.
- فیلتر: وضعیت، اولویت، پروژه، برچسب، مهلت (امروز/فردا/عقب‌افتاده/۷روز/۳۰روز/بدون‌مهلت…)، پین؛ مرتب‌سازی: دستی/مهلت/اولویت/ایجاد/ویرایش/عنوان/پروژه/انجام.

### 📊 آمار / Stats
نرخ تکمیل، **روز پیاپی (streak)**، انجام‌شده در ۷ روز + نمودار، تفکیک اولویت/پروژه/برچسب، زمان تخمینی، عقب‌افتاده، سررسید امروز، زیرکارها.

### 🌍 دوزبانه، راست‌چین، پوسته
- **فارسی / انگلیسی**، **RTL/LTR**، **روشن / تاریک / خودکار**، واکنش‌گرا، **ارقام محلی‌سازی‌شده**، **فونت فارسی Vazirmatn vendored (OFL)**، **آیکون‌های SVG داخلی** (بدون emoji/فونت آیکون)، حرکت‌های نرم + `prefers-reduced-motion`.
- **PWA**: قابل نصب، **Service Worker** + cache آفلاین، manifest، کار کامل بدون اینترنت.

### 💾 داده / Data
- **localStorage** محلی، **خروجی/ورودی JSON** با `schemaVersion` + **مهاجرت نسخه** + **sanitize ایمن** (ضد prototype-pollution، رد ورودی نامعتبر، جلوگیری تداخل id) + **merge**.
- داده‌ای بیرون از دستگاه تو نمی‌رود.

---

## ✍️ افزودن سریع زبان طبیعی / Natural-language quick add

در کادر «افزودن سریع» بنویس؛ این‌ها استخراج و از عنوان حذف می‌شوند:

```
خرید نان فردا ساعت ۵ !بالا #خرید @خانه هر روز یادآوری ۳۰ دقیقه قبل
buy milk tomorrow 5pm !high #shopping @home every day remind me 30 minutes before
```

| نوع | نمونه |
|---|---|
| برچسب | `#خرید` `#shopping` |
| پروژه | `@خانه` `@work` |
| اولویت | `!p1..!p4` · `!urgent !high !medium !low` · `!فوری !بالا !متوسط !پایین` · `اولویت بالا` |
| تاریخ | `امروز` `today` · `فردا` `tomorrow` · `پس‌فردا` · `دیروز` · نام روز هفته (شنبه…یکشنبه / Monday…) · `هفته بعد` `next week` · `ماه بعد` · `سال بعد` · `N روز دیگر` `in N days/weeks/months/years` · `YYYY-MM-DD` · `YYYY/M/D` · **تاریخ شمسی** `۱۴۰۴/۰۹/۱۱` · **نام ماه فارسی** `۵ فروردین ۱۴۰۴` |
| ساعت | `ساعت ۹` `ساعت ۹:۳۰` · `14:30` · `5pm` `5 pm` · `at 16:45` · `صبح/ظهر/عصر/شب` |
| تکرار | `هر روز` `daily` · `هر N روز` · `هر هفته` `weekly` (+ نام روز) · `هر N هفته` · `هر ماه` `monthly` (+ `روز N`) · `هر N ماه` · `هر سال` `yearly` |
| یادآوری | `یادآوری` · `یادآوری N دقیقه/ساعت/روز/هفته قبل` · `remind me N minutes/hours/days before` |

ارقام **فارسی (۰-۹)** و **عربی‌هندی (٠-٩)** پذیرفته می‌شوند. نیم‌فاصله و حروف عربی/فارسیِ متفاوت بی‌اثرند.

---

## 🗂 نماها / Views

| نما | توضیح |
|---|---|
| **صندوق ورودی** Inbox | همهٔ کارهای فعال |
| **امروز** Today | مهلت امروز + عقب‌افتاده |
| **پیش‌رو** Upcoming | دارای مهلت و ناتمام |
| **عقب‌افتاده** Overdue | مهلت گذشته (نشان‌دار) |
| **۷ روز آینده** Next 7 | مهلت امروز تا ۷ روز بعد |
| **تقویم** Calendar | ماهانه شمسی/میلادی |
| **کانبان** Kanban | ۳ ستون وضعیت + انتقال |
| **پروژه‌ها** Projects | فهرست + شمارش + افزودن |
| **برچسب‌ها** Tags | فهرست + شمارش + فیلتر |
| **انجام‌شده** Completed | تکمیل‌شده‌ها |
| **آمار** Stats | داشبورد |
| **بایگانی** Archived | بایگانی‌شده‌ها |
| **زباله‌دان** Trash | حذف‌شده + بازگردانی/پاک‌سازی |

---

## 🚀 اجرا / Run

**هیچ نیازی به build یا `npm install` نیست** (صفر وابستگی). فقط فایل‌های استاتیک را سرو کن:

```bash
python3 -m http.server 8080      # یا هر سرور استاتیک دیگر / npx serve
# باز کن: http://localhost:8080
```

یا خروجی بیلدِ پاک را سرو کن:
```bash
npm run build                    # می‌سازد dist/
python3 -m http.server 8080 -d dist
```

- **Service Worker/PWA** نیاز به HTTP(S) دارد (روی `localhost` هم کار می‌کند).
- باز کردن `index.html` مستقیم با `file://` برای بقیهٔ امکانات کار می‌کند (فقط SW/PWA نه).

**Run:** no build, no `npm install`. Serve statically; PWA needs HTTP(S).

---

## 📱 نصب اپ اندروید (APK) / Android APK

پوستهٔ اندروید **WebView** آفلاین دور همان اپ وب، از طریق GitHub Actions ساخته می‌شود (`android/` + `.github/workflows/android.yml`, `gradle assembleDebug`):

- دانلود: از صفحهٔ [Releases](https://github.com/dnh-bit/yadkar/releases) — نام فایل‌ها `yadkar-X.Y.Z.apk` / `yadkar-X.Y.Z.zip` است.
- **Android 7+ (minSdk 24)**، شروع نسخه‌بندی از versionName `0.0.1` / versionCode `1` (نسخه‌بندی از صفر بازنشانی شده؛ جزئیات در [CHANGELOG.md](CHANGELOG.md)). وب‌اپ در `assets` بسته شده، localStorage پایدار، آفلاین.
- **unsigned debug build** است؛ برای نصب «نصب از منابع ناشناخته» را روشن کن. بیلد release امضاشده نیازمند کلید signing است.
- **ساخت محلی:** Android SDK + JDK17 + Gradle؛ `cd android && gradle assembleDebug` (اول `npm run build` و کپی `dist/*` به `android/app/src/main/assets/`).
- ⚠️ داخل Android WebView، **اعلان سیستم‌عاملیِ مرورگر** (Notification API) و Service Worker در دسترس نیست؛ یادآوری‌های درون‌برنامه‌ای کار می‌کنند. اعلان بومی اندروید نیازمند ساختِ اپ فلاتر/اندروید کامل است. **PWA در مرورگر همه‌کاره‌تر است.**
- هر build روی **VirusTotal** آپلود می‌شود (نتیجه در release).

---

## 🧪 تست / Tests

```bash
npm test          # node --test  (Node ≥ 18) — ۱۰۰+ تست واحد
```

منطق هسته با **TDD** (RED→GREEN) تست شده: `jalali`, `dates`, `text`, `model`, `recurrence`, `quickadd`, `reminders`, `filters`, `stats`, `store`.
**CI** (GitHub Actions): `ci.yml` = تست؛ `android.yml` = ساخت APK. هیچ artifact/build بدون درخواست صریح.

---

## 💾 پشتیبان / Backup

- دکمهٔ **خروجی پشتیبان (JSON)** → `yadkar-backup-YYYY-MM-DD.json`. **وارد کردن پشتیبان** بازمی‌گرداند.
- فرمت: `{ schemaVersion, tasks, projects, settings, updatedAt }`. ورودیِ آرایهٔ خالی هم پذیرفته می‌شود. `schemaVersion` + مهاجرت forward-compatible.
- **sanitize:** کلیدهای `__proto__/constructor/prototype` حذف، نرمال‌سازی فیلدها، وظایف بی‌عنوان رد، تداخل `id` در merge با `newId()`. JSON نامعتبر رد می‌شود.

---

## 🛠 ساخت / Build

```bash
npm run build     # → dist/ : کپی index.html,css,src,sw,manifest + build-info.json {name,version,commit,builtAt}
```
(فقط **بسته‌بندی** است؛ چیزی compile نمی‌شود. هیچ نیازی به build برای اجرا نیست.) خروجیِ web به `yadkar-X.Y.Z.zip` و APK به `yadkar-X.Y.Z.apk` روی Release پیوست می‌شود.

---

## 🏗 معماری / Architecture

```
index.html            پوستهٔ برنامه (RTL, fa)
css/style.css         استایل: CSS variables، dark/light، واکنش‌گرا
manifest.webmanifest  PWA
sw.js                 Service Worker: network-first + offline cache fallback
src/app.js            رابط کاربری + event delegation + اعلان‌ها + رندر نماها
src/core/             هستهٔ خالص، بدون DOM، کاملاً تست‌شده:
  jalali.js             تبدیل شمسی↔میلادی (Borkowski; vendored MIT jalaali-js)
  dates.js              تاریخ/ساعت محلی، گرید ماه، هفته
  text.js               نرمال‌سازی فارسی، ارقام، escapeHtml (XSS-safe)
  model.js              مدل Task + اعتبارسنجی + toggleComplete + recurrence
  recurrence.js         محاسبهٔ نمونهٔ بعدی
  quickadd.js           تحلیل زبان طبیعی افزودن سریع (fa/en)
  reminders.js          زمان‌بندی یادآوری، snooze، no-double
  filters.js            جستجو/فیلتر/مرتب‌سازی، collectTags/Projects
  stats.js              آمار
  store.js              انبارش با adapter + JSON backup + migrate/sanitize + merge
  web-storage.js        adapter localStorage
  i18n.js               fa/en، ارقام، RTL
  ids.js                newId (crypto.randomUUID + fallback)
scripts/build.mjs       بیلد استاتیک → dist/
android/                Android WebView shell (Gradle, minSdk24) + assets
test/                   node:test
.github/workflows/      ci.yml (test) + android.yml (APK)
docs/screenshots/       نماگرفت‌های واقعی
```

**اصل طراحی:** هسته خالص و تست‌پذیر؛ APIهای مرورگر/اندروید فقط در لبه؛ adapter برای پایداری؛ escape همهٔ خروجی؛ بدون وابستگی.

---

## ⌨️ میانبرهای صفحه‌کلید / Keyboard shortcuts

| کلید | عمل |
|---|---|
| `n` | کار جدید |
| `/` | فوکوس جستجوی سریع |
| `Esc` | بستن مودال / پاک فوکوس |
| `Enter` | افزودن در کادر سریع |

---

## 🔒 حریم خصوصی و امنیت / Privacy & security

- **آفلاین، بدون سرور/حساب، بدون ردیابی/تله‌متری، بدون وابستگی شخص‌ثالث.** داده فقط localStorage تو؛ هیچ‌چیز ارسال نمی‌شود.
- **XSS-safe:** `escapeHtml` روی همهٔ خروجی‌های کاربر؛ ورودی JSON sanitize.
- **Service Worker** فقط assets استاتیک را cache می‌کند؛ داده‌ی تو را نه.
- اعلان‌ها نیاز به اجازهٔ صریح مرورگر دارند. در اندروید WebView، اعلان بومی در دسترس نیست.

---

## ⚙️ پیکربندی / Configuration

تنظیمات درون‌برنامه (پایدار در localStorage) + `settings` در فایل پشتیبان:

- `lang`: `fa`|`en`
- `theme`: `light`|`dark`|`auto`
- `calendar`: `jalali`|`gregorian`
- `firstDayOfWeek`: `0`(یکشنبه) `1`(دوشنبه) `6`(شنبه)
- `notificationsEnabled`, `soundEnabled`
- `defaultPriority`, `defaultReminderMinutes`, `startOfDay`

بدون هیچ env var یا فایل تنظیمات بیرونی. Node ≥ 18 برای تست/بیلد. کلید ذخیره: `localStorage['yadkar-state']`.

---

## 📦 پشته / Stack

**HTML5 + CSS3 + JavaScript خالص (ES Modules)** · **صفر وابستگی** · **node:test** · Service Worker · Web Notifications · GitHub Actions · **Android WebView** (Gradle). تقویم شمسی vendored (MIT). Node ≥ 18.

---

## 🤝 مشارکت / Contributing

1. فورک + شاخه. 2. **TDD** (تست شکست‌خورده اول، `node --test`). 3. `npm test` سبز. 4. بدون افزودن وابستگی شخص‌ثالث. 5. PR. سبک: هسته خالص، escape خروجی، RTL/fa. **هیچ build/release بدون اجازهٔ صریح.**

---

## 👤 سازنده / Author

**علیرضا عودی (Alireza Oudi)** — Alirezaoudi@cfu.ac.ir · دانشگاه فرهنگیان

## 📄 مجوز / License

**MIT** — فایل `LICENSE`. الگوریتم تقویم شمسی از [`jalaali-js`](https://github.com/jalaali/jalaali-js) (MIT) vendored شده است.

---

<div dir="rtl" align="center">

ساخته‌شده با ❤️ برای برنامه‌ریزیِ بهترِ کارهای شخصی · Made for calmer personal productivity

</div>
