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
 * پیاده‌سازی کلاینت OpenCode Console API با پشتیبانی از کشف پویا و فراخوانی مدل‌های متنی
 * سازگار با استاندارد OpenAI Chat Completions.
 */
class OpenCodeClient(
    private val apiKey: String,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) : BaseLLMClient {

    override val provider: LlmProvider = LlmProvider.OPENCODE

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    override suspend fun listModels(): List<ModelInfo> = withContext(Dispatchers.IO) {
        ensureValidKey()
        val endpoint = "${normalizedBaseUrl()}v1/models"
        SecureLogger.info("OpenCodeClient", "دریافت لیست مدل‌ها از $endpoint با کلید ${SecureLogger.maskSecret(apiKey)}")

        retryWithBackoff(maxAttempts = 3) {
            val request = Request.Builder()
                .url(endpoint)
                .get()
                .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                .addHeader("Accept", "application/json")
                .build()

            val body = executeRequest(request)
            parseModelsResponse(body)
        }
    }

    override suspend fun chat(
        model: String,
        messages: List<ChatMessage>,
        systemPrompt: String?,
        temperature: Double,
    ): String = withContext(Dispatchers.IO) {
        ensureValidKey()
        if (model.isBlank()) {
            throw AgentValidationException("شناسه مدل انتخاب نشده است.")
        }
        val endpoint = "${normalizedBaseUrl()}openai/v1/chat/completions"
        SecureLogger.info("OpenCodeClient", "ارسال پیام به مدل $model در OpenCode")

        val apiMessages = buildList {
            if (!systemPrompt.isNullOrBlank()) {
                add(mapOf("role" to "system", "content" to systemPrompt))
            }
            messages.filter { it.role != MessageRole.SYSTEM.apiValue }.forEach { msg ->
                val mappedRole = when (msg.role) {
                    MessageRole.TOOL.apiValue -> "user"
                    else -> msg.role
                }
                add(mapOf("role" to mappedRole, "content" to msg.content))
            }
        }

        val payloadMap = mapOf(
            "model" to model,
            "messages" to apiMessages,
            "temperature" to temperature,
        )
        val payloadJson = mapAdapter.toJson(payloadMap)

        retryWithBackoff(maxAttempts = 3) {
            val request = Request.Builder()
                .url(endpoint)
                .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                .addHeader("Content-Type", "application/json")
                .build()

            val body = executeRequest(request)
            parseChatResponse(body)
        }
    }

    private fun ensureValidKey() {
        val validation = Validators.validateOpenCodeKey(apiKey)
        if (!validation.isValid) {
            throw AgentValidationException(validation.errorMessage ?: "کلید OpenCode نامعتبر است.")
        }
        if (baseUrl == DEFAULT_BASE_URL && !Validators.isOfficialOpenCodeUrl(baseUrl)) {
            throw AgentValidationException("آدرس endpoint سرویس OpenCode نامعتبر است.")
        }
    }

    private fun executeRequest(request: Request): String {
        try {
            httpClient.newCall(request).execute().use { response ->
                val responseBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val code = response.code
                    SecureLogger.error("OpenCodeClient", "خطای HTTP $code از OpenCode: ${responseBody.take(180)}")
                    throw mapHttpError(code, responseBody)
                }
                return responseBody
            }
        } catch (e: AgentApiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            SecureLogger.error("OpenCodeClient", "اتمام زمان انتظار (Timeout ۳۰ ثانیه) در ارتباط با OpenCode")
            throw AgentApiException(
                httpCode = null,
                provider = "OpenCode",
                message = "زمان انتظار پاسخ از سرور OpenCode به پایان رسید (Timeout ۳۰ ثانیه). لطفاً اتصال شبکه را بررسی کنید.",
                retryable = true,
                cause = e,
            )
        } catch (e: IOException) {
            SecureLogger.error("OpenCodeClient", "خطای شبکه در ارتباط با OpenCode: ${e.message}")
            throw AgentApiException(
                httpCode = null,
                provider = "OpenCode",
                message = "خطا در برقراری ارتباط شبکه‌ای با سرویس OpenCode: ${e.localizedMessage ?: "عدم دسترسی به اینترنت"}",
                retryable = true,
                cause = e,
            )
        }
    }

    private fun mapHttpError(code: Int, rawBody: String): AgentApiException {
        val detail = extractErrorMessage(rawBody)
        return when (code) {
            401, 403 -> AgentApiException(
                httpCode = code,
                provider = "OpenCode",
                message = "کلید API سرویس OpenCode نامعتبر یا فاقد مجوز است (کد $code). فرمت کلید oc_sk_... را بررسی کنید.",
                retryable = false,
            )
            404 -> AgentApiException(
                httpCode = code,
                provider = "OpenCode",
                message = "مسیر یا مدل درخواستی در OpenCode یافت نشد (کد ۴۰۴).${if (detail.isNotBlank()) " ($detail)" else ""}",
                retryable = false,
            )
            429 -> AgentApiException(
                httpCode = code,
                provider = "OpenCode",
                message = "محدودیت نرخ درخواست (Rate Limit) در OpenCode فعال شد (کد ۴۲۹). لطفاً چند لحظه صبر کنید.",
                retryable = true,
            )
            in 500..599 -> AgentApiException(
                httpCode = code,
                provider = "OpenCode",
                message = "خطای سرور داخلی OpenCode (کد $code). کمی بعد مجدداً تلاش کنید.",
                retryable = true,
            )
            else -> AgentApiException(
                httpCode = code,
                provider = "OpenCode",
                message = "خطای غیرمنتظره از OpenCode (کد $code)${if (detail.isNotBlank()) ": $detail" else ""}",
                retryable = false,
            )
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseModelsResponse(json: String): List<ModelInfo> {
        val parsed = mapAdapter.fromJson(json)
            ?: throw AgentApiException(null, "OpenCode", "پاسخ دریافتی لیست مدل‌های OpenCode خالی یا نامعتبر است.")

        val rawList = (parsed["data"] as? List<*>) ?: (parsed["models"] as? List<*>) ?: emptyList<Any?>()
        return rawList.mapNotNull { item ->
            when (item) {
                is String -> ModelInfo(
                    id = item,
                    displayName = item,
                    provider = LlmProvider.OPENCODE,
                )
                is Map<*, *> -> {
                    val id = (item["id"] as? String) ?: (item["name"] as? String) ?: return@mapNotNull null
                    val contextLen = (item["context_length"] as? Number)?.toInt()
                        ?: (item["context_window"] as? Number)?.toInt()
                    val pricingMap = item["pricing"] as? Map<*, *>
                    val pricingText = pricingMap?.let { p ->
                        val promptPrice = p["prompt"] ?: p["input"]
                        val completionPrice = p["completion"] ?: p["output"]
                        if (promptPrice != null || completionPrice != null) {
                            "ورودی: ${promptPrice ?: "-"} | خروجی: ${completionPrice ?: "-"}"
                        } else null
                    }
                    val caps = (item["capabilities"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                    val desc = (item["description"] as? String).orEmpty()
                    ModelInfo(
                        id = id,
                        displayName = (item["name"] as? String)?.takeIf { it.isNotBlank() } ?: id,
                        provider = LlmProvider.OPENCODE,
                        contextLength = contextLen,
                        pricingSummary = pricingText,
                        capabilities = caps,
                        descriptionFa = desc,
                    )
                }
                else -> null
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseChatResponse(json: String): String {
        val parsed = mapAdapter.fromJson(json)
            ?: throw AgentApiException(null, "OpenCode", "پاسخ متنی مدل OpenCode قابل خواندن نیست.")

        val choices = parsed["choices"] as? List<*>
        val firstChoice = choices?.firstOrNull() as? Map<*, *>
        val message = firstChoice?.get("message") as? Map<*, *>
        val content = message?.get("content") as? String
            ?: (firstChoice?.get("text") as? String)

        if (content.isNullOrBlank()) {
            throw AgentApiException(null, "OpenCode", "مدل OpenCode پاسخ متنی خالی برگرداند.")
        }
        return content.trim()
    }

    private fun extractErrorMessage(rawBody: String): String {
        return try {
            val map = mapAdapter.fromJson(rawBody)
            val errObj = map?.get("error") as? Map<*, *>
            (errObj?.get("message") as? String) ?: (map?.get("message") as? String) ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun normalizedBaseUrl(): String =
        if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"

    companion object {
        const val DEFAULT_BASE_URL = "https://opencode.ai/inference/"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
