package com.chronicproductions.launcher

/**
 * AI companion logic for Chronic Launcher.
 *
 * Design source: docs/companion-starter-pack.md (authoritative).
 *
 * - Skill points (SP): balance SP is spendable, lifetime SP drives level.
 *   Spending never lowers your level.
 * - Evolution changes BOTH how the companion looks AND what it can do
 *   and how it talks. Each milestone is automatic the moment the
 *   lifetime SP threshold is reached.
 * - The companion suggests; it never changes anything on its own.
 *   You always confirm before a change is applied.
 *   The one exception is look rotation (see ThemeRotation): Justin asked
 *   the companion to change icons and background themes on its own every
 *   few days. Rotation is free and can be turned off in Settings.
 * - Weekly suggestions (see Suggestions) are usage-based, stage-matched
 *   hints through the week: one per day at most, a different kind each
 *   day. Applying one earns +15 SP, same as applying a hint.
 */
object Companion {

    // --- Earning (SP) ---
    const val SP_DAILY_CHECKIN = 5
    const val SP_APPLY_HINT = 15
    const val SP_CUSTOMIZATION = 10
    const val SP_STREAK_BONUS = 25
    const val SP_LEVEL_UP_BONUS = 50
    const val DAILY_EARN_CAP = 50
    const val STREAK_BONUS_DAYS = 7

    // --- Spending (SP) ---
    const val COST_FONT_PACK = 50
    const val COST_ICON_PACK = 50
    const val COST_LAYOUT = 75
    const val COST_THEME = 100

    /** One evolution milestone. Look AND abilities/personality change at each one. */
    data class EvolutionStage(
        val level: Int,
        val minLifetimeSp: Int,
        val name: String,
        val look: String,
        val personality: String,
        val hintStyle: String,
        val abilities: List<String>,
        val maxHintsPerDay: Int
    )

    val STAGES = listOf(
        EvolutionStage(
            level = 1, minLifetimeSp = 0, name = "Spark",
            look = "A small monochrome dot",
            personality = "Terse",
            hintStyle = "Short one-line hints. Suggests fonts and icons.",
            abilities = listOf("Suggest fonts", "Suggest icons"),
            maxHintsPerDay = 1
        ),
        EvolutionStage(
            level = 5, minLifetimeSp = 250, name = "Glow",
            look = "Simple shape with the accent color",
            personality = "Helpful",
            hintStyle = "Hints get specific (\"try this font with these icons\"). Remembers one preference.",
            abilities = listOf("Specific font + icon hints", "Remembers one preference"),
            maxHintsPerDay = 1
        ),
        EvolutionStage(
            level = 10, minLifetimeSp = 600, name = "Flare",
            look = "Fuller shape, subtle animation",
            personality = "Playful",
            hintStyle = "Suggests full themes and layouts, and explains why.",
            abilities = listOf("Theme and layout suggestions", "Explains why", "Combo hints"),
            maxHintsPerDay = 1
        ),
        EvolutionStage(
            level = 15, minLifetimeSp = 1200, name = "Nova",
            look = "Distinct silhouette, more expressive",
            personality = "Confident",
            hintStyle = "Chains suggestions into sets (font + icons + layout together). Recalls past choices.",
            abilities = listOf("Suggestion sets", "Recalls past choices"),
            maxHintsPerDay = 1
        ),
        EvolutionStage(
            level = 20, minLifetimeSp = 2000, name = "Zenith",
            look = "Final form, full personality",
            personality = "Confident",
            hintStyle = "Proactive suggestions, max one per day. Can preview full combinations before you apply them.",
            abilities = listOf("Proactive suggestions", "Preview full combinations"),
            maxHintsPerDay = 1
        )
    )

    /** Level is the milestone level reached by lifetime SP (1, 5, 10, 15 or 20). */
    fun stageFor(lifetimeSp: Int): EvolutionStage =
        STAGES.lastOrNull { lifetimeSp >= it.minLifetimeSp } ?: STAGES.first()

    fun nextStage(lifetimeSp: Int): EvolutionStage? =
        STAGES.firstOrNull { lifetimeSp < it.minLifetimeSp }

    /** SP still needed to reach the next evolution stage, or null at Zenith. */
    fun spToNextStage(lifetimeSp: Int): Int? =
        nextStage(lifetimeSp)?.let { it.minLifetimeSp - lifetimeSp }

    enum class UnlockType { FONT_PACK, ICON_PACK, LAYOUT, THEME }

    fun costOf(type: UnlockType): Int = when (type) {
        UnlockType.FONT_PACK -> COST_FONT_PACK
        UnlockType.ICON_PACK -> COST_ICON_PACK
        UnlockType.LAYOUT -> COST_LAYOUT
        UnlockType.THEME -> COST_THEME
    }

    data class Hint(
        val id: String,
        val text: String,
        val minLevel: Int,
        val kind: String, // "font", "icon" or "combo"
        val about: String? // the item it suggests; never suggest what is already used
    )

    val FONT_HINTS = listOf(
        Hint(
            "font-rounded",
            "Try a rounded sans font — it reads softer on dark backgrounds.",
            1, "font", "Rounded Sans"
        ),
        Hint(
            "font-condensed",
            "Your app names are long — a condensed font fits more text on screen.",
            1, "font", "Condensed"
        ),
        Hint(
            "font-mono",
            "Mono font for the clock plus a clean sans for app names is a sharp combo.",
            1, "font", "Mono Clock"
        ),
        Hint(
            "font-bold",
            "This font is thin — it may be hard to read at small sizes. Try a slightly bolder one.",
            1, "font", "Bold Sans"
        )
    )

    val ICON_HINTS = listOf(
        Hint(
            "icon-outline",
            "Outline icons match a minimal dark home screen better than filled ones.",
            1, "icon", "Outline Icons"
        ),
        Hint(
            "icon-uniform",
            "One icon pack across the whole drawer looks cleaner than mixed sets.",
            1, "icon", "Uniform Icons"
        ),
        Hint(
            "icon-round",
            "Round icons plus a dark wallpaper looks softer. Square icons look sharper.",
            1, "icon", "Round Icons"
        ),
        Hint(
            "icon-matching",
            "Your icons and your font are clashing — try this icon pack with your current font.",
            1, "icon", "Matching Icons"
        )
    )

    // Combo hints unlock at level 10 (Flare) and above.
    val COMBO_HINTS = listOf(
        Hint(
            "combo-grid",
            "Try this as a set: condensed font, outline icons, and a 5-column grid.",
            10, "combo", "Condensed Set"
        ),
        Hint(
            "combo-dark",
            "Dark wallpaper, gray text, and one accent color would tie this screen together.",
            10, "combo", "Dark Set"
        )
    )

    /** Hints for this level, excluding anything already in use. */
    fun hintsFor(level: Int, currentFont: String?, currentIcon: String?): List<Hint> {
        val all = FONT_HINTS + ICON_HINTS + if (level >= 10) COMBO_HINTS else emptyList()
        return all.filter { hint ->
            hint.minLevel <= level &&
                hint.about != currentFont &&
                hint.about != currentIcon
        }
    }
}
