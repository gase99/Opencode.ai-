package com.example.agent

import okhttp3.OkHttpClient

/**
 * کارخانه ساخت کلاینت LLM (الگوی Factory + Adapter) برای سوئیچ شفاف بین OpenCode و Gemini.
 */
object ClientFactory {
    fun create(
        provider: LlmProvider,
        openCodeApiKey: String,
        geminiApiKey: String,
        openCodeBaseUrl: String = OpenCodeClient.DEFAULT_BASE_URL,
        geminiBaseUrl: String = GeminiClient.DEFAULT_BASE_URL,
        httpClient: OkHttpClient? = null,
    ): BaseLLMClient = when (provider) {
        LlmProvider.OPENCODE -> OpenCodeClient(
            apiKey = openCodeApiKey,
            baseUrl = openCodeBaseUrl,
            httpClient = httpClient ?: OpenCodeClient.defaultHttpClient(),
        )
        LlmProvider.GEMINI -> GeminiClient(
            apiKey = geminiApiKey,
            baseUrl = geminiBaseUrl,
            httpClient = httpClient ?: GeminiClient.defaultHttpClient(),
        )
    }
}
