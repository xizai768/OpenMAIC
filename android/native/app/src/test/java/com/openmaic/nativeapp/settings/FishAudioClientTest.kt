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
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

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
    fun streamsTtsAudioWithLowLatencySettings() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "audio/mpeg")
                .setBody("ID3streamed-audio"),
        )
        val audio = ByteArrayOutputStream()
        val callbacks = AtomicInteger(0)

        apiClient().streamSpeech(
            apiKey = "fish-key",
            text = "你好",
            voiceId = "voice-1",
            model = FishAudioClient.MODEL_FREE,
        ) { chunk ->
            callbacks.incrementAndGet()
            audio.write(chunk)
        }

        assertEquals("ID3streamed-audio", audio.toString("UTF-8"))
        assertTrue(callbacks.get() >= 1)
        val request = server.takeRequest()
        assertEquals("/v1/tts", request.path)
        assertEquals("POST", request.method)
        assertEquals("Bearer fish-key", request.getHeader("Authorization"))
        assertEquals("s3-pro-free", request.getHeader("model"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"text\":\"你好\""))
        assertTrue(body.contains("\"reference_id\":\"voice-1\""))
        assertTrue(body.contains("\"format\":\"mp3\""))
        assertTrue(body.contains("\"chunk_length\":100"))
        assertTrue(body.contains("\"latency\":\"low\""))
    }

    @Test
    fun streamMapsJsonErrorBeforeDeliveringAudio() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"message":"voice not ready"}"""),
        )
        val callbacks = AtomicInteger(0)

        val error = runCatching {
            apiClient().streamSpeech("fish-key", "测试", "voice-1") {
                callbacks.incrementAndGet()
            }
        }.exceptionOrNull()

        assertTrue(error is VoiceServiceException)
        assertTrue(error?.message.orEmpty().contains("错误响应"))
        assertEquals(0, callbacks.get())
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
        assertEquals(401, (error as VoiceServiceException).code)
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

    @Test
    fun listsOnlyTheAccountsVoices() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "total": 2,
                      "items": [
                        {"_id":"voice-a","title":"我的声音","state":"trained"},
                        {"id":"voice-b","title":"另一个音色","state":"created"}
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val voices = apiClient().listVoices("fish-key")

        assertEquals(2, voices.size)
        assertEquals("voice-a", voices[0].id)
        assertEquals("我的声音", voices[0].title)
        assertEquals("trained", voices[0].state)
        assertEquals("voice-b", voices[1].id)
        assertEquals("另一个音色", voices[1].title)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        val path = request.path.orEmpty()
        assertTrue(path.startsWith("/model?"))
        assertTrue(path.contains("self=true"))
        assertTrue(path.contains("page_size=100"))
        assertTrue(path.contains("page_number=1"))
        assertEquals("Bearer fish-key", request.getHeader("Authorization"))
    }

    @Test
    fun readsAnExistingVoiceByIdOrLink() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"_id":"voice-42","title":"已有音色","state":"trained"}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"_id":"voice-42","title":"已有音色","state":"trained"}"""),
        )

        val voice = apiClient().getVoice("fish-key", "voice-42")
        val linked = apiClient().getVoice(
            "fish-key",
            "https://fish.audio/m/voice-42/",
        )

        assertEquals("voice-42", voice.id)
        assertEquals("已有音色", voice.title)
        assertEquals("trained", voice.state)
        assertEquals("voice-42", linked.id)
        val directRequest = server.takeRequest()
        assertEquals("GET", directRequest.method)
        assertEquals("/model/voice-42", directRequest.path)
        assertEquals("Bearer fish-key", directRequest.getHeader("Authorization"))
        val linkRequest = server.takeRequest()
        assertEquals("/model/voice-42", linkRequest.path)
    }

    @Test
    fun rejectsMalformedExistingVoiceIdBeforeNetwork() = runBlocking {
        val error = runCatching {
            apiClient().getVoice("fish-key", "voice id with spaces")
        }.exceptionOrNull()

        assertTrue(error is VoiceServiceException)
        assertEquals("音色 ID 格式不正确，请填写 Fish Audio 音色 ID", error?.message)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun mapsPermissionErrorWithHttpCode() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setBody("""{"message":"insufficient scope"}"""),
        )

        val error = runCatching {
            apiClient().getVoice("fish-key", "voice-42")
        }.exceptionOrNull()

        assertTrue(error is VoiceServiceException)
        assertEquals("Fish Audio API Key 权限不足（403）", error?.message)
        assertEquals(403, (error as VoiceServiceException).code)
    }
}
