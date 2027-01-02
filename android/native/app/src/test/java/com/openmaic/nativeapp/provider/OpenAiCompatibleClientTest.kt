package com.openmaic.nativeapp.provider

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

class OpenAiCompatibleClientTest {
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
    fun returnsMessageContentAndSendsMessages() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"role":"assistant","content":"你好"}}],"usage":{}}""",
            ),
        )

        val content = client.chatCompletion(
            baseUrlInput = baseUrl(),
            model = "test-model",
            apiKey = "test-key",
            messages = listOf(ChatMessage("system", "系统"), ChatMessage("user", "问题")),
            temperature = 0.4,
        )

        assertEquals("你好", content)
        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer test-key", request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"model\":\"test-model\""))
        assertTrue(body.contains("\"stream\":false"))
        assertTrue(body.contains("问题"))
        assertTrue(body.contains("系统"))
    }

    @Test
    fun mapsUnauthorizedToProviderException() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("bad key"))

        val error = runCatching {
            client.chatCompletion(baseUrl(), "test-model", "test-key", listOf(ChatMessage("user", "hi")))
        }.exceptionOrNull()

        assertTrue(error is ProviderRequestException)
        assertEquals("API Key 无效或未授权（401）", error?.message)
    }

    @Test
    fun rejectsUnparseableResponse() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("not json"))

        val error = runCatching {
            client.chatCompletion(baseUrl(), "test-model", "test-key", listOf(ChatMessage("user", "hi")))
        }.exceptionOrNull()

        assertTrue(error is ProviderRequestException)
    }

    @Test
    fun rejectsEmptyContent() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[{"message":{"content":"   "}}]}"""))

        val error = runCatching {
            client.chatCompletion(baseUrl(), "test-model", "test-key", listOf(ChatMessage("user", "hi")))
        }.exceptionOrNull()

        assertTrue(error is ProviderRequestException)
    }

    @Test
    fun validatesInputBeforeNetwork() = runBlocking {
        val noKey = runCatching {
            client.chatCompletion(baseUrl(), "test-model", "  ", listOf(ChatMessage("user", "hi")))
        }.exceptionOrNull()
        val noModel = runCatching {
            client.chatCompletion(baseUrl(), " ", "k", listOf(ChatMessage("user", "hi")))
        }.exceptionOrNull()
        val badUrl = runCatching {
            client.chatCompletion("bad url", "m", "k", listOf(ChatMessage("user", "hi")))
        }.exceptionOrNull()

        assertTrue(noKey is ProviderRequestException)
        assertTrue(noModel is ProviderRequestException)
        assertTrue(badUrl is ProviderRequestException)
        assertEquals(0, server.requestCount)
    }
}
