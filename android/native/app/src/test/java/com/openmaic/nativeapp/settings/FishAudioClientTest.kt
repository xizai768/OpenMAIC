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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

class FishAudioClientTest {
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

    private fun apiClient(): FishAudioClient = FishAudioClient(
        baseUrl = server.url("/").toString().trimEnd('/'),
        client = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build(),
    )

    @Test
    fun synthesizesAudioWithReferenceId() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "audio/mpeg")
                .setBody("ID3fake-audio"),
        )

        val audio = apiClient().synthesize(
            apiKey = "fish-key",
            text = "你好，纳西妲",
            voiceId = "voice-1",
            model = FishAudioClient.MODEL_FREE,
        )

        assertEquals("ID3fake-audio", audio.toString(Charsets.UTF_8))
        val request = server.takeRequest()
        assertEquals("/v1/tts", request.path)
        assertEquals("POST", request.method)
        assertEquals("Bearer fish-key", request.getHeader("Authorization"))
        assertEquals("s3-pro-free", request.getHeader("model"))
        assertTrue(request.getHeader("Content-Type").orEmpty().startsWith("application/json"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"text\":\"你好，纳西妲\""))
        assertTrue(body.contains("\"reference_id\":\"voice-1\""))
        assertTrue(body.contains("\"format\":\"mp3\""))
    }

    @Test
    fun usesStandardModelHeaderWhenRequested() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "audio/mpeg")
                .setBody("audio"),
        )

        apiClient().synthesize(
            apiKey = "fish-key",
            text = "测试",
            voiceId = "voice-1",
            model = FishAudioClient.MODEL_STANDARD,
        )

        assertEquals("s3-pro", server.takeRequest().getHeader("model"))
    }

    @Test
    fun mapsInvalidKeyFromSynthesize() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"message":"invalid api key"}"""),
        )

        val error = runCatching {
            apiClient().synthesize("fish-key", "测试", "voice-1")
        }.exceptionOrNull()

        assertTrue(error is VoiceServiceException)
        assertEquals("Fish Audio API Key 无效（401）", error?.message)
        assertTrue((error as VoiceServiceException).detail.orEmpty().contains("invalid api key"))
    }

    @Test
    fun mapsQuotaError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(402).setBody("no credit"))

        val error = runCatching {
            apiClient().synthesize("fish-key", "测试", "voice-1")
        }.exceptionOrNull()

        assertTrue(error is VoiceServiceException)
        assertTrue(error?.message.orEmpty().contains("额度不足"))
    }

    @Test
    fun rejectsJsonErrorEvenWithOkStatus() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"message":"voice not ready"}"""),
        )

        val error = runCatching {
            apiClient().synthesize("fish-key", "测试", "voice-1")
        }.exceptionOrNull()

        assertTrue(error is VoiceServiceException)
        assertTrue(error?.message.orEmpty().contains("错误响应"))
    }

    @Test
    fun clonesVoiceWithMultipartFields() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"_id":"voice-42","title":"My Voice","state":"trained"}"""),
        )
        val sample = File.createTempFile("voice-sample", ".wav")
        sample.writeBytes("fake audio bytes".toByteArray())
        try {
            val clone = apiClient().cloneVoice(
                apiKey = "fish-key",
                title = "My Voice",
                audioFile = sample,
                mimeType = "audio/wav",
            )

            assertEquals("voice-42", clone.id)
            assertEquals("My Voice", clone.title)
            assertEquals("trained", clone.state)
            val request = server.takeRequest()
            assertEquals("/model", request.path)
            assertEquals("Bearer fish-key", request.getHeader("Authorization"))
            assertTrue(request.getHeader("Content-Type").orEmpty().startsWith("multipart/form-data"))
            val body = request.body.readUtf8()
            assertTrue(body.contains("name=\"type\""))
            assertTrue(body.contains("tts"))
            assertTrue(body.contains("name=\"title\""))
            assertTrue(body.contains("My Voice"))
            assertTrue(body.contains("name=\"visibility\""))
            assertTrue(body.contains("private"))
            assertTrue(body.contains("name=\"train_mode\""))
            assertTrue(body.contains("fast"))
            assertTrue(body.contains("name=\"voices\""))
            assertTrue(body.contains(sample.name))
            assertTrue(body.contains("fake audio bytes"))
        } finally {
            sample.delete()
        }
    }

    @Test
    fun waitsForVoiceTrainingToFinish() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"_id":"voice-7","state":"created"}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"id":"voice-7","state":"trained"}"""),
        )
        val sample = File.createTempFile("voice-sample", ".wav")
        sample.writeBytes("fake audio bytes".toByteArray())
        try {
            val clone = apiClient().cloneVoice(
                apiKey = "fish-key",
                title = "Being Trained",
                audioFile = sample,
                mimeType = "audio/wav",
            )

            assertEquals("voice-7", clone.id)
            assertEquals("trained", clone.state)
            val create = server.takeRequest()
            val poll = server.takeRequest()
            assertEquals("/model", create.path)
            assertEquals("/model/voice-7", poll.path)
            assertEquals("GET", poll.method)
        } finally {
            sample.delete()
        }
    }

    @Test
    fun reportsFailedClone() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"_id":"voice-bad","state":"failed"}"""),
        )
        val sample = File.createTempFile("voice-sample", ".mp3")
        sample.writeBytes("fake audio bytes".toByteArray())
        try {
            val error = runCatching {
                apiClient().cloneVoice("fish-key", "Bad", sample, "audio/mpeg")
            }.exceptionOrNull()

            assertTrue(error is VoiceServiceException)
            assertTrue(error?.message.orEmpty().contains("克隆失败"))
        } finally {
            sample.delete()
        }
    }

    @Test
    fun deletesVoiceModel() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status":200,"message":"ok"}"""),
        )

        apiClient().deleteVoice("fish-key", "voice-1")

        val request = server.takeRequest()
        assertEquals("/model/voice-1", request.path)
        assertEquals("DELETE", request.method)
        assertEquals("Bearer fish-key", request.getHeader("Authorization"))
    }

    @Test
    fun treatsMissingVoiceAsAlreadyDeleted() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(404)
                .setBody("""{"message":"not found"}"""),
        )

        apiClient().deleteVoice("fish-key", "voice-missing")

        assertEquals("/model/voice-missing", server.takeRequest().path)
    }

    @Test
    fun mapsDeletePermissionError() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setBody("""{"message":"missing model write permission"}"""),
        )

        val error = runCatching {
            apiClient().deleteVoice("fish-key", "voice-1")
        }.exceptionOrNull()

        assertTrue(error is VoiceServiceException)
        assertEquals("Fish Audio API Key 权限不足（403）", error?.message)
    }

    @Test
    fun cancelsTheRequestWhenTheCoroutineIsCancelled() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "audio/mpeg")
                .setBody("too late")
                .setBodyDelay(3, TimeUnit.SECONDS),
        )
        val job = async(Dispatchers.Default) {
            apiClient().synthesize("fish-key", "测试", "voice-1")
        }

        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        withTimeout(1_500) {
            job.cancelAndJoin()
        }

        assertTrue(job.isCancelled)
    }

    @Test
    fun validatesKeyBeforeNetwork() = runBlocking {
        val sample = File.createTempFile("voice-sample", ".wav")
        sample.writeBytes("fake audio bytes".toByteArray())
        try {
            val synthError = runCatching {
                apiClient().synthesize("  ", "测试", "voice-1")
            }.exceptionOrNull()
            val cloneError = runCatching {
                apiClient().cloneVoice("  ", "Test", sample, "audio/wav")
            }.exceptionOrNull()

            assertTrue(synthError is VoiceServiceException)
            assertTrue(cloneError is VoiceServiceException)
            assertEquals("请先填写 Fish Audio API Key", synthError?.message)
            assertEquals("请先填写 Fish Audio API Key", cloneError?.message)
            assertEquals(0, server.requestCount)
        } finally {
            sample.delete()
        }
    }
}
