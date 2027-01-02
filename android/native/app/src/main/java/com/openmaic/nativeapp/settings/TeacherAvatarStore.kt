package com.openmaic.nativeapp.settings

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Stores a custom teacher avatar copied from the system picker. */
class TeacherAvatarStore(private val context: Context) {
    private val directory = File(context.filesDir, "teacher")

    fun file(name: String): File? {
        if (name.isBlank()) return null
        val file = File(directory, name)
        return file.takeIf { it.isFile }
    }

    suspend fun import(uri: Uri): String = withContext(Dispatchers.IO) {
        directory.mkdirs()
        val name = "avatar_${System.currentTimeMillis()}.img"
        val target = File(directory, name)
        val temp = File(directory, ".$name.tmp")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("无法读取所选图片")
            input.use { source ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_BYTES) throw IOException("图片超过 20 MB，请先压缩")
                        output.write(buffer, 0, read)
                    }
                }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IOException("无法读取这张图片，请换用 JPG/PNG/WebP")
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            name
        } catch (e: Throwable) {
            temp.delete()
            target.delete()
            throw e
        }
    }

    fun delete(name: String) {
        if (name.isBlank()) return
        runCatching { File(directory, name).delete() }
    }

    companion object {
        const val MAX_BYTES = 20L * 1024 * 1024
    }
}
