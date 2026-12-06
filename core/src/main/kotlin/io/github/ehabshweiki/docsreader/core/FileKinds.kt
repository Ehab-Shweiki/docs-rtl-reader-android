package io.github.ehabshweiki.docsreader.core

enum class FileKind { MARKDOWN, CODE, IMAGE, BINARY }

object FileKinds {
    private val markdown = setOf("md", "markdown", "mdown", "mkd", "mkdn", "mdx")
    private val images = mapOf(
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "svg" to "image/svg+xml",
        "bmp" to "image/bmp",
        "ico" to "image/x-icon",
        "avif" to "image/avif",
    )

    fun extension(path: String): String = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()

    fun isMarkdown(path: String) = extension(path) in markdown

    fun kind(path: String, isBinary: () -> Boolean): FileKind {
        val ext = extension(path)
        return when {
            ext in markdown -> FileKind.MARKDOWN
            ext in images -> FileKind.IMAGE
            isBinary() -> FileKind.BINARY
            else -> FileKind.CODE
        }
    }

    /** نوع المحتوى عند تقديم ملف للـ WebView. النصوص تُقدَّم نصاً عادياً بترميز UTF-8. */
    fun mimeType(path: String): String = images[extension(path)] ?: "text/plain"
}
