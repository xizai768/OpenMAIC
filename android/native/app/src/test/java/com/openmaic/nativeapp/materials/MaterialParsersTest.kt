package com.openmaic.nativeapp.materials

import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialParsersTest {
    @Test
    fun detectsSupportedKindsByExtensionAndMime() {
        assertEquals(MaterialKind.PDF, MaterialTypes.detect("讲义.pdf", null))
        assertEquals(MaterialKind.IMAGE, MaterialTypes.detect("IMG_001.JPG", null))
        assertEquals(MaterialKind.WORD, MaterialTypes.detect("笔记.docx", null))
        assertEquals(MaterialKind.SLIDES, MaterialTypes.detect("slides.pptx", null))
        assertEquals(MaterialKind.SPREADSHEET, MaterialTypes.detect("grades.xlsx", null))
        assertEquals(MaterialKind.TEXT, MaterialTypes.detect("readme.md", null))
        assertEquals(MaterialKind.EBOOK, MaterialTypes.detect("book.epub", null))
        assertEquals(MaterialKind.PDF, MaterialTypes.detect("no_extension", "application/pdf"))
        assertEquals(MaterialKind.IMAGE, MaterialTypes.detect("photo", "image/png"))
        assertEquals(MaterialKind.UNKNOWN, MaterialTypes.detect("old.doc", null))
        assertTrue(MaterialTypes.unsupportedReason("old.doc").contains(".docx"))
    }

    @Test
    fun extractsDocxParagraphs() {
        val file = zipFile(
            mapOf(
                "word/document.xml" to
                    "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
                    "<w:body><w:p><w:r><w:t>第一段内容</w:t></w:r></w:p>" +
                    "<w:p><w:r><w:t>第二段</w:t></w:r><w:r><w:t>内容</w:t></w:r></w:p>" +
                    "</w:body></w:document>",
            ),
        )
        try {
            val text = MaterialParsers.extractDocx(file)
            assertTrue(text.contains("第一段内容"))
            assertTrue(text.contains("第二段内容"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun extractsSlidesInNumericOrder() {
        val file = zipFile(
            mapOf(
                "ppt/slides/slide10.xml" to slideXml("第十页"),
                "ppt/slides/slide2.xml" to slideXml("第二页"),
                "ppt/slides/slide1.xml" to slideXml("第一页"),
            ),
        )
        try {
            val text = MaterialParsers.extractPptx(file)
            assertTrue(text.indexOf("第一页") < text.indexOf("第二页"))
            assertTrue(text.indexOf("第二页") < text.indexOf("第十页"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun extractsSpreadsheetCellsAndSharedStrings() {
        val file = zipFile(
            mapOf(
                "xl/sharedStrings.xml" to
                    "<sst><si><t>牛顿</t></si><si><t>第二定律</t></si></sst>",
                "xl/worksheets/sheet1.xml" to
                    "<worksheet><sheetData>" +
                    "<row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c></row>" +
                    "<row r=\"2\"><c r=\"A2\"><v>42</v></c></row>" +
                    "</sheetData></worksheet>",
            ),
        )
        try {
            val text = MaterialParsers.extractXlsx(file)
            assertTrue(text.contains("牛顿 | 第二定律"))
            assertTrue(text.contains("42"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun decodesUtf8AndGbkText() {
        assertEquals("中文内容", MaterialParsers.extractPlain("中文内容".toByteArray(Charsets.UTF_8)))
        val gb = "中文内容".toByteArray(Charset.forName("GB18030"))
        assertEquals("中文内容", MaterialParsers.extractPlain(gb))
    }

    @Test
    fun convertsHtmlToReadableText() {
        val text = MaterialParsers.extractHtml(
            "<html><head><style>.x{color:red}</style></head><body>" +
                "<h1>标题</h1><p>第一段&nbsp;内容 &amp; 更多</p>" +
                "<script>alert(1)</script><p>第二段</p></body></html>",
        )
        assertTrue(text.contains("标题"))
        assertTrue(text.contains("第一段 内容 & 更多"))
        assertTrue(text.contains("第二段"))
        assertFalse(text.contains("alert"))
        assertFalse(text.contains("<p>"))
    }

    @Test
    fun normalizesControlCharacters() {
        assertEquals("第一行\n\n第二行", MaterialParsers.normalizeText("第一行\r\n\r\n\r\n\u0000第二行"))
    }

    private fun slideXml(text: String): String =
        "<p:sld xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" " +
            "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">" +
            "<p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>$text</a:t></a:r></a:p>" +
            "</p:txBody></p:sp></p:spTree></p:cSld></p:sld>"

    private fun zipFile(entries: Map<String, String>): File {
        val file = File.createTempFile("material-test-", ".zip")
        ZipOutputStream(FileOutputStream(file)).use { output ->
            entries.forEach { (name, content) ->
                output.putNextEntry(ZipEntry(name))
                output.write(content.toByteArray(Charsets.UTF_8))
                output.closeEntry()
            }
        }
        return file
    }
}
