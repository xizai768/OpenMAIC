package com.openmaic.nativeapp.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class StreamingAudioSourceTest {
    @Test
    fun readsBytesAsTheyArriveAndStopsAtEof() {
        val buffer = GrowingAudioBuffer()
        val target = ByteArray(8)

        buffer.append("abc".toByteArray())
        assertEquals(3, buffer.readAt(0, target, 0, target.size))
        assertEquals("abc", String(target, 0, 3))

        buffer.append("def".toByteArray())
        assertEquals(3, buffer.readAt(3, target, 0, target.size))
        assertEquals("def", String(target, 0, 3))

        buffer.finish()
        assertEquals(-1, buffer.readAt(6, target, 0, target.size))
    }

    @Test
    fun blockedReadWakesWhenBytesArrive() {
        val buffer = GrowingAudioBuffer()
        val executor = Executors.newSingleThreadExecutor()
        try {
            val future = executor.submit<Int> { buffer.readAt(0, ByteArray(4), 0, 4) }
            Thread.sleep(50)
            buffer.append("abcd".toByteArray())
            assertEquals(4, future.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun failureWakesBlockedReadWithTheOriginalMessage() {
        val buffer = GrowingAudioBuffer()
        val executor = Executors.newSingleThreadExecutor()
        try {
            val future = executor.submit<Int> { buffer.readAt(0, ByteArray(4), 0, 4) }
            Thread.sleep(50)
            buffer.fail(VoiceServiceException("Fish Audio API Key 无效（401）"))
            val error = runCatching { future.get(2, TimeUnit.SECONDS) }.exceptionOrNull()
            assertTrue(error?.cause is IOException)
            assertTrue(error?.cause?.message.orEmpty().contains("401"))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun cancelWakesBlockedRead() {
        val buffer = GrowingAudioBuffer()
        val executor = Executors.newSingleThreadExecutor()
        try {
            val future = executor.submit<Int> { buffer.readAt(0, ByteArray(4), 0, 4) }
            Thread.sleep(50)
            buffer.cancel()
            val error = runCatching { future.get(2, TimeUnit.SECONDS) }.exceptionOrNull()
            assertTrue(error?.cause is IOException)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun readPastAvailableBytesEndsAtEof() {
        val buffer = GrowingAudioBuffer()
        val executor = Executors.newSingleThreadExecutor()
        try {
            buffer.append("abc".toByteArray())
            val future = executor.submit<Int> { buffer.readAt(10, ByteArray(4), 0, 4) }
            Thread.sleep(50)
            buffer.finish()
            assertEquals(-1, future.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun timeoutSurfacesAsIOException() {
        val buffer = GrowingAudioBuffer(readTimeoutMs = 30)
        val error = runCatching {
            buffer.readAt(0, ByteArray(4), 0, 4)
        }.exceptionOrNull()
        assertTrue(error is IOException)
    }

    @Test
    fun growsBeyondTheInitialBuffer() {
        val buffer = GrowingAudioBuffer()
        val payload = ByteArray(70_000) { (it % 251).toByte() }
        buffer.append(payload)
        val target = ByteArray(payload.size)
        assertEquals(payload.size, buffer.readAt(0, target, 0, target.size))
        assertTrue(target.contentEquals(payload))
    }
}
