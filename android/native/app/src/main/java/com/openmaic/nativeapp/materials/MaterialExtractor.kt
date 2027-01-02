package com.openmaic.nativeapp.materials

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

data class MaterialFileInfo(
    val name: String,
    val mime: String?,
    val sizeBytes: Long,
)

data class MaterialExtractionResult(
    val text: String,
    val note: String = "",
)

/**
 * Extracts readable text from a picked document. The original file is only
 * copied to the app cache for the duration of parsing and is never kept.
 */
class MaterialExtractor(context: Context) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver

    init {
        runCatching { PDFBoxResourceLoader.init(appContext) }
    }

    suspend fun describe(uri: Uri): MaterialFileInfo = withContext(Dispatchers.IO) {
        var name: String? = null
        var size = 0L
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        }
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        val fallback = uri.lastPathSegment?.substringAfterLast('/')
        MaterialFileInfo(
            name = (name ?: fallback ?: "导入材料").trim().ifBlank { "导入材料" },
            mime = mime,
            sizeBytes = size,
        )
    }

    suspend fun extract(uri: Uri, info: MaterialFileInfo): MaterialExtractionResult =
        withContext(Dispatchers.IO) {
            val kind = MaterialTypes.detect(info.name, info.mime)
            if (kind == MaterialKind.UNKNOWN) {
                throw MaterialParseException(MaterialTypes.unsupportedReason(info.name))
            }
            val file = copyToCache(uri)
            try {
                val result = when (kind) {
                    MaterialKind.PDF -> extractPdf(file)
                    MaterialKind.IMAGE -> extractImage(file)
                    MaterialKind.WORD -> MaterialExtractionResult(MaterialParsers.extractDocx(file))
                    MaterialKind.SLIDES -> MaterialExtractionResult(MaterialParsers.extractPptx(file))
                    MaterialKind.SPREADSHEET -> MaterialExtractionResult(MaterialParsers.extractXlsx(file))
                    MaterialKind.EBOOK -> MaterialExtractionResult(MaterialParsers.extractEpub(file))
                    MaterialKind.TEXT -> extractText(file, info.name)
                    MaterialKind.UNKNOWN -> throw MaterialParseException(MaterialTypes.unsupportedReason(info.name))
                }
                finish(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: MaterialParseException) {
                throw e
            } catch (e: InvalidPasswordException) {
                throw MaterialParseException("这个 PDF 已加密，请先解除密码后再导入", e)
            } catch (e: OutOfMemoryError) {
                throw MaterialParseException("文件过大，内存不足，请拆分或压缩后再导入", e)
            } catch (e: Exception) {
                throw MaterialParseException(
                    "无法解析这个文件，它可能已损坏、受密码保护或格式不受支持",
                    e,
                )
            } finally {
                file.delete()
            }
        }

    private fun finish(result: MaterialExtractionResult): MaterialExtractionResult {
        var text = MaterialParsers.normalizeText(result.text)
        if (text.isBlank()) {
            throw MaterialParseException(
                "没有识别到文字。请换用更清晰的图片、可复制文字的 PDF，或另存为支持的文件格式",
            )
        }
        var note = result.note.trim()
        if (text.length > MAX_STORED_CHARS) {
            text = text.take(MAX_STORED_CHARS)
            note = listOf(note, "内容较长，仅保留前 $MAX_STORED_CHARS 字").filter { it.isNotBlank() }
                .joinToString("；")
        }
        return MaterialExtractionResult(text, note)
    }

    private fun extractText(file: File, name: String): MaterialExtractionResult {
        val bytes = readPrefix(file, MAX_TEXT_FILE_BYTES)
        val extension = MaterialTypes.extensionOf(name)
        val text = if (extension == "html" || extension == "htm") {
            MaterialParsers.extractHtml(MaterialParsers.decodeText(bytes))
        } else {
            MaterialParsers.extractPlain(bytes)
        }
        return MaterialExtractionResult(text)
    }

    private fun readPrefix(file: File, limit: Long): ByteArray {
        FileInputStream(file).use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (total < limit) {
                val read = input.read(buffer)
                if (read < 0) break
                val allowed = min(read.toLong(), limit - total).toInt()
                output.write(buffer, 0, allowed)
                total += allowed
                if (allowed < read) break
            }
            return output.toByteArray()
        }
    }

    private suspend fun extractImage(file: File): MaterialExtractionResult {
        val bitmap = decodeBitmap(file)
        try {
            val recognizer = newRecognizer()
            try {
                val text = recognize(recognizer, bitmap)
                return MaterialExtractionResult(
                    text = text,
                    note = "图片文字由本机 OCR 识别，可能存在错字",
                )
            } finally {
                recognizer.close()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun extractPdf(file: File): MaterialExtractionResult {
        val textLayer = runCatching {
            PDDocument.load(file).use { document ->
                val text = PDFTextStripper().getText(document)
                text to document.numberOfPages
            }
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            if (error is InvalidPasswordException) {
                throw MaterialParseException("这个 PDF 已加密，请先解除密码后再导入", error)
            }
            "" to 0
        }
        val rawText = MaterialParsers.normalizeText(textLayer.first)
        val pageCount = textLayer.second
        if (looksLikeTextLayer(rawText, pageCount)) {
            return MaterialExtractionResult(rawText)
        }
        val (ocrText, ocrNote) = ocrPdf(file)
        val normalizedOcr = MaterialParsers.normalizeText(ocrText)
        if (normalizedOcr.isBlank()) {
            if (rawText.isNotBlank()) return MaterialExtractionResult(rawText)
            throw MaterialParseException(
                "没有从 PDF 中提取到文字。它可能是扫描件，请尝试更清晰的 PDF 或逐页拍照导入",
            )
        }
        return MaterialExtractionResult(
            text = normalizedOcr,
            note = ocrNote.ifEmpty { "已使用本机 OCR 识别 PDF 文字，可能存在错字" },
        )
    }

    private fun looksLikeTextLayer(text: String, pageCount: Int): Boolean {
        if (text.isBlank()) return false
        val expected = max(40, pageCount.coerceAtLeast(1) * 25)
        if (text.length < expected) return false
        val nonWhitespace = text.count { !it.isWhitespace() }
        if (nonWhitespace == 0) return false
        val readable = text.count { it.isLetterOrDigit() || it.code >= 0x4E00 }
        return readable.toFloat() / nonWhitespace >= 0.35f
    }

    private suspend fun ocrPdf(file: File): Pair<String, String> {
        val builder = StringBuilder()
        var pageCount = 0
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            val renderer = PdfRenderer(descriptor)
            try {
                pageCount = renderer.pageCount
                val pages = min(pageCount, MAX_OCR_PAGES)
                val recognizer = newRecognizer()
                try {
                    for (index in 0 until pages) {
                        val page = renderer.openPage(index)
                        try {
                            val width = 1500
                            val height = (page.height.toFloat() / page.width * width)
                                .toInt()
                                .coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            try {
                                bitmap.eraseColor(Color.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val pageText = recognize(recognizer, bitmap)
                                if (pageText.isNotBlank()) {
                                    if (builder.isNotEmpty()) builder.append('\n')
                                    builder.append(pageText)
                                }
                            } finally {
                                bitmap.recycle()
                            }
                        } finally {
                            page.close()
                        }
                    }
                } finally {
                    recognizer.close()
                }
            } finally {
                renderer.close()
            }
        }
        val note = when {
            pageCount > MAX_OCR_PAGES ->
                "扫描版 PDF，已用本机 OCR 识别前 $MAX_OCR_PAGES 页（共 $pageCount 页），可能存在错字"
            pageCount > 0 -> "已使用本机 OCR 识别 PDF 文字，可能存在错字"
            else -> ""
        }
        return builder.toString() to note
    }

    private fun newRecognizer(): TextRecognizer =
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())

    private suspend fun recognize(recognizer: TextRecognizer, bitmap: Bitmap): String {
        val image = InputImage.fromBitmap(bitmap, 0)
        return recognizer.process(image).await().text
    }

    private fun decodeBitmap(file: File): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw MaterialParseException("无法读取这张图片，请换用 JPG/PNG/WebP 格式")
        }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_IMAGE_DIMENSION) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, options)
            ?: throw MaterialParseException("无法读取这张图片，请换用 JPG/PNG/WebP 格式")
    }

    private fun copyToCache(uri: Uri): File {
        val temp = File.createTempFile("openmaic-material-", ".tmp", appContext.cacheDir)
        try {
            val input = resolver.openInputStream(uri)
                ?: throw MaterialParseException("无法读取所选文件")
            input.use { source ->
                FileOutputStream(temp).use { target ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_FILE_BYTES) {
                            throw MaterialParseException("文件超过 40 MB，请压缩或拆分后再导入")
                        }
                        target.write(buffer, 0, read)
                    }
                }
            }
            return temp
        } catch (e: Throwable) {
            temp.delete()
            throw e
        }
    }

    companion object {
        const val MAX_FILE_BYTES = 40L * 1024 * 1024
        const val MAX_STORED_CHARS = 120_000
        private const val MAX_OCR_PAGES = 8
        private const val MAX_IMAGE_DIMENSION = 2000
        private const val MAX_TEXT_FILE_BYTES = 4L * 1024 * 1024
    }
}
