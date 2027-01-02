package com.chronicproductions.launcher

/**
 * Swipeable home pages: page 1 is the companion + folders, page 2 is
 * every app A-Z, and JP can add custom pages after those with pinned
 * apps/folders. This file is only the model + pref encoding (pure
 * logic, no Android), so corrupt saved data falls back to the
 * default two pages instead of breaking the home screen.
 *
 * Custom pages are stored one per line as "id|name|item,item,..."
 * where an item is "app:<package>" or "folder:<folderId>".
 */
object HomePages {

    /** Fixed pages (folders + all apps) plus custom pages. */
    const val MAX_PAGES = 7
    const val MAX_CUSTOM_PAGES = MAX_PAGES - 2

    const val KEY_HOME = "home"
    const val KEY_ALL_APPS = "all-apps"
    const val KEY_LEGACY = "legacy"

    data class CustomPage(
        val id: String,
        val name: String,
        val items: List<String> = emptyList()
    )

    fun appItem(packageName: String): String = "app:$packageName"

    fun folderItem(folderId: String): String = "folder:$folderId"

    /** Page names are stored delimiter-separated; strip delimiters. */
    fun cleanName(name: String): String =
        name.replace(Regex("[|;,=\\r\\n\\t]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(40)
            .trim()

    private fun isValidItem(item: String): Boolean {
        val value = when {
            item.startsWith("app:") -> item.removePrefix("app:")
            item.startsWith("folder:") -> item.removePrefix("folder:")
            else -> return false
        }
        return value.isNotBlank() &&
            value.none { it == '|' || it == ';' || it == ',' || it == '=' || it.isWhitespace() }
    }

    fun encode(pages: List<CustomPage>): String =
        pages.take(MAX_CUSTOM_PAGES).joinToString("\n") { page ->
            val items = page.items.filter { isValidItem(it) }.distinct()
            "${page.id}|${cleanName(page.name).ifEmpty { "Page" }}|" +
                items.joinToString(",")
        }

    /**
     * Decode saved custom pages. Anything malformed (bad id,
     * duplicate id, junk items) is dropped rather than crashing;
     * a totally corrupt value yields no custom pages, i.e. the
     * default folders + all-apps pair.
     */
    fun decode(raw: String?): List<CustomPage> {
        if (raw.isNullOrBlank()) return emptyList()
        val seenIds = mutableSetOf<String>()
        val pages = mutableListOf<CustomPage>()
        for (line in raw.split("\n")) {
            if (pages.size >= MAX_CUSTOM_PAGES) break
            val parts = line.split("|")
            if (parts.size < 2) continue
            val id = parts[0].trim()
            if (!id.matches(Regex("[A-Za-z0-9_-]+"))) continue
            // Reserved fixed-page keys would duplicate a page key:
            // both positions share one cached container and one
            // page renders blank. Generated ids are always page-… .
            if (id == KEY_HOME || id == KEY_ALL_APPS ||
                id == KEY_LEGACY
            ) continue
            if (!seenIds.add(id)) continue
            val name = cleanName(parts[1]).ifEmpty { "Page" }
            val items = if (parts.size >= 3) {
                parts[2].split(",").map { it.trim() }
                    .filter { isValidItem(it) }.distinct()
            } else {
                emptyList()
            }
            pages.add(CustomPage(id, name, items))
        }
        return pages
    }
}
