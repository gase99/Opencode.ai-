package com.example.ui

/**
 * تمرکز تمام رشته‌های رابط کاربری فارسی در یک ماژول متمرکز (معادل ui/persian_text.py).
 * هیچ متن انگلیسی ناخواسته‌ای در UI نمایش داده نمی‌شود (جز نام سرویس‌ها و شناسه مدل‌ها).
 */
object PersianText {
    const val APP_TITLE = "ایجنت کد هوشمند"
    const val APP_SUBTITLE = "دستیار برنامه‌نویسی مبتنی بر OpenCode، Gemini و GitHub"

    // صفحه راه‌اندازی و اتصال
    const val SETUP_HEADLINE = "پیکربندی کلیدهای اتصال"
    const val SETUP_DESCRIPTION = "کلیدهای سرویس مورد نظر خود را وارد کنید تا مدل‌ها و مخازن به صورت پویا بارگذاری شوند."
    const val OPENCODE_KEY_LABEL = "کلید OpenCode API (فرمت oc_sk_...)"
    const val GEMINI_KEY_LABEL = "کلید Google Gemini API (اختیاری / مکمل)"
    const val GITHUB_TOKEN_LABEL = "توکن دسترسی GitHub (Personal Access Token)"
    const val CONNECT_AND_LOAD_BUTTON = "اتصال و بارگذاری مدل‌ها"
    const val CONNECTING_STATUS = "در حال برقراری اتصال و دریافت مدل‌ها..."
    const val CONTINUE_WITHOUT_KEYS = "ورود به محیط پیش‌نمایش (بدون کلید)"
    const val SECURITY_NOTE = "کلیدها فقط به صورت محلی روی دستگاه ذخیره می‌شوند و در لاگ‌ها ماسک می‌گردند."

    // ناوبری اصلی
    const val TAB_CHAT = "گفتگو و ایجنت"
    const val TAB_GITHUB = "مخازن GitHub"
    const val TAB_MODELS = "مدل‌ها و تنظیمات"

    // حالت‌های عامل
    const val MODE_LABEL = "حالت عامل:"
    const val MODE_PLAN_SHORT = "Plan"
    const val MODE_PLAN_DESC = "فقط خواندن و تحلیل"
    const val MODE_BUILD_SHORT = "Build"
    const val MODE_BUILD_DESC = "خواندن + نوشتن + اجرا"
    const val PLAN_WARNING_BANNER = "حالت Plan فعال است: ایجنت تنها مجاز به خواندن و تحلیل است؛ نوشتن فایل و اجرای دستور مسدود می‌باشد."

    // صف تأیید تغییرات
    const val CONFIRMATION_QUEUE_TITLE = "صف تأیید تغییرات (حالت Build)"
    const val APPROVE_AND_EXECUTE = "تأیید و اجرا"
    const val REJECT_ACTION = "لغو"
    const val PREVIEW_CHANGES = "پیش‌نمایش تغییرات"

    // گفتگو و نشست‌ها
    const val SESSIONS_TITLE = "نشست‌های ذخیره‌شده"
    const val NEW_SESSION = "نشست جدید"
    const val CHAT_INPUT_HINT = "پیام یا دستور مهندسی خود را به فارسی بنویسید..."
    const val SEND_MESSAGE = "ارسال"
    const val CHAT_EMPTY_TITLE = "آماده همکاری با شما"
    const val CHAT_EMPTY_DESC = "سوال فنی بپرسید، کد مخزن متصل را تحلیل کنید، یا در حالت Build تغییرات کد و PR بسازید."
    const val QUICK_PROMPT_ANALYZE = "مخزن متصل را تحلیل کن و ساختار آن را توضیح بده"
    const val QUICK_PROMPT_SHELL = "دستور echo test را در محیط Build اجرا کن"
    const val QUICK_PROMPT_PLAN_TEST = "یک فایل تست جدید بساز (بررسی محدودیت حالت Plan)"

    // پنل GitHub
    const val GITHUB_EMPTY_TOKEN = "برای مشاهده مخازن، ابتدا توکن GitHub را در بخش تنظیمات وارد و متصل کنید."
    const val GITHUB_REFRESH_REPOS = "به‌روزرسانی مخازن"
    const val GITHUB_CONNECT_REPO = "اتصال"
    const val GITHUB_CONNECTED_BADGE = "متصل"
    const val GITHUB_DISCONNECT_REPO = "قطع اتصال مخزن"
    const val GITHUB_FILES_TAB = "فایل‌ها"
    const val GITHUB_ISSUES_TAB = "Issueها"
    const val GITHUB_PRS_TAB = "Pull Requestها"
    const val GITHUB_NEW_FILE_PR = "ایجاد فایل / PR"
    const val GITHUB_NEW_ISSUE = "ثبت Issue جدید"

    // تنظیمات و لاگ‌ها
    const val MODELS_SECTION_TITLE = "مدل‌های قابل دسترس"
    const val KEYS_SECTION_TITLE = "مدیریت کلیدها و اتصال‌ها"
    const val WORKSPACE_SECTION_TITLE = "فضای کاری ایزوله و تست دستور Shell"
    const val LOGS_SECTION_TITLE = "لاگ‌های امنیتی (کلیدهای ماسک‌شده)"
    const val CLEAR_KEYS_BUTTON = "پاک کردن تمام کلیدها"
}
