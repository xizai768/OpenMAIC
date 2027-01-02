package com.openmaic.nativeapp.settings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class ExternalTtsClientTest {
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

    private fun audioClient(): ExternalTtsClient = ExternalTtsClient(
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build(),
    )

    @Test
    fun synthesizesWithOpenAiCompatibleRequest() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "audio/mpeg")
                .setBody("ID3fake-audio"),
        )

        val audio = audioClient().synthesize(
            baseUrl = server.url("/v1").toString().trimEnd('/'),
            apiKey = "tts-key",
            text = "你好，老师",
            model = "tts-1",
            voice = "alloy",
            format = "mp3",
        )

        assertEquals("ID3fake-audio", audio.toString(Charsets.UTF_8))
        val request = server.takeRequest()
        assertEquals("/v1/audio/speech", request.path)
        assertEquals("POST", request.method)
        assertEquals("Bearer tts-key", request.getHeader("Authorization"))
        assertTrue(request.getHeader("Content-Type").orEmpty().startsWith("application/json"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"model\":\"tts-1\""))
        assertTrue(body.contains("\"input\":\"你好，老师\""))
        assertTrue(body.contains("\"voice\":\"alloy\""))
        assertTrue(body.contains("\"response_format\":\"mp3\""))
    }

    @Test
    fun acceptsFullEndpointAndOmitsOptionalFields() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "audio/wav")
                .setBody("RIFFfake-audio"),
        )

        audioClient().synthesize(
            baseUrl = server.url("/v1/audio/speech").toString(),
            apiKey = "  ",
            text = "测试",
            format = "WAV",
        )

        val request = server.takeRequest()
        assertEquals("/v1/audio/speech", request.path)
        assertNull(request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"input\":\"测试\""))
        assertTrue(body.contains("\"response_format\":\"wav\""))
        assertTrue(!body.contains("\"model\""))
        assertTrue(!body.contains("\"voice\""))
    }

    @Test
    fun rejectsInvalidEndpointBeforeNetwork() = runBlocking {
        val error = runCatching {
            audioClient().synthesize(
                baseUrl = "ftp://example.com/v1",
                apiKey = "tts-key",
                text = "测试",
            )
        }.exceptionOrNull()

        assertTrue(error is VoiceServiceException)
        assertTrue(error?.message.orEmpty().contains("服务地址无效"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun mapsAuthenticationError() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"message":"invalid token"}}"""),
        )

        val error = runCatching {
            audioClient().synthesize(
                baseUrl = server.url("/v1").toString(),
                apiKey = "bad-key",
                text = "测试",
            )
        }.exceptionOrNull()

        assertTrue(error is VoiceServiceException)
        assertEquals("通用 TTS API Key 无效或缺少授权（401）", error?.message)
        assertTrue((error as VoiceServiceException).detail.orEmpty().contains("invalid token"))
    }

    @Test
    fun rejectsJsonErrorEvenWithOkStatus() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":"voice not ready"}"""),
        )

        val error = runCatching {
            audioClient().synthesize(
                baseUrl = server.url("/v1").toString(),
                apiKey = null,
                text = "测试",
            )
        }.exceptionOrNull()

        assertTrue(error is VoiceServiceException)
        assertTrue(error?.message.orEmpty().contains("错误信息而不是音频"))
    }

    @Test
    fun resolvesBaseUrlAndFullEndpoint() {
        assertEquals(
            "https://example.com/v1/audio/speech",
            ExternalTtsEndpoint.resolve("https://example.com/v1/")?.toString(),
        )
        assertEquals(
            "https://example.com/v1/audio/speech",
            ExternalTtsEndpoint.resolve("https://example.com/v1/audio/speech")?.toString(),
        )
        assertEquals(
            "http://192.168.1.10:8880/audio/speech",
            ExternalTtsEndpoint.resolve("http://192.168.1.10:8880")?.toString(),
        )
        assertNull(ExternalTtsEndpoint.resolve("https://example.com/v1?token=1"))
        assertNull(ExternalTtsEndpoint.resolve("not-a-url"))
    }

    @Test
    fun emptyTextDoesNotCallTheNetwork() = runBlocking {
        val audio = audioClient().synthesize(
            baseUrl = server.url("/v1").toString(),
            apiKey = "tts-key",
            text = "   ",
        )

        assertTrue(audio.isEmpty())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun cancelsRequestWhenCoroutineIsCancelled() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "audio/mpeg")
                .setBody("too late")
                .setBodyDelay(3, TimeUnit.SECONDS),
        )
        val job = async(Dispatchers.Default) {
            audioClient().synthesize(
                baseUrl = server.url("/v1").toString(),
                apiKey = "tts-key",
                text = "测试",
            )
        }

        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        withTimeout(1_500) {
            job.cancelAndJoin()
        }

        assertTrue(job.isCancelled)
    }
}
