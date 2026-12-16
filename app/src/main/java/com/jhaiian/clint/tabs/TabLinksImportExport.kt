package com.jhaiian.clint.tabs

import android.net.Uri

/**
 * Fork：分頁連結清單匯入／匯出。
 *
 * 匯出格式（依使用者附件範例）：
 * ```
 * （群組名稱）
 *
 * 分頁標題
 * 分頁連結
 *
 * 另一分頁標題
 * 另一分頁連結
 *
 * （另一群組名稱）
 *
 *
 * 無群組分頁標題
 * 無群組分頁連結
 * ```
 * - 群組標題行以全形括號包覆，後空一行；群組不足 2 筆或未命名仍照段輸出。
 * - 每筆先標題（空標題只寫網址行）再網址，筆間空一行。
 * - 無群組分頁放最後一段，不寫群組名。
 *
 * 匯入同時接受：
 *  - 上述群組格式（還原群組與標題）
 *  - 純文字一行一條網址（標題行自動跳過，`urls.txt` 式「標題一行、網址一行」亦可）
 *  - 書籤 HTML（Netscape bookmark file）：取 `<A HREF="...">` 的網址
 *
 * 解析結果以 [ImportedTabSection] 分段回傳：groupName=null 表示無群組段。
 */
internal object TabLinksImportExport {

    data class ImportedTab(
        val title: String = "",
        val url: String
    )

    data class ImportedTabSection(
        val groupName: String?,
        val tabs: List<ImportedTab>
    )

    private val bookmarkHrefRegex = Regex("<A\\s+HREF=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val groupHeaderRegex = Regex("^（(.*)）$")

    /**
     * @param tabs 已排序的分頁（依 position）
     * @param groups 群組清單（依 position）；群組名為空時沿用空字串包覆輸出
     */
    fun formatExport(tabs: List<SavedTab>, groups: List<TabGroup>): String {
        val groupNameById = groups.associate { it.id to it.name }
        val byGroup = tabs.filter { it.groupId != null }.groupBy { it.groupId }
        val ungrouped = tabs.filter { it.groupId == null }

        val sections = mutableListOf<String>()

        // 有群組的分頁：依群組在分頁列出現的順序分段
        val orderedGroupIds = tabs.mapNotNull { it.groupId }.distinct()
        for (groupId in orderedGroupIds) {
            val memberTabs = byGroup[groupId].orEmpty()
            if (memberTabs.isEmpty()) continue
            val header = "（${groupNameById[groupId].orEmpty()}）"
            val body = memberTabs.joinToString("\n\n") { tab ->
                if (tab.title.isBlank()) tab.url else "${tab.title}\n${tab.url}"
            }
            sections += "$header\n\n$body"
        }

        if (ungrouped.isNotEmpty()) {
            val body = ungrouped.joinToString("\n\n") { tab ->
                if (tab.title.isBlank()) tab.url else "${tab.title}\n${tab.url}"
            }
            sections += body
        }

        return if (sections.isEmpty()) "" else sections.joinToString("\n\n") + "\n"
    }

    fun parseImport(text: String): List<ImportedTabSection> {
        val lines = text.lineSequence().map { it.trim() }.toList()

        // 先試群組格式：任一行是「（群組名）」即視為新格式。
        // 範例裡無群組段落跟在最後一個群組標題後、以兩個空行分隔，
        // 故以「連續兩個空行」判定群組結束、後續分頁歸無群組段。
        val hasGroupHeader = lines.any { groupHeaderRegex.matches(it) }
        if (hasGroupHeader) {
            val sections = mutableListOf<ImportedTabSection>()
            var currentGroup: String? = null
            var currentTabs = mutableListOf<ImportedTab>()
            var pendingTitle: String? = null
            var blankRun = 0

            fun flushSection() {
                if (currentTabs.isNotEmpty()) {
                    sections += ImportedTabSection(currentGroup, currentTabs.toList())
                }
                currentTabs = mutableListOf()
            }

            for (line in lines) {
                if (line.isEmpty()) {
                    blankRun++
                    if (blankRun >= 2) {
                        flushSection()
                        currentGroup = null
                        pendingTitle = null
                    }
                    continue
                }
                blankRun = 0
                val headerMatch = groupHeaderRegex.matchEntire(line)
                if (headerMatch != null) {
                    flushSection()
                    currentGroup = headerMatch.groupValues[1]
                    pendingTitle = null
                    continue
                }
                if (isHttpUrl(line)) {
                    currentTabs += ImportedTab(title = pendingTitle.orEmpty(), url = line)
                    pendingTitle = null
                } else {
                    // 標題行：暫存等下一行網址（連續標題只保留最後一行，避免堆積）
                    pendingTitle = line
                }
            }
            flushSection()
            return sections.filter { it.tabs.isNotEmpty() }
        }

        // 純文字一行一條（舊格式相容）
        val urls = lines.filter { isHttpUrl(it) }
        if (urls.isNotEmpty()) {
            return listOf(
                ImportedTabSection(
                    groupName = null,
                    tabs = urls.map { ImportedTab(url = it) }.distinctBy { it.url }
                )
            )
        }

        // 書籤 HTML
        val hrefs = bookmarkHrefRegex.findAll(text)
            .map { it.groupValues[1].trim() }
            .filter { isHttpUrl(it) }
            .toList()
            .distinct()
        return if (hrefs.isEmpty()) emptyList() else listOf(
            ImportedTabSection(
                groupName = null,
                tabs = hrefs.map { ImportedTab(url = it) }
            )
        )
    }

    /** Fork：匯入分段以 JSON 經 Intent 從設定傳給 MainActivity。 */
    fun encodeSections(sections: List<ImportedTabSection>): String {
        val root = org.json.JSONArray()
        sections.forEach { section ->
            val obj = org.json.JSONObject()
            obj.put("group", section.groupName ?: org.json.JSONObject.NULL)
            val tabs = org.json.JSONArray()
            section.tabs.forEach { tab ->
                val item = org.json.JSONObject()
                item.put("title", tab.title)
                item.put("url", tab.url)
                tabs.put(item)
            }
            obj.put("tabs", tabs)
            root.put(obj)
        }
        return root.toString()
    }

    fun decodeSections(raw: String?): List<ImportedTabSection> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val root = org.json.JSONArray(raw)
            List(root.length()) { i ->
                val obj = root.getJSONObject(i)
                val groupName = if (obj.isNull("group")) null else obj.optString("group")
                val tabsArray = obj.optJSONArray("tabs") ?: org.json.JSONArray()
                val tabs = List(tabsArray.length()) { j ->
                    val item = tabsArray.getJSONObject(j)
                    ImportedTab(
                        title = item.optString("title"),
                        url = item.optString("url")
                    )
                }.filter { it.url.isNotBlank() }
                ImportedTabSection(groupName = groupName, tabs = tabs)
            }.filter { it.tabs.isNotEmpty() }
        }.getOrDefault(emptyList())
    }

    private fun isHttpUrl(line: String): Boolean {
        if (!line.startsWith("http://", ignoreCase = true) && !line.startsWith("https://", ignoreCase = true)) {
            return false
        }
        return runCatching { Uri.parse(line) }.getOrNull()
            ?.let { it.scheme == "http" || it.scheme == "https" } == true
    }
}
