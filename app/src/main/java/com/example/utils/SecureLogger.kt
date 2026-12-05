package com.example.utils

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel { INFO, WARN, ERROR }

data class MaskedLogEntry(
    val timestamp: String,
    val level: LogLevel,
    val tag: String,
    val message: String,
)

/**
 * لاگر امن که پیش از ثبت هر پیام، کلیدهای API و توکن‌ها را ماسک می‌کند
 * تا تنها ۴ کاراکتر اول و ۴ کاراکتر آخر در خروجی‌های اشکال‌زدایی قابل مشاهده باشند.
 */
object SecureLogger {
    private const val MAX_LOGS = 120
    private val _logs = MutableStateFlow<List<MaskedLogEntry>>(emptyList())
    val logs: StateFlow<List<MaskedLogEntry>> = _logs.asStateFlow()

    private val bearerRegex = Regex("""(Bearer\s+)([A-Za-z0-9._\-+=/]+)""", RegexOption.IGNORE_CASE)
    private val queryKeyRegex = Regex("""([?&]key=)([^&\s]+)""", RegexOption.IGNORE_CASE)
    private val tokenPrefixRegex = Regex("""\b(oc_sk_[A-Za-z0-9_\-]+|AIza[A-Za-z0-9_\-]+|gh[psou]_[A-Za-z0-9_]+|github_pat_[A-Za-z0-9_]+)\b""")

    fun maskSecret(secret: String): String {
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) return "(خالی)"
        if (trimmed.length <= 8) return "****"
        return "${trimmed.take(4)}****${trimmed.takeLast(4)}"
    }

    fun sanitize(text: String): String {
        var result = bearerRegex.replace(text) { match ->
            "${match.groupValues[1]}${maskSecret(match.groupValues[2])}"
        }
        result = queryKeyRegex.replace(result) { match ->
            "${match.groupValues[1]}${maskSecret(match.groupValues[2])}"
        }
        result = tokenPrefixRegex.replace(result) { match ->
            maskSecret(match.value)
        }
        return result
    }

    fun info(tag: String, message: String) = append(LogLevel.INFO, tag, message)
    fun warn(tag: String, message: String) = append(LogLevel.WARN, tag, message)
    fun error(tag: String, message: String) = append(LogLevel.ERROR, tag, message)

    fun clear() {
        _logs.value = emptyList()
    }

    private fun append(level: LogLevel, tag: String, message: String) {
        val safeMsg = sanitize(message)
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        _logs.update { current ->
            (current + MaskedLogEntry(time, level, tag, safeMsg)).takeLast(MAX_LOGS)
        }
    }
}
