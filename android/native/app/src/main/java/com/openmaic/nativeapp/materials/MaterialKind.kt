package com.openmaic.nativeapp.materials

enum class MaterialKind(val label: String) {
    PDF("PDF"),
    IMAGE("图片"),
    WORD("Word 文档"),
    SLIDES("演示文稿"),
    SPREADSHEET("表格"),
    TEXT("文本"),
    EBOOK("电子书"),
    UNKNOWN("不支持的格式"),
}

object MaterialTypes {
    private val legacyExtensions = setOf("doc", "ppt", "xls", "rtf", "odt", "ods", "odp", "wps", "pages", "numbers", "key")

    fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").trim().lowercase()

    fun detect(name: String, mime: String?): MaterialKind {
        val ext = extensionOf(name)
        val byExtension = when (ext) {
            "pdf" -> MaterialKind.PDF
            "jpg", "jpeg", "png", "webp", "bmp", "heif", "heic", "gif" -> MaterialKind.IMAGE
            "docx" -> MaterialKind.WORD
            "pptx" -> MaterialKind.SLIDES
            "xlsx" -> MaterialKind.SPREADSHEET
            "txt", "md", "markdown", "csv", "json", "xml", "html", "htm", "log" -> MaterialKind.TEXT
            "epub" -> MaterialKind.EBOOK
            else -> null
        }
        if (byExtension != null) return byExtension
        if (ext in legacyExtensions) return MaterialKind.UNKNOWN
        return when {
            mime.isNullOrBlank() -> MaterialKind.UNKNOWN
            mime.startsWith("image/", ignoreCase = true) -> MaterialKind.IMAGE
            mime.equals("application/pdf", ignoreCase = true) -> MaterialKind.PDF
            mime.startsWith("text/", ignoreCase = true) -> MaterialKind.TEXT
            mime.equals(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                ignoreCase = true,
            ) -> MaterialKind.WORD
            mime.equals(
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                ignoreCase = true,
            ) -> MaterialKind.SLIDES
            mime.equals(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                ignoreCase = true,
            ) -> MaterialKind.SPREADSHEET
            mime.equals("application/epub+zip", ignoreCase = true) -> MaterialKind.EBOOK
            else -> MaterialKind.UNKNOWN
        }
    }

    fun unsupportedReason(name: String): String =
        when (extensionOf(name)) {
            "doc" -> "暂不支持旧版 .doc，请另存为 .docx 或 PDF 后再导入"
            "ppt" -> "暂不支持旧版 .ppt，请另存为 .pptx 或 PDF 后再导入"
            "xls" -> "暂不支持旧版 .xls，请另存为 .xlsx 或 PDF 后再导入"
            "rtf" -> "暂不支持 RTF，请另存为 PDF 或 DOCX 后再导入"
            else -> "不支持的文件类型，请导入 PDF、图片、Word(.docx)、PowerPoint(.pptx)、Excel(.xlsx)、TXT/Markdown 或 EPUB"
        }

    fun supportedHint(): String =
        "支持 PDF、图片（JPG/PNG/WebP）、Word(.docx)、PowerPoint(.pptx)、Excel(.xlsx)、" +
            "TXT/Markdown/CSV/HTML 和 EPUB，单个文件不超过 40 MB。"
}
