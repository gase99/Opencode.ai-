# ایجنت کد هوشمند (OpenCode + Gemini + GitHub) — نسخه بومی اندروید

این پروژه یک پیاده‌سازی کامل، بومی و قابل اجرا روی **Android (Kotlin + Jetpack Compose + Material 3)** برای دستیار هوشمند مهندسی نرم‌افزار با رابط کاربری **فارسی و راست‌چین (RTL)** و فونت **Vazirmatn** (به همراه فونت **JetBrains Mono** برای نمایش کد) است.

> **یادداشت شفاف درباره پشته فناوری (بر اساس اصل شفافیت فنی):**
> از آنجایی که محیط هدف این پروژه **اندروید (Gradle / Kotlin / Jetpack Compose)** است و کتابخانه‌های پایتونی (`Streamlit`، `PyGithub`، `python-dotenv`، `pytest`) در زمان اجرای اندروید در دسترس نیستند، تمام قابلیت‌های درخواستی به صورت کامل با جایگزین‌های رسمی و معتبر اندروید پیاده‌سازی شده‌اند:
> - رابط کاربری RTL: **Jetpack Compose + Material 3 + `LayoutDirection.Rtl`** و فونت محلی `Vazirmatn`
> - کلاینت‌های HTTP و API: **OkHttp 4 + Moshi + Kotlin Coroutines** (با Timeout صریح ۳۰ ثانیه و الگوی Retry با Exponential Backoff تا ۳ تلاش)
> - یکپارچگی GitHub: کلاینت بومی **GitHub REST API v3** (`GitHubTools.kt`) با تمام عملیات CRUD مخازن، شاخه، فایل، Issue و Pull Request
> - ذخیره کلیدها و نشست‌ها: **Jetpack DataStore** برای کلیدها و فایل محلی **`sessions.json`** برای تاریخچه نشست‌ها
> - تست‌های خودکار: **JUnit 4 + Kotlin Coroutines Test + OkHttp MockWebServer + Robolectric**

---

## پیش‌نیازها و نحوه ساخت و اجرا

1. **پیش‌نیازها:** Android SDK (Compile SDK 36, Min SDK 24) و Gradle.
2. **ساخت نسخه Debug APK:**
   ```bash
   gradle :app:assembleDebug
   ```
3. **اجرای تمام تست‌های واحد و شبیه‌ساز محلی (Robolectric + MockWebServer):**
   ```bash
   gradle :app:testDebugUnitTest
   ```

---

## تنظیم کلیدهای API

برای امنیت کامل، **هیچ کلید واقعی در کد منبع یا `.env` قرار داده نشده است.**
پس از اجرای برنامه روی دستگاه یا امولاتور، در صفحه اول سه فیلد ورودی برای شما نمایش داده می‌شود:
1. **کلید OpenCode API:** باید با پیشوند `oc_sk_` شروع شود. با زدن دکمه **«اتصال و بارگذاری مدل‌ها»**، لیست مدل‌ها به صورت پویا از `GET https://opencode.ai/inference/v1/models` دریافت می‌شود.
2. **کلید Gemini API (مکمل):** برای فراخوانی مستقیم مدل‌های خانواده Gemini 4 (`gemini-4-hydrogen`، `gemini-4-neon`، `gemini-4-carbon`) و `gemini-3.8-flash` از طریق `generativelanguage.googleapis.com`.
3. **توکن GitHub (`GITHUB_TOKEN`):** توکن دسترسی شخصی (Personal Access Token) برای مشاهده مخازن، خواندن فایل‌ها، ایجاد شاخه و ارسال Pull Request و مدیریت Issueها.

کلیدها فقط به صورت محلی روی دستگاه در DataStore ذخیره می‌شوند و در **لاگ‌های امنیتی (`SecureLogger`)** به شکل ماسک‌شده (`oc_s****1234`) ثبت می‌گردند.

---

## راهنمای گام‌به‌گام استفاده

