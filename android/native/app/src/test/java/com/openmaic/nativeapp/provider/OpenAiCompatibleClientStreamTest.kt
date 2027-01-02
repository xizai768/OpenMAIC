package com.openmaic.nativeapp.provider

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class OpenAiCompatibleClientStreamTest {
    private lateinit var server: MockWebServer
    private val client = OpenAiCompatibleClient(
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build(),
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun baseUrl(): String = server.url("/v1").toString().trimEnd('/')

    @Test
    fun streamsSseDeltasInOrder() = runBlocking {
        val sse = "data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n" +
            "data: {\"choices\":[{\"delta\":{\"content\":\"好\"}}]}\n\n" +
            "data: [DONE]\n\n"
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(sse),
        )

        val chunks = client.chatCompletionStream(
            baseUrl(), "m", "k", listOf(ChatMessage("user", "hi")),
        ).toList()

        assertEquals(listOf("你", "好"), chunks)
        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"stream\":true"))
        assertTrue(body.contains("\"model\":\"m\""))
    }

    @Test
    fun emitsSingleChunkForPlainJsonResponse() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"content":"完整回答"}}]}"""),
        )

        val chunks = client.chatCompletionStream(
            baseUrl(), "m", "k", listOf(ChatMessage("user", "hi")),
        ).toList()

        assertEquals(listOf("完整回答"), chunks)
    }

    @Test
    fun closesFlowWithProviderError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("bad key"))

        val error = runCatching {
            client.chatCompletionStream(
                baseUrl(), "m", "k", listOf(ChatMessage("user", "hi")),
            ).toList()
        }.exceptionOrNull()

        assertTrue(error is ProviderRequestException)
        assertEquals("API Key 无效或未授权（401）", error?.message)
    }
}
