package com.jhaiian.clint.tabs

import android.net.Uri

/**
 * Fork：分頁連結清單匯入／匯出。
 *
 * 匯出格式：一行一條網址，純文字（.txt）。匯入同時接受：
 *  - 純文字：逐行取 `http://` / `https://` 開頭的內容（標題行會自動跳過，
 *    所以本專案使用者的 `urls.txt` 這種「標題一行、網址一行」格式可直接用）
 *  - 書籤 HTML（Netscape bookmark file）：取 `<A HREF="...">` 的網址
 */
internal object TabLinksImportExport {

    private val bookmarkHrefRegex = Regex("<A\\s+HREF=\"([^\"]+)\"", RegexOption.IGNORE_CASE)

    fun formatExport(urls: List<String>): String =
        urls.filter { it.isNotBlank() }
            .joinToString("\n")
            .let { if (it.isEmpty()) it else "$it\n" }

    fun parseImport(text: String): List<String> {
        val fromText = text.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .mapNotNull { url ->
                runCatching { Uri.parse(url) }.getOrNull()
                    ?.takeIf { it.scheme == "http" || it.scheme == "https" }
                    ?.let { url }
            }
            .toList()
        if (fromText.isNotEmpty()) return fromText.distinct()

        return bookmarkHrefRegex.findAll(text)
            .map { it.groupValues[1].trim() }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .toList()
            .distinct()
    }
}
