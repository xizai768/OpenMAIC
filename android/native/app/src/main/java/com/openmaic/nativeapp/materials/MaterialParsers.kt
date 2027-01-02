package com.openmaic.nativeapp.materials

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

class MaterialParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Offline, dependency-light text extraction for local study materials.
 *
 * All functions here are pure JVM code so the format handling can be covered by
 * regular unit tests. Bitmap OCR and PDFBox rendering live in MaterialExtractor.
 */
object MaterialParsers {
    private const val MAX_XML_BYTES = 16 * 1024 * 1024
    private const val MAX_PARSE_CHARS = 400_000
    private val controlChars = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F\\u200B\\uFEFF]")
    private val horizontalSpace = Regex("[ \\t\\x0B\\f]+")
    private val blankLines = Regex("\\n{3,}")
    private val entity = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")

    fun decodeText(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val utf8 = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            utf8.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            runCatching { String(bytes, Charset.forName("GB18030")) }
                .getOrElse { String(bytes, Charsets.UTF_8) }
        }
    }

    fun normalizeText(raw: String): String =
        raw.replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(controlChars, "")
            .replace(horizontalSpace, " ")
            .replace(blankLines, "\n\n")
            .trim()

    fun extractPlain(bytes: ByteArray): String = normalizeText(decodeText(bytes))

    fun extractHtml(html: String): String = normalizeText(htmlToText(html))

    fun htmlToText(html: String): String {
        val withoutHidden = Regex("(?is)<(script|style|head|noscript)[^>]*>.*?</\\1\\s*>")
            .replace(html, " ")
        val withBreaks = withoutHidden
            .replace(Regex("(?is)<br\\s*/?>"), "\n")
            .replace(
                Regex("(?is)</(p|div|li|tr|h[1-6]|section|article|blockquote|pre|title)\\s*>"),
                "\n",
            )
            .replace(Regex("(?s)<[^>]+>"), " ")
        return decodeEntities(withBreaks)
    }

    fun extractDocx(file: File): String {
        val xml = readZipEntry(file, "word/document.xml") {
            MaterialParseException("不是有效的 Word(.docx) 文档")
        }
        val document = parseXml(xml)
        val out = CappedText()
        val paragraphs = document.getElementsByTagName("w:p")
        if (paragraphs.length > 0) {
            for (i in 0 until paragraphs.length) {
                val line = textOf(paragraphs.item(i), "w:t")
                out.append(line)
                if (out.isFull) break
            }
        } else {
            out.append(textOf(document, "w:t"))
        }
        return out.toString()
    }

    fun extractPptx(file: File): String {
        val slides = ZipFile(file).use { zip ->
            zip.entries().asSequence()
                .mapNotNull { entry ->
                    val match = Regex("ppt/slides/slide(\\d+)\\.xml").matchEntire(entry.name)
                    match?.let { it.groupValues[1].toIntOrNull() to entry.name }
                }
                .sortedBy { it.first ?: Int.MAX_VALUE }
                .toList()
                .map { (number, name) ->
                    val bytes = readZipEntry(zip, name, MAX_XML_BYTES) {
                        MaterialParseException("无法读取 PowerPoint(.pptx) 文档")
                    }
                    number to String(bytes, Charsets.UTF_8)
                }
        }
        if (slides.isEmpty()) throw MaterialParseException("不是有效的 PowerPoint(.pptx) 文档")
        val out = CappedText()
        slides.forEachIndexed { index, (number, xml) ->
            val document = parseXml(xml)
            val slideText = paragraphsText(document, "a:p", "a:t")
            if (slideText.isNotBlank()) {
                out.append("第 ${number ?: index + 1} 页")
                out.append(slideText)
            }
        }
        return out.toString()
    }

    fun extractXlsx(file: File): String {
        ZipFile(file).use { zip ->
            val sharedStrings = runCatching {
                val bytes = readZipEntry(zip, "xl/sharedStrings.xml", MAX_XML_BYTES) {
                    MaterialParseException("无法读取 Excel(.xlsx) 文档")
                }
                val document = parseXml(String(bytes, Charsets.UTF_8))
                val items = document.getElementsByTagName("si")
                (0 until items.length).map { index -> textOf(items.item(index), "t") }
            }.getOrDefault(emptyList())
            val sheets = zip.entries().asSequence()
                .mapNotNull { entry ->
                    val match = Regex("xl/worksheets/sheet(\\d+)\\.xml").matchEntire(entry.name)
                    match?.let { it.groupValues[1].toIntOrNull() to entry.name }
                }
                .sortedBy { it.first ?: Int.MAX_VALUE }
                .toList()
            if (sheets.isEmpty()) throw MaterialParseException("不是有效的 Excel(.xlsx) 文档")
            val out = CappedText()
            for (sheetIndex in sheets.indices) {
                val (number, name) = sheets[sheetIndex]
                val bytes = readZipEntry(zip, name, MAX_XML_BYTES) {
                    MaterialParseException("无法读取 Excel(.xlsx) 文档")
                }
                val document = parseXml(String(bytes, Charsets.UTF_8))
                out.append("工作表 ${number ?: sheetIndex + 1}")
                val rows = document.getElementsByTagName("row")
                for (rowIndex in 0 until rows.length) {
                    if (out.isFull) break
                    val row = rows.item(rowIndex) as? Element ?: continue
                    val cells = row.getElementsByTagName("c")
                    val values = ArrayList<String>(cells.length)
                    for (cellIndex in 0 until cells.length) {
                        val cell = cells.item(cellIndex) as? Element ?: continue
                        val type = cell.getAttribute("t")
                        val value = when {
                            type == "s" -> cell.getElementsByTagName("v").item(0)?.textContent
                                ?.trim()?.toIntOrNull()?.let { sharedStrings.getOrNull(it) }
                            type == "inlineStr" -> textOf(cell, "t")
                            else -> cell.getElementsByTagName("v").item(0)?.textContent
                        }
                        if (!value.isNullOrBlank()) values.add(value)
                    }
                    if (values.isNotEmpty()) out.append(values.joinToString(" | "))
                }
                if (out.isFull) break
            }
            return out.toString()
        }
    }

    fun extractEpub(file: File): String {
        val entries = ZipFile(file).use { zip ->
            zip.entries().asSequence()
                .filter { entry ->
                    val ext = MaterialTypes.extensionOf(entry.name)
                    (ext == "xhtml" || ext == "html" || ext == "htm") &&
                        !entry.name.startsWith("META-INF/", ignoreCase = true)
                }
                .sortedBy { it.name }
                .map { entry ->
                    val bytes = readZipEntry(zip, entry.name, MAX_XML_BYTES) {
                        MaterialParseException("无法读取 EPUB 电子书")
                    }
                    decodeText(bytes)
                }
                .toList()
        }
        if (entries.isEmpty()) throw MaterialParseException("不是有效的 EPUB 电子书")
        val out = CappedText()
        entries.forEach { html ->
            out.append(htmlToText(html))
            if (out.isFull) return@forEach
        }
        return out.toString()
    }

    private fun readZipEntry(file: File, name: String, onMissing: () -> MaterialParseException): String =
        ZipFile(file).use { zip ->
            val entry = zip.getEntry(name) ?: throw onMissing()
            String(readZipEntry(zip, name, MAX_XML_BYTES) { onMissing() }, Charsets.UTF_8)
        }

    private fun readZipEntry(
        zip: ZipFile,
        name: String,
        limit: Int,
        onMissing: () -> MaterialParseException,
    ): ByteArray {
        val entry = zip.getEntry(name) ?: throw onMissing()
        if (entry.size > limit) throw MaterialParseException("文件内的文本内容过大，无法导入")
        zip.getInputStream(entry).use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > limit) throw MaterialParseException("文件内的文本内容过大，无法导入")
                output.write(buffer, 0, read)
            }
            return output.toByteArray()
        }
    }

    private fun parseXml(xml: String): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { factory.isExpandEntityReferences = false }
        return try {
            factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        } catch (e: Exception) {
            throw MaterialParseException("文档内容无法解析，文件可能已损坏", e)
        }
    }

    private fun textOf(node: org.w3c.dom.Node, tag: String): String {
        if (node.nodeType == org.w3c.dom.Node.ELEMENT_NODE && node.nodeName == tag) {
            return node.textContent
        }
        val nodes = node.getChildNodes()
        val builder = StringBuilder()
        for (i in 0 until nodes.length) {
            val child = nodes.item(i)
            if (child.nodeType == org.w3c.dom.Node.ELEMENT_NODE) {
                builder.append(textOf(child, tag))
            }
        }
        return builder.toString()
    }

    private fun paragraphsText(document: Document, paragraphTag: String, textTag: String): String {
        val paragraphs = document.getElementsByTagName(paragraphTag)
        val out = CappedText()
        if (paragraphs.length > 0) {
            for (i in 0 until paragraphs.length) {
                out.append(textOf(paragraphs.item(i), textTag))
                if (out.isFull) break
            }
        } else {
            out.append(textOf(document, textTag))
        }
        return out.toString()
    }

    private fun decodeEntities(text: String): String = entity.replace(text) { match ->
        val value = match.groupValues[1]
        when {
            value.startsWith("#x", ignoreCase = true) ->
                codePoint(value.substring(2).toIntOrNull(16)) ?: match.value
            value.startsWith("#") ->
                codePoint(value.substring(1).toIntOrNull()) ?: match.value
            else -> when (value.lowercase()) {
                "nbsp" -> " "
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "mdash" -> "—"
                "ndash" -> "–"
                "hellip" -> "…"
                "ldquo" -> "“"
                "rdquo" -> "”"
                "lsquo" -> "‘"
                "rsquo" -> "’"
                else -> match.value
            }
        }
    }

    private fun codePoint(value: Int?): String? {
        if (value == null || !Character.isValidCodePoint(value)) return null
        return String(Character.toChars(value))
    }

    private class CappedText(private val limit: Int = MAX_PARSE_CHARS) {
        private val builder = StringBuilder()
        val isFull: Boolean get() = builder.length >= limit

        fun append(value: String) {
            if (isFull || value.isBlank()) return
            if (builder.isNotEmpty()) builder.append('\n')
            val room = limit - builder.length
            if (room > 0) builder.append(value.trim().take(room))
        }

        override fun toString(): String = normalizeText(builder.toString())
    }
}
