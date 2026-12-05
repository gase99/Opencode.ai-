package com.example.utils

import java.net.URI

data class ValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
)

/**
 * اعتبارسنجی فرمت کلیدهای API، توکن‌های GitHub و دامنه endpointهای رسمی.
 */
object Validators {
    private val openCodeHosts = setOf("opencode.ai")
    private val geminiHosts = setOf("generativelanguage.googleapis.com")
    private val githubHosts = setOf("api.github.com")

    fun validateOpenCodeKey(rawKey: String): ValidationResult {
        val key = rawKey.trim()
        return when {
            key.isEmpty() -> ValidationResult(false, "کلید OpenCode وارد نشده است.")
            key.any { it.isWhitespace() } -> ValidationResult(false, "کلید OpenCode نباید شامل فاصله باشد.")
            !key.startsWith("oc_sk_") -> ValidationResult(false, "فرمت کلید OpenCode نامعتبر است؛ کلید باید با «oc_sk_» شروع شود.")
            key.length < 12 -> ValidationResult(false, "طول کلید OpenCode بسیار کوتاه است.")
            else -> ValidationResult(true)
        }
    }

    fun validateGeminiKey(rawKey: String): ValidationResult {
        val key = rawKey.trim()
        return when {
            key.isEmpty() -> ValidationResult(false, "کلید Gemini وارد نشده است.")
            key.any { it.isWhitespace() } -> ValidationResult(false, "کلید Gemini نباید شامل فاصله باشد.")
            key.length < 16 -> ValidationResult(false, "طول کلید Gemini معتبر به نظر نمی‌رسد.")
            else -> ValidationResult(true)
        }
    }

    fun validateGitHubToken(rawToken: String): ValidationResult {
        val token = rawToken.trim()
        return when {
            token.isEmpty() -> ValidationResult(false, "توکن GitHub وارد نشده است.")
            token.any { it.isWhitespace() } -> ValidationResult(false, "توکن GitHub نباید شامل فاصله باشد.")
            token.length < 12 -> ValidationResult(false, "طول توکن GitHub معتبر نیست.")
            else -> ValidationResult(true)
        }
    }

    fun isOfficialOpenCodeUrl(url: String): Boolean = isAllowedUrl(url, openCodeHosts)
    fun isOfficialGeminiUrl(url: String): Boolean = isAllowedUrl(url, geminiHosts)
    fun isOfficialGitHubUrl(url: String): Boolean = isAllowedUrl(url, githubHosts)

    private fun isAllowedUrl(url: String, allowedHosts: Set<String>): Boolean {
        return try {
            val uri = URI(url)
            uri.scheme.equals("https", ignoreCase = true) &&
                uri.host?.lowercase() in allowedHosts
        } catch (_: Exception) {
            false
        }
    }
}
