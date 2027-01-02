package com.chronicproductions.launcher

/**
 * Android app widgets placed on home pages. Pure model + pref
 * encoding (no Android), so corrupt saved data drops bad rows
 * instead of breaking the home screen.
 *
 * Placements are stored one per line as
 * "pageKey|appWidgetId|providerFlattened|widthCells|heightCells"
 * where providerFlattened is ComponentName.flattenToString()
 * ("pkg/class"). The appWidgetId is allocated by AppWidgetHost
 * and stays valid across app updates (same signing key), so a
 * placement restores by re-creating its AppWidgetHostView.
 */
object HomeWidgets {

    /** Widgets per page cap, so the grid below stays usable. */
    const val MAX_PER_PAGE = 4

    /** Total widget height (cells) per page cap, same reason. */
    const val MAX_HEIGHT_CELLS_PER_PAGE = 6

    const val MIN_CELLS = 1
    const val MAX_CELLS = 4

    data class Placement(
        val pageKey: String,
        val appWidgetId: Int,
        val provider: String,
        val widthCells: Int,
        val heightCells: Int
    )

    fun cleanCells(cells: Int): Int = cells.coerceIn(MIN_CELLS, MAX_CELLS)

    private fun isValidPageKey(key: String): Boolean =
        key.matches(Regex("[A-Za-z0-9_-]+"))

    private fun isValidProvider(provider: String): Boolean {
        val slash = provider.indexOf('/')
        if (slash <= 0 || slash == provider.lastIndex) return false
        return provider.none {
            it == '|' || it == ';' || it == ',' || it == '=' || it.isWhitespace()
        }
    }

    fun encode(placements: List<Placement>): String =
        placements
            .filter {
                isValidPageKey(it.pageKey) && it.appWidgetId > 0 &&
                    isValidProvider(it.provider)
            }
            .distinctBy { it.appWidgetId }
            .joinToString("\n") { p ->
                "${p.pageKey}|${p.appWidgetId}|${p.provider}|" +
                    "${cleanCells(p.widthCells)}|${cleanCells(p.heightCells)}"
            }

    /**
     * Decode saved placements. Malformed rows, duplicate widget
     * ids, and over-cap pages are dropped, never crash.
     */
    fun decode(raw: String?): List<Placement> {
        if (raw.isNullOrBlank()) return emptyList()
        val seenIds = mutableSetOf<Int>()
        val perPage = mutableMapOf<String, Int>()
        val heightPerPage = mutableMapOf<String, Int>()
        val placements = mutableListOf<Placement>()
        for (line in raw.split("\n")) {
            val parts = line.split("|")
            if (parts.size != 5) continue
            val pageKey = parts[0].trim()
            val id = parts[1].trim().toIntOrNull() ?: continue
            val provider = parts[2].trim()
            val width = parts[3].trim().toIntOrNull() ?: continue
            val height = parts[4].trim().toIntOrNull() ?: continue
            if (!isValidPageKey(pageKey) || id <= 0) continue
            if (!isValidProvider(provider)) continue
            if (!seenIds.add(id)) continue
            val cleanHeight = cleanCells(height)
            if ((perPage[pageKey] ?: 0) >= MAX_PER_PAGE) continue
            if ((heightPerPage[pageKey] ?: 0) + cleanHeight >
                MAX_HEIGHT_CELLS_PER_PAGE
            ) {
                continue
            }
            perPage[pageKey] = (perPage[pageKey] ?: 0) + 1
            heightPerPage[pageKey] =
                (heightPerPage[pageKey] ?: 0) + cleanHeight
            placements.add(
                Placement(pageKey, id, provider, cleanCells(width), cleanHeight)
            )
        }
        return placements
    }

    /**
     * True if [candidate] fits on its page alongside [existing].
     * The home/legacy pages also carry the companion panel
     * (~239dp) above the grid, so their height cap is lower:
     * 6 cells of widgets there squeezed the folders grid to
     * ~0dp and clipped the bottom widget. decode() keeps the
     * 6-cell cap so existing over-cap placements are not
     * dropped/leaked; they just cannot grow until shrunk.
     */
    fun fits(existing: List<Placement>, candidate: Placement): Boolean {
        val onPage = existing.filter {
            it.pageKey == candidate.pageKey &&
                it.appWidgetId != candidate.appWidgetId
        }
        if (onPage.size >= MAX_PER_PAGE) return false
        val cap = if (candidate.pageKey == HomePages.KEY_HOME ||
            candidate.pageKey == HomePages.KEY_LEGACY
        ) {
            3
        } else {
            MAX_HEIGHT_CELLS_PER_PAGE
        }
        return onPage.sumOf { it.heightCells } + candidate.heightCells <= cap
    }

    /** Standard launcher cell size: 70dp per cell minus 30dp. */
    fun cellsToDp(cells: Int): Int = 70 * cleanCells(cells) - 30

    /** Cells needed for a provider minimum size in dp. */
    fun dpToCells(dp: Int): Int {
        if (dp <= 0) return MIN_CELLS
        var cells = MIN_CELLS
        while (cells < MAX_CELLS && cellsToDp(cells) < dp) cells++
        return cells
    }
}
