package com.example.agent

import com.example.utils.AgentApiException
import com.example.utils.AgentValidationException
import com.example.utils.SecureLogger
import com.example.utils.Validators
import com.example.utils.retryWithBackoff
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * پیاده‌سازی کلاینت Google Gemini API از طریق endpoint رسمی generativelanguage.googleapis.com.
 */
class GeminiClient(
    private val apiKey: String,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) : BaseLLMClient {

    override val provider: LlmProvider = LlmProvider.GEMINI

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    override suspend fun listModels(): List<ModelInfo> = withContext(Dispatchers.IO) {
        // لیست مدل‌های به‌روز خانواده Gemini 4 و Gemini 3.8 Flash به عنوان ارائه‌دهنده مکمل
        CURATED_MODELS
    }

    override suspend fun chat(
        model: String,
        messages: List<ChatMessage>,
        systemPrompt: String?,
        temperature: Double,
    ): String = withContext(Dispatchers.IO) {
        ensureValidKey()
        val cleanModel = model.removePrefix("models/").trim()
        if (cleanModel.isBlank()) {
            throw AgentValidationException("شناسه مدل Gemini انتخاب نشده است.")
        }

        val endpoint = "${normalizedBaseUrl()}v1beta/models/$cleanModel:generateContent?key=${apiKey.trim()}"
        SecureLogger.info(
            "GeminiClient",
            "فراخوانی مدل $cleanModel در Gemini با کلید ${SecureLogger.maskSecret(apiKey)}",
        )

        val contents = messages
            .filter { it.role != MessageRole.SYSTEM.apiValue }
            .map { msg ->
                val geminiRole = if (msg.role == MessageRole.ASSISTANT.apiValue) "model" else "user"
                mapOf(
                    "role" to geminiRole,
                    "parts" to listOf(mapOf("text" to msg.content)),
                )
            }
            .ifEmpty {
                listOf(mapOf("role" to "user", "parts" to listOf(mapOf("text" to "سلام"))))
            }

        val payload = buildMap<String, Any?> {
            put("contents", contents)
            if (!systemPrompt.isNullOrBlank()) {
                put("systemInstruction", mapOf("parts" to listOf(mapOf("text" to systemPrompt))))
            }
            put("generationConfig", mapOf("temperature" to temperature))
        }

        val payloadJson = mapAdapter.toJson(payload)

        retryWithBackoff(maxAttempts = 3) {
            val request = Request.Builder()
                .url(endpoint)
                .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Content-Type", "application/json")
                .build()

            val body = executeRequest(request)
            parseGenerateContentResponse(body)
        }
    }

    private fun ensureValidKey() {
        val validation = Validators.validateGeminiKey(apiKey)
        if (!validation.isValid) {
            throw AgentValidationException(validation.errorMessage ?: "کلید Gemini نامعتبر است.")
        }
        if (baseUrl == DEFAULT_BASE_URL && !Validators.isOfficialGeminiUrl(baseUrl)) {
            throw AgentValidationException("آدرس endpoint سرویس Gemini نامعتبر است.")
        }
    }

    private fun executeRequest(request: Request): String {
        try {
            httpClient.newCall(request).execute().use { response ->
                val responseBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val code = response.code
                    SecureLogger.error("GeminiClient", "خطای HTTP $code از Gemini: ${responseBody.take(180)}")
                    throw mapHttpError(code, responseBody)
                }
                return responseBody
            }
        } catch (e: AgentApiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            SecureLogger.error("GeminiClient", "اتمام زمان انتظار (Timeout ۳۰ ثانیه) در ارتباط با Gemini")
            throw AgentApiException(
                httpCode = null,
                provider = "Gemini",
                message = "زمان انتظار پاسخ از سرور Gemini به پایان رسید (Timeout ۳۰ ثانیه).",
                retryable = true,
                cause = e,
            )
        } catch (e: IOException) {
            SecureLogger.error("GeminiClient", "خطای شبکه در ارتباط با Gemini: ${e.message}")
            throw AgentApiException(
                httpCode = null,
                provider = "Gemini",
                message = "خطا در برقراری ارتباط با Google Gemini API: ${e.localizedMessage ?: "عدم دسترسی به شبکه"}",
                retryable = true,
                cause = e,
            )
        }
    }

    private fun mapHttpError(code: Int, rawBody: String): AgentApiException {
        val detail = extractErrorMessage(rawBody)
        return when (code) {
            400 -> {
                val isKeyError = detail.contains("API key", ignoreCase = true) ||
                    detail.contains("API_KEY_INVALID", ignoreCase = true)
                AgentApiException(
                    httpCode = code,
                    provider = "Gemini",
                    message = if (isKeyError) {
                        "کلید API سرویس Gemini نامعتبر است (کد ۴۰۰). لطفاً کلید صحیح وارد کنید."
                    } else {
                        "درخواست ارسالی به Gemini معتبر نیست (کد ۴۰۰)${if (detail.isNotBlank()) ": $detail" else ""}"
                    },
                    retryable = false,
                )
            }
            401, 403 -> AgentApiException(
                httpCode = code,
                provider = "Gemini",
                message = "کلید Gemini نامعتبر است یا دسترسی به این مدل فعال نیست (کد $code).",
                retryable = false,
            )
            404 -> AgentApiException(
                httpCode = code,
                provider = "Gemini",
                message = "مدل انتخاب‌شده در Gemini API یافت نشد (کد ۴۰۴).",
                retryable = false,
            )
            429 -> AgentApiException(
                httpCode = code,
                provider = "Gemini",
                message = "سهمیه یا محدودیت نرخ درخواست Gemini API پر شده است (کد ۴۲۹). لطفاً کمی بعد تلاش کنید.",
                retryable = true,
            )
            in 500..599 -> AgentApiException(
                httpCode = code,
                provider = "Gemini",
                message = "خطای موقت سرور Google Gemini (کد $code). در حال تلاش مجدد یا کمی بعد امتحان کنید.",
                retryable = true,
            )
            else -> AgentApiException(
                httpCode = code,
                provider = "Gemini",
                message = "خطای غیرمنتظره از Gemini (کد $code)${if (detail.isNotBlank()) ": $detail" else ""}",
                retryable = false,
            )
        }
    }

    private fun parseGenerateContentResponse(json: String): String {
        val parsed = mapAdapter.fromJson(json)
            ?: throw AgentApiException(null, "Gemini", "پاسخ دریافتی از Gemini قابل پردازش نیست.")

        val candidates = parsed["candidates"] as? List<*>
        val firstCandidate = candidates?.firstOrNull() as? Map<*, *>
        val content = firstCandidate?.get("content") as? Map<*, *>
        val parts = content?.get("parts") as? List<*>
        val text = parts
            ?.mapNotNull { (it as? Map<*, *>)?.get("text") as? String }
            ?.joinToString(separator = "\n")
            ?.trim()

        if (text.isNullOrBlank()) {
            throw AgentApiException(null, "Gemini", "پاسخ متنی از مدل Gemini دریافت نشد.")
        }
        return text
    }

    private fun extractErrorMessage(rawBody: String): String {
        return try {
            val map = mapAdapter.fromJson(rawBody)
            val errObj = map?.get("error") as? Map<*, *>
            (errObj?.get("message") as? String) ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun normalizedBaseUrl(): String =
        if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        val CURATED_MODELS = listOf(
            ModelInfo(
                id = "gemini-4-hydrogen",
                displayName = "Gemini 4 Hydrogen",
                provider = LlmProvider.GEMINI,
                contextLength = 1_000_000,
                pricingSummary = "نسل جدید استدلال و کدنویسی",
                capabilities = listOf("کدنویسی پیشرفته", "تحلیل معماری", "پنجره متنی گسترده"),
                descriptionFa = "مدل پرقدرت نسل ۴ گوگل برای تحلیل مخازن، طراحی معماری و تولید کد دقیق.",
            ),
            ModelInfo(
                id = "gemini-4-neon",
                displayName = "Gemini 4 Neon",
                provider = LlmProvider.GEMINI,
                contextLength = 1_000_000,
                pricingSummary = "سرعت بالا و هوشمند",
                capabilities = listOf("پاسخ سریع", "تولید ابزار", "چندمنظوره"),
                descriptionFa = "مدل سریع و چابک Gemini 4 مناسب تعامل بلادرنگ و ویرایش سریع کد.",
            ),
            ModelInfo(
                id = "gemini-4-carbon",
                displayName = "Gemini 4 Carbon",
                provider = LlmProvider.GEMINI,
                contextLength = 2_000_000,
                pricingSummary = "استدلال عمیق",
                capabilities = listOf("استدلال پیچیده", "بازبینی امنیتی", "PR Review"),
                descriptionFa = "مدل تخصصی برای مسائل پیچیده، دیباگ عمیق و بررسی Pull Requestها.",
            ),
            ModelInfo(
                id = "gemini-3.8-flash",
                displayName = "Gemini 3.8 Flash",
                provider = LlmProvider.GEMINI,
                contextLength = 1_000_000,
                pricingSummary = "اقتصادی و پرسرعت",
                capabilities = listOf("سبک", "کم‌تأخیر", "مقرون‌به‌صرفه"),
                descriptionFa = "مدل سریع و اقتصادی خانواده ۳.۸ برای وظایف روزمره و پرسش‌وپاسخ.",
            ),
        )

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
