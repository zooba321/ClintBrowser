package com.jhaiian.clint.tabs

import android.net.Uri

/**
 * Fork：分頁連結清單匯入／匯出。
 *
 * 匯出格式（依 App 分頁檢視順序）：
 * ```
 * 群組名稱
 *
 * 分頁標題
 * 分頁連結
 *
 * 另一分頁標題
 * 另一分頁連結
 *
 *
 * 另一個群組名稱
 *
 * 分頁標題
 * 分頁連結
 *
 *
 * 無群組分頁標題
 * 無群組分頁連結
 * ```
 * - 順序照分頁檢視順序（position），群組段依分頁出現位置分段，不重排。
 * - 群組名稱直接一行、不加括號；群組名後空一行，同一群組內分頁之間空一行。
 * - 區塊之間（群組↔群組、群組↔無群組分頁）空兩行。
 * - 每筆先標題（空標題只寫網址行）再網址。
 *
 * 匯入同時接受：
 *  - 上述群組格式（還原群組與標題；區塊開頭非空的一行視為群組名）
 *  - 純文字一行一條網址（標題行自動跳過，`urls.txt` 式「標題一行、網址一行」亦可）
 *  - 書籤 HTML（Netscape bookmark file）：取 `<A HREF="...">` 的網址
 *  - 舊格式全形括號群組標題行 `（群組名）` 亦認得（相容 zhTW.3 匯出）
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
    private val legacyGroupHeaderRegex = Regex("^（(.*)）$")

    // 無群組區塊開頭的程式標記：匯入時靠它分辨「群組名」與「無群組分頁標題」，
    // 檔案長相不變（人在記事本看不到也不影響閱讀）。見 formatExport / parseGrouped。
    private const val UNGROUPED_MARKER = "@@CLINT_UNGROUPED@@"

    /**
     * @param tabs 已依分頁檢視順序（position）排序的分頁
     * @param groups 群組清單；群組名為空時該段不寫標題行
     */
    fun formatExport(tabs: List<SavedTab>, groups: List<TabGroup>): String {
        val groupNameById = groups.associate { it.id to it.name }

        // 依分頁順序切段：同群組連續、或同為無群組連續才併同一段
        data class ExportSection(val groupId: String?, val members: List<SavedTab>)

        val sections = mutableListOf<ExportSection>()
        for (tab in tabs) {
            val last = sections.lastOrNull()
            if (last != null && last.groupId == tab.groupId) {
                last.members.toMutableList().let { members ->
                    members += tab
                    sections[sections.lastIndex] = last.copy(members = members)
                }
            } else {
                sections += ExportSection(tab.groupId, listOf(tab))
            }
        }

        val rendered = sections.mapNotNull { section ->
            val body = section.members.joinToString("\n\n") { tab ->
                if (tab.title.isBlank()) tab.url else "${tab.title}\n${tab.url}"
            }
            if (section.groupId == null) {
                // 無群組區塊：開頭加程式標記，匯入才分得出與群組名
                "$UNGROUPED_MARKER\n\n$body"
            } else {
                val name = groupNameById[section.groupId].orEmpty()
                if (name.isBlank()) "$UNGROUPED_MARKER\n\n$body" else "$name\n\n$body"
            }
        }

        return if (rendered.isEmpty()) "" else rendered.joinToString(blockSeparator()) + "\n"
    }

    private fun blockSeparator(): String = "\n\n\n"

    fun parseImport(text: String): List<ImportedTabSection> {
        val lines = text.lineSequence().map { it.trim() }.toList()

        // 新格式判定：存在無群組標記、兩空行分段、或舊格式全形括號群組行
        val hasDoubleBlank = lines.zipWithNext().any { (a, b) -> a.isEmpty() && b.isEmpty() }
        val hasLegacyHeader = lines.any { legacyGroupHeaderRegex.matches(it) }
        val hasUngroupedMarker = lines.any { it == UNGROUPED_MARKER }
        if (hasUngroupedMarker || hasDoubleBlank || hasLegacyHeader) {
            return parseGrouped(lines)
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

    /**
     * 區塊切分規則：
     * - 連續兩個空行 = 區塊結束（新格式）
     * - 全形括號行 = 舊格式群組標題（相容）
     * - [UNGROUPED_MARKER] 行 = 無群組區塊開頭（匯入據此分段）
     * - 區塊開頭的第一個非空行若不是網址，視為該區塊的群組名；
     *   其餘非空行視為分頁標題，緊跟的網址行與之配對
     */
    private fun parseGrouped(lines: List<String>): List<ImportedTabSection> {
        val sections = mutableListOf<ImportedTabSection>()

        var currentGroup: String? = null
        var currentTabs = mutableListOf<ImportedTab>()
        var pendingTitle: String? = null
        var blankRun = 0
        var atBlockStart = true

        fun flushSection() {
            if (currentTabs.isNotEmpty()) {
                sections += ImportedTabSection(currentGroup, currentTabs.toList())
            }
            currentTabs = mutableListOf()
            currentGroup = null
            pendingTitle = null
        }

        for (line in lines) {
            if (line.isEmpty()) {
                blankRun++
                if (blankRun >= 2) {
                    flushSection()
                    atBlockStart = true
                }
                continue
            }
            blankRun = 0

            // 無群組區塊標記（新格式，區分群組名與分頁標題）
            if (line == UNGROUPED_MARKER) {
                flushSection()
                currentGroup = null
                atBlockStart = false
                continue
            }

            // 舊格式全形括號群組行（相容 zhTW.3 匯出）
            val legacyMatch = legacyGroupHeaderRegex.matchEntire(line)
            if (legacyMatch != null) {
                flushSection()
                currentGroup = legacyMatch.groupValues[1]
                atBlockStart = false
                continue
            }

            if (isHttpUrl(line)) {
                currentTabs += ImportedTab(title = pendingTitle.orEmpty(), url = line)
                pendingTitle = null
                atBlockStart = false
                continue
            }

            if (atBlockStart) {
                // 新區塊開頭的非空行 = 群組名（直接一行、不加括號）
                currentGroup = line
                atBlockStart = false
            } else {
                // 分頁標題行：暫存等下一行網址（連續標題只保留最後一行，避免堆積）
                pendingTitle = line
            }
        }
        flushSection()
        return sections.filter { it.tabs.isNotEmpty() }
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