1. **راه‌اندازی و اتصال:** کلیدهای خود را وارد کرده و دکمه **«اتصال و بارگذاری مدل‌ها»** را بزنید.
2. **انتخاب حالت عامل (`Plan` در برابر `Build`):**
   - **Plan (فقط خواندن):** ایجنت تنها می‌تواند پاسخ دهد، کد را تحلیل کند و فایل‌ها/مخازن را بخواند. هرگونه تلاش برای نوشتن فایل، ایجاد Issue/PR یا اجرای دستور Shell با پیام خطای فارسی مسدود می‌شود.
   - **Build (خواندن + نوشتن + اجرا):** ایجنت می‌تواند تغییر فایل در فضای کاری یا GitHub، ساخت شاخه و Pull Request، ایجاد Issue و اجرای دستور Shell را پیشنهاد دهد.
3. **صف تأیید تغییرات (Confirmation Queue):** در حالت Build هیچ عملیات تغییردهنده‌ای بدون اجازه شما اجرا نمی‌شود؛ ابتدا کارت **«صف تأیید تغییرات»** همراه با پیش‌نمایش کد/دستور نمایش داده می‌شود تا با دکمه **«تأیید و اجرا»** آن را نهایی کنید.
4. **مدیریت نشست‌ها:** از آیکون تاریخچه در بالای تب گفتگو می‌توانید نشست جدید بسازید یا بین نشست‌های ذخیره‌شده در `sessions.json` جابه‌جا شوید.
5. **تب مخازن GitHub:** مخزن مورد نظر را متصل کنید، فایل‌ها را مرور کرده و بخوانید، یا فایل جدیدی روی شاخه تازه ایجاد کرده و Pull Request ارسال کنید.
6. **تب مدل‌ها و تنظیمات:** مدل فعال را بین OpenCode و Gemini تغییر دهید، دستور ساده Shell (مانند `echo test`) را آزمایش کنید و لاگ‌های ماسک‌شده امنیتی را مشاهده نمایید.

---

## ساختار فایل‌های اصلی پروژه

```text
app/src/main/java/com/example/
├── MainActivity.kt                      # نقطه ورود و ناوبری تطبیقی RTL
├── agent/
│   ├── BaseLLMClient.kt                 # واسط انتزاعی Adapter Pattern
│   ├── OpenCodeClient.kt                # کلاینت OpenCode (v1/models و chat/completions)
│   ├── GeminiClient.kt                  # کلاینت Gemini (generativelanguage.googleapis.com)
│   ├── ClientFactory.kt                 # سوئیچ شفاف بین OpenCode و Gemini
│   ├── GitHubTools.kt                   # کلاینت کامل GitHub REST API v3
│   ├── Modes.kt                         # کنترل دسترسی AccessController (Plan vs Build)
│   ├── Models.kt                        # مدل‌های داده ایجنت، نشست، صف تأیید و GitHub
│   ├── SessionRepository.kt             # ذخیره و بازیابی تاریخچه نشست‌ها در sessions.json
│   ├── PreferencesRepository.kt         # ذخیره محلی کلیدها با DataStore
│   ├── WorkspaceSandbox.kt              # فضای کاری ایزوله فایل و اجرای Shell
│   └── AgentOrchestrator.kt             # پرامپت سیستمی و استخراج ابزارهای پیشنهادی
├── ui/
│   ├── PersianText.kt                   # تمام رشته‌های فارسی رابط کاربری
│   ├── theme/                           # تم، پالت رنگی و تایپوگرافی Vazirmatn + JetBrains Mono
│   └── components/                      # صفحات اتصال، گفتگو، GitHub و تنظیمات
├── utils/
│   ├── RetryUtils.kt                    # الگوی Retry با Exponential Backoff
│   ├── SecureLogger.kt                  # ماسک کردن کلیدها در لاگ
│   ├── Validators.kt                    # اعتبارسنجی فرمت oc_sk_ و توکن‌ها
│   └── Exceptions.kt                    # خطاهای فارسی ساختاریافته
└── viewmodel/
    └── AgentViewModel.kt                # مدیریت وضعیت MVVM
```

---

## محدودیت‌های شناخته‌شده

- به دلیل ماهیت سیستم‌عامل اندروید، اجرای دستورات Shell در فضای کاری ایزوله به ابزارهای موجود در شِل استاندارد اندروید (`sh`، `echo`، `ls`، `cat`، `pwd` و...) با محدودیت زمانی ۵ ثانیه محدود است.
- این اپلیکیشن یک کلاینت بومی مستقیم است؛ در صورت انتشار نهایی نسخه تولیدی (Production)، توصیه می‌شود کلیدها از طریق یک پروکسی سرور امن مدیریت شوند.
