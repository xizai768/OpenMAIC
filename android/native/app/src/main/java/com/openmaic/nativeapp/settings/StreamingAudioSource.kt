package com.openmaic.nativeapp.settings

import android.media.MediaDataSource
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * A growing in-memory byte buffer that lets MediaPlayer read a stream while
 * network bytes are still arriving. Reads block until enough bytes exist, the
 * stream ends, or the request fails/cancels.
 */
internal class GrowingAudioBuffer(
    private val readTimeoutMs: Long = 120_000L,
) {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var data = ByteArray(INITIAL_CAPACITY)
    private var size = 0
    private var complete = false
    private var canceled = false
    private var failure: Throwable? = null

    fun append(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        lock.withLock {
            if (canceled) return
            ensureCapacity(size + bytes.size)
            System.arraycopy(bytes, 0, data, size, bytes.size)
            size += bytes.size
            changed.signalAll()
        }
    }

    fun finish() {
        lock.withLock {
            complete = true
            changed.signalAll()
        }
    }

    fun fail(error: Throwable) {
        lock.withLock {
            failure = failure ?: error
            complete = true
            changed.signalAll()
        }
    }

    fun cancel() {
        lock.withLock {
            canceled = true
            complete = true
            changed.signalAll()
        }
    }

    fun failureOrNull(): Throwable? = lock.withLock { failure }

    fun readAt(
        position: Long,
        target: ByteArray,
        offset: Int,
        length: Int,
        timeoutMs: Long = readTimeoutMs,
    ): Int {
        if (length <= 0) return 0
        if (position < 0) return -1
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        lock.withLock {
            while (true) {
                if (canceled) throw IOException("播放已取消")
                failure?.let { throw IOException(it.message ?: "语音流读取失败", it) }
                if (position < size) {
                    val count = minOf(length.toLong(), size - position).toInt()
                    System.arraycopy(data, position.toInt(), target, offset, count)
                    return count
                }
                if (complete) return -1
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0) throw IOException("语音流超时")
                changed.awaitNanos(minOf(remaining, 250_000_000L))
            }
        }
    }

    private fun ensureCapacity(required: Int) {
        if (required <= data.size) return
        var next = data.size
        while (next < required) {
            next = if (next > Int.MAX_VALUE / 2) Int.MAX_VALUE else next * 2
        }
        data = data.copyOf(next)
    }

    private companion object {
        const val INITIAL_CAPACITY = 64 * 1024
    }
}

/**
 * Bridges the growing stream buffer to MediaPlayer. The size is unknown until
 * the end, so players treat it as a live stream and request bytes sequentially.
 */
internal class BufferedMediaDataSource(
    private val buffer: GrowingAudioBuffer,
) : MediaDataSource() {
    fun failureOrNull(): Throwable? = buffer.failureOrNull()

    override fun readAt(position: Long, target: ByteArray, offset: Int, size: Int): Int =
        buffer.readAt(position, target, offset, size)

    override fun getSize(): Long = -1

    override fun close() {
        buffer.cancel()
    }
}
