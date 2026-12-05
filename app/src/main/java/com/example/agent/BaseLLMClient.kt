package com.example.agent

/**
 * کلاس/واسط انتزاعی کلاینت‌های LLM (الگوی Adapter).
 * پیاده‌سازی‌های OpenCodeClient و GeminiClient این قرارداد را پیاده‌سازی می‌کنند.
 */
interface BaseLLMClient {
    val provider: LlmProvider

    suspend fun listModels(): List<ModelInfo>

    suspend fun chat(
        model: String,
        messages: List<ChatMessage>,
        systemPrompt: String? = null,
        temperature: Double = 0.4,
    ): String
}
