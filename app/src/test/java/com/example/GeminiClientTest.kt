package com.example

import com.example.agent.ChatMessage
import com.example.agent.ClientFactory
import com.example.agent.GeminiClient
import com.example.agent.LlmProvider
import com.example.utils.AgentApiException
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GeminiClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `listModels includes Gemini 4 and 3_8 Flash models`() = runTest {
        val client = GeminiClient(apiKey = "AIzaSyTestKey1234567890")
        val ids = client.listModels().map { it.id }
        assertTrue(ids.contains("gemini-4-hydrogen"))
        assertTrue(ids.contains("gemini-4-neon"))
        assertTrue(ids.contains("gemini-4-carbon"))
        assertTrue(ids.contains("gemini-3.8-flash"))
    }

    @Test
    fun `chat sends generateContent request and parses candidate text`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "candidates": [
                        {
                          "content": {
                            "parts": [{"text": "پاسخ تستی از gemini-4-hydrogen"}]
                          }
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val client = ClientFactory.create(
            provider = LlmProvider.GEMINI,
            openCodeApiKey = "",
            geminiApiKey = "AIzaSyTestKey1234567890",
            geminiBaseUrl = server.url("/").toString(),
        )
        val result = client.chat(
            model = "gemini-4-hydrogen",
            messages = listOf(ChatMessage(role = "user", content = "سلام")),
            systemPrompt = "دستیار فارسی",
        )

        assertEquals("پاسخ تستی از gemini-4-hydrogen", result)
        val req = server.takeRequest()
        assertTrue(req.path!!.startsWith("/v1beta/models/gemini-4-hydrogen:generateContent?key="))
    }

    @Test
    fun `429 rate limit retries and throws Persian error when exhausted`() = runTest {
        repeat(3) {
            server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"quota"}}"""))
        }
        val client = GeminiClient(
            apiKey = "AIzaSyTestKey1234567890",
            baseUrl = server.url("/").toString(),
        )
        var error: AgentApiException? = null
        try {
            client.chat("gemini-4-neon", listOf(ChatMessage(role = "user", content = "hi")))
        } catch (e: AgentApiException) {
            error = e
        }
        assertEquals(429, error?.httpCode)
        assertTrue(error?.message?.contains("۴۲۹") == true)
        assertEquals(3, server.requestCount)
    }
}
