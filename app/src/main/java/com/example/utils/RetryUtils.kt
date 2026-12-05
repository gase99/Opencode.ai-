package com.example.utils

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * الگوی Retry با حداکثر ۳ تلاش و تأخیر تصاعدی (Exponential Backoff) برای فراخوانی‌های API.
 */
suspend fun <T> retryWithBackoff(
    maxAttempts: Int = 3,
    initialDelayMs: Long = 400L,
    maxDelayMs: Long = 4000L,
    factor: Double = 2.0,
    delayFn: suspend (Long) -> Unit = { delay(it) },
    shouldRetry: (Throwable) -> Boolean = ::defaultRetryPredicate,
    block: suspend (attempt: Int) -> T,
): T {
    require(maxAttempts >= 1) { "maxAttempts must be at least 1" }
    var currentDelay = initialDelayMs
    var lastError: Throwable? = null

    for (attempt in 1..maxAttempts) {
        try {
            return block(attempt)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            lastError = t
            val canRetry = attempt < maxAttempts && shouldRetry(t)
            if (!canRetry) throw t
            SecureLogger.warn(
                "Retry",
                "تلاش $attempt از $maxAttempts ناموفق بود (${t.message ?: "خطا"}). تلاش مجدد تا ${currentDelay}ms...",
            )
            delayFn(currentDelay)
            currentDelay = (currentDelay * factor).toLong().coerceAtMost(maxDelayMs)
        }
    }
    throw lastError ?: IllegalStateException("خطای نامشخص در retryWithBackoff")
}

fun defaultRetryPredicate(t: Throwable): Boolean = when (t) {
    is AgentApiException -> t.retryable
    is SocketTimeoutException -> true
    is IOException -> true
    else -> false
}
