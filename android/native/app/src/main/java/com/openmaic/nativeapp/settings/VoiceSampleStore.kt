package com.openmaic.nativeapp.settings

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

data class VoiceSample(
    val path: String,
    val displayName: String,
    val sizeBytes: Long,
    val durationMs: Long?,
    val mimeType: String,
) {
    val durationLabel: String?
        get() = durationMs?.let { ms ->
            val totalSeconds = (ms / 1000).coerceAtLeast(0)
            "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
        }
}

/**
 * Copies a picked recording into a private cache directory for one clone
 * request. The original file is never modified; the cache copy is removed once
 * the clone succeeds or the user removes it.
 */
class VoiceSampleStore(private val context: Context) {
    private val directory = File(context.cacheDir, "voice-samples")

    suspend fun import(uri: Uri): VoiceSample = withContext(Dispatchers.IO) {
        directory.mkdirs()
        val displayName = queryDisplayName(uri)
        val mime = (context.contentResolver.getType(uri) ?: "").lowercase()
        val pickedExtension = displayName.substringAfterLast('.', "").lowercase()
        val extension = pickedExtension.takeIf { it in SUPPORTED_EXTENSIONS }
            ?: extensionForMime(mime)
        if (!mime.startsWith("audio/") && pickedExtension !in SUPPORTED_EXTENSIONS && extension.isBlank()) {
            throw IOException("请选择音频文件（MP3、WAV、M4A 或 OPUS）")
        }
        val resolvedExtension = extension.ifBlank { "audio" }
        val target = File(directory, "sample_${System.currentTimeMillis()}_${System.nanoTime() % 100_000}.$resolvedExtension")
        val temp = File(directory, ".${target.name}.tmp")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("无法读取所选录音")
            input.use { source ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_BYTES) {
                            throw IOException("录音文件超过 20 MB，请剪短或压缩后再试")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            val durationMs = readDuration(temp)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            VoiceSample(
                path = target.absolutePath,
                displayName = displayName.ifBlank { "参考录音" },
                sizeBytes = target.length(),
                durationMs = durationMs,
                mimeType = mime.ifBlank { mimeForExtension(resolvedExtension) },
            )
        } catch (e: Throwable) {
            temp.delete()
            target.delete()
            throw e
        }
    }

    fun delete(path: String) {
        if (path.isBlank()) return
        runCatching { File(path).delete() }
    }

    private fun queryDisplayName(uri: Uri): String {
        val resolver = context.contentResolver
        val queried = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use ""
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index < 0) return@use ""
                cursor.getString(index)?.trim().orEmpty()
            }.orEmpty()
        }.getOrNull().orEmpty()
        if (queried.isNotEmpty()) return queried.take(120)
        return uri.lastPathSegment?.substringAfterLast('/')?.take(120).orEmpty()
    }

    private fun readDuration(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.takeIf { it > 0 }
        } catch (e: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extensionForMime(mime: String): String = when {
        mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
        mime.contains("wav") || mime.contains("wave") -> "wav"
        mime.contains("m4a") || mime.contains("mp4") || mime.contains("aac") -> "m4a"
        mime.contains("opus") -> "opus"
        mime.contains("ogg") -> "ogg"
        mime.contains("flac") -> "flac"
        mime.contains("amr") -> "amr"
        mime.contains("3gpp") -> "3gp"
        else -> ""
    }

    private fun mimeForExtension(extension: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: if (extension == "opus") "audio/opus" else "application/octet-stream"

    companion object {
        const val MAX_BYTES = 20L * 1024 * 1024
        const val RECOMMENDED_MIN_DURATION_MS = 10_000L
        private val SUPPORTED_EXTENSIONS = setOf(
            "wav", "mp3", "m4a", "opus", "ogg", "aac", "flac", "amr", "3gp",
            "wave", "oga",
        )
    }
}
