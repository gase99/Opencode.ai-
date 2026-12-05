package com.example

import com.example.agent.ChatMessage
import com.example.agent.OpenCodeClient
import com.example.utils.AgentApiException
import com.example.utils.AgentValidationException
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenCodeClientTest {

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
    fun `listModels sends bearer oc_sk key and parses model metadata`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "data": [
                        {
                          "id": "gpt-6.2-astra",
                          "context_length": 128000,
                          "pricing": {"prompt": "0.001", "completion": "0.002"},
                          "capabilities": ["chat", "tools"]
                        },
                        {
                          "id": "deepseek-v4.1-flash-free",
                          "context_length": 64000
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val client = OpenCodeClient(
            apiKey = "oc_sk_valid_test_token_1234",
            baseUrl = server.url("/inference/").toString(),
        )
        val models = client.listModels()
        assertEquals(2, models.size)
        assertEquals("gpt-6.2-astra", models[0].id)
        assertEquals(128000, models[0].contextLength)
        assertEquals(listOf("chat", "tools"), models[0].capabilities)

        val recorded = server.takeRequest()
        assertEquals("/inference/v1/models", recorded.path)
        assertEquals("Bearer oc_sk_valid_test_token_1234", recorded.getHeader("Authorization"))
    }

    @Test
    fun `chat calls openai completions endpoint and retries on 500`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":{"message":"temp"}}"""))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"سلام از OpenCode"}}]}"""),
        )

        val client = OpenCodeClient(
            apiKey = "oc_sk_valid_test_token_1234",
            baseUrl = server.url("/inference/").toString(),
        )
        val reply = client.chat(
            model = "gpt-6.2-astra",
            messages = listOf(ChatMessage(role = "user", content = "سلام")),
        )

        assertEquals("سلام از OpenCode", reply)
        assertEquals(2, server.requestCount)
        server.takeRequest()
        val second = server.takeRequest()
        assertEquals("/inference/openai/v1/chat/completions", second.path)
    }

    @Test(expected = AgentValidationException::class)
    fun `invalid key prefix throws AgentValidationException`() = runTest {
        val client = OpenCodeClient(
            apiKey = "sk-invalid-prefix",
            baseUrl = server.url("/inference/").toString(),
        )
        client.listModels()
    }

    @Test
    fun `401 unauthorized maps to Persian error without retry`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"invalid key"}}"""))
        val client = OpenCodeClient(
            apiKey = "oc_sk_bad_key_123456",
            baseUrl = server.url("/inference/").toString(),
        )
        var caught: AgentApiException? = null
        try {
            client.listModels()
        } catch (e: AgentApiException) {
            caught = e
        }
        assertEquals(401, caught?.httpCode)
        assertTrue(caught?.message?.contains("نامعتبر") == true)
        assertEquals(1, server.requestCount)
    }
}
