package com.example.utils

/**
 * خطای ساختاریافته ارتباط با APIهای خارجی (OpenCode، Gemini، GitHub) با پیام فارسی واضح.
 */
class AgentApiException(
    val httpCode: Int?,
    val provider: String,
    override val message: String,
    val retryable: Boolean = false,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * خطای عدم مجوز دسترسی هنگام تلاش برای نوشتن یا اجرا در حالت Plan.
 */
class AgentPermissionException(
    override val message: String,
) : SecurityException(message)

/**
 * خطای اعتبارسنجی ورودی‌ها و فرمت کلیدهای API.
 */
class AgentValidationException(
    override val message: String,
) : IllegalArgumentException(message)
