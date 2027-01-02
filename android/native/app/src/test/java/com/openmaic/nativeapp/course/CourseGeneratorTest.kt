package com.openmaic.nativeapp.course

import com.openmaic.nativeapp.provider.OpenAiCompatibleClient
import com.openmaic.nativeapp.provider.ProviderRequestException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class CourseGeneratorTest {
    private lateinit var server: MockWebServer
    private val generator = CourseGenerator(
        OpenAiCompatibleClient(
            OkHttpClient.Builder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build(),
        ),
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
    fun generatesPlanFromModelContent() = runBlocking {
        val content = """{"title":"力与运动","chapters":[{"title":"惯性","objectives":["理解惯性"]}]}"""
        val body = """{"choices":[{"message":{"content":${JsonPrimitive(content)}}}]}"""
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))

        val plan = generator.generate(baseUrl(), "m", "k", "力与运动", "解题", "基础")

        assertEquals("力与运动", plan.title)
        assertEquals(1, plan.chapters.size)
        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.path)
        assertTrue(request.body.readUtf8().contains("力与运动"))
    }

    @Test
    fun rejectsInvalidPlanContent() = runBlocking {
        val body = """{"choices":[{"message":{"content":${JsonPrimitive("不是 JSON")}}}]}"""
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))

        val error = runCatching {
            generator.generate(baseUrl(), "m", "k", "t", "", "基础")
        }.exceptionOrNull()

        assertTrue(error is ProviderRequestException)
    }
}
