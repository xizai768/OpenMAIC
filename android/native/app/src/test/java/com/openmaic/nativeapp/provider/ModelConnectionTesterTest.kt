package com.openmaic.nativeapp.provider

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class ModelConnectionTesterTest {
    private lateinit var server: MockWebServer
    private val tester = ModelConnectionTester(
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
    fun succeedsWithModelsEndpoint() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[{"id":"m"}]}"""))

        val result = tester.test(baseUrl(), model = "test-model", apiKey = "test-key")

        assertTrue(result.ok)
        val request = server.takeRequest()
        assertEquals("/v1/models", request.path)
        assertEquals("Bearer test-key", request.getHeader("Authorization"))
    }

    @Test
    fun fallsBackToChatCompletionsWhenModelsMissing() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[]}"""))

        val result = tester.test(baseUrl(), model = "test-model", apiKey = "test-key")

        assertTrue(result.ok)
        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals("/v1/models", first.path)
        assertEquals("/v1/chat/completions", second.path)
        assertTrue(second.body.readUtf8().contains("\"model\":\"test-model\""))
    }

    @Test
    fun mapsUnauthorizedWithoutFallback() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("bad key"))

        val result = tester.test(baseUrl(), model = "test-model", apiKey = "test-key")

        assertFalse(result.ok)
        assertEquals("API Key 无效或未授权（401）", result.message)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun mapsRateLimit() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429))

        val result = tester.test(baseUrl(), model = "test-model", apiKey = "test-key")

        assertFalse(result.ok)
        assertTrue(result.message.contains("429"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun mapsServerError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))

        val result = tester.test(baseUrl(), model = "test-model", apiKey = "test-key")

        assertFalse(result.ok)
        assertTrue(result.message.contains("503"))
    }

    @Test
    fun rejectsInvalidBaseUrl() = runBlocking {
        val result = tester.test("not a valid url", model = "", apiKey = "test-key")

        assertFalse(result.ok)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun requiresModelForChatFallback() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))

        val result = tester.test(baseUrl(), model = "", apiKey = "test-key")

        assertFalse(result.ok)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun requiresApiKey() = runBlocking {
        val result = tester.test(baseUrl(), model = "test-model", apiKey = "  ")

        assertFalse(result.ok)
        assertEquals(0, server.requestCount)
    }
}
