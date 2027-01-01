package com.chronicproductions.launcher

/**
 * AI companion logic for Chronic Launcher.
 *
 * Design source: docs/companion-starter-pack.md (authoritative),
 * extended Dec 21, 2026 at JP's request: the companion now levels
 * from 1 to 99, with a named evolution every 20 levels and the
 * final form at 99:
 *
 *   Level 1 Spark -> 20 Glow -> 40 Flare -> 60 Nova -> 80 Quasar
 *   -> 99 Zenith (final form)
 *
 * - Skill points (SP): balance SP is spendable, lifetime SP drives level.
 *   Spending never lowers your level.
 * - Every level is earned with lifetime SP (see [spForLevel]); the
 *   cost of the next level grows as you climb, so 99 is a long-term
 *   goal, not a weekend grind.
 * - Evolution changes BOTH how the companion looks AND what it can do
 *   and how it talks. Each evolution is automatic the moment its
 *   level is reached, and pays a one-time SP bonus.
 * - Between evolutions, level perks unlock automatically (better
 *   hints, a higher daily SP cap, bigger bonuses — see [PERKS]) and
 *   cosmetic companion upgrades open up in the unlock shop, gated by
 *   level and bought with balance SP (see [UPGRADES]).
 * - The companion suggests; it never changes anything on its own.
 *   You always confirm before a change is applied.
 *   The one exception is look rotation (see ThemeRotation): JP asked
 *   the companion to change icons and background themes on its own every
 *   few days. Rotation is free and can be turned off in Settings.
 * - Weekly suggestions (see Suggestions) are usage-based, stage-matched
 *   hints through the week: one per day at most, a different kind each
 *   day. Applying one earns SP, same as applying a hint.
 */
object Companion {

    // --- Levels ---
    const val MAX_LEVEL = 99

    /**
     * Lifetime SP needed to reach [level] (1..99).
     *
     * The next level always costs a little more than the last:
     * level 2 costs 30 SP, and each level after that costs 1 SP
     * more than the one before (31, 32, 33, ...). Early levels come
     * fast; the last levels take about a week of normal use each.
     * Level 99 needs 7,693 lifetime SP in total.
     */
    fun spForLevel(level: Int): Int {
        val l = level.coerceIn(1, MAX_LEVEL)
        val steps = l - 1
        return steps * 30 + steps * (steps - 1) / 2
    }

    /** SP needed to go from [level] to the next level, or null at 99. */
    fun spToNextLevel(level: Int): Int? =
        if (level >= MAX_LEVEL) null else spForLevel(level + 1) - spForLevel(level)

    /** Current level (1..99) for a lifetime SP total. */
    fun levelFor(lifetimeSp: Int): Int {
        var level = 1
        while (level < MAX_LEVEL && lifetimeSp >= spForLevel(level + 1)) level++
        return level
    }

    /** SP still needed to reach the next level, or null at level 99. */
    fun spRemainingToNextLevel(lifetimeSp: Int): Int? {
        val level = levelFor(lifetimeSp)
        return if (level >= MAX_LEVEL) null else spForLevel(level + 1) - lifetimeSp
    }

    // --- Earning (SP) ---
    // Base amounts; several grow with level perks (see below).
    const val SP_DAILY_CHECKIN = 5
    const val SP_APPLY_HINT = 15
    const val SP_CUSTOMIZATION = 10
    const val SP_STREAK_BONUS = 25
    const val DAILY_EARN_CAP = 200
    const val STREAK_BONUS_DAYS = 7

    /** Daily check-in SP: +5, rising to +10 at level 65. */
    fun checkInSp(level: Int): Int = if (level >= 65) 10 else SP_DAILY_CHECKIN

    /** SP for applying a hint or suggestion: +15, rising to +20 at level 85. */
    fun applyHintSp(level: Int): Int = if (level >= 85) 20 else SP_APPLY_HINT

    /** SP for a customization change: +10, rising to +15 at level 45. */
    fun customizationSp(level: Int): Int = if (level >= 45) 15 else SP_CUSTOMIZATION

    /** 7-day streak bonus: +25, then +35 at level 35 and +50 at level 70. */
    fun streakBonusSp(level: Int): Int = when {
        level >= 70 -> 50
        level >= 35 -> 35
        else -> SP_STREAK_BONUS
    }

    /**
     * Daily earning cap. Starts at a generous 200 SP (raised Jan 2027:
     * the old 50 cap silently zeroed awards after ~3 folder suggestions,
     * so doing what the companion asked often paid nothing), then rises
     * as the companion grows: 260 at level 25, 325 at 50, 400 at 75,
     * and 500 at 99.
     * Evolution bonuses bypass the cap.
     */
    fun dailyEarnCap(level: Int): Int = when {
        level >= MAX_LEVEL -> 500
        level >= 75 -> 400
        level >= 50 -> 325
        level >= 25 -> 260
        else -> DAILY_EARN_CAP
    }

    /** Hints the companion may share per day: 1, then 2 from Nova (60), 3 at Zenith (99). */
    fun maxHintsPerDay(level: Int): Int = when {
        level >= MAX_LEVEL -> 3
        level >= 60 -> 2
        else -> 1
    }

    /** One-time SP bonus paid when an evolution stage is reached. Bypasses the daily cap. */
    fun evolutionBonus(stageLevel: Int): Int = when (stageLevel) {
        20 -> 100
        40 -> 150
        60 -> 200
        80 -> 300
        MAX_LEVEL -> 500
        else -> 50
    }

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

    /**
     * Named evolutions every 20 levels, final form at 99.
     * minLifetimeSp always matches spForLevel(level).
     */
    val STAGES = listOf(
        EvolutionStage(
            level = 1, minLifetimeSp = spForLevel(1), name = "Spark",
            look = "Tiny glowing orb, small wings, star antenna",
            personality = "Terse",
            hintStyle = "Short one-line hints. Suggests fonts and icons.",
            abilities = listOf("Suggest fonts", "Suggest icons"),
            maxHintsPerDay = 1
        ),
        EvolutionStage(
            level = 20, minLifetimeSp = spForLevel(20), name = "Glow",
            look = "Brighter orb with a halo ring and wings",
            personality = "Helpful",
            hintStyle = "Hints get specific (\"try this font with these icons\"). Remembers your preferences and can preview a change before you apply it.",
            abilities = listOf(
                "Specific font + icon hints", "Remembers preferences",
                "Preview a change before applying"
            ),
            maxHintsPerDay = 1
        ),
        EvolutionStage(
            level = 40, minLifetimeSp = spForLevel(40), name = "Flare",
            look = "Flame hair and flame wings",
            personality = "Playful",
            hintStyle = "Suggests full themes and layouts, explains why, and chains suggestions into sets.",
            abilities = listOf(
                "Theme and layout suggestions", "Explains why",
                "Suggestion sets", "Combo hints"
            ),
            maxHintsPerDay = 1
        ),
        EvolutionStage(
            level = 60, minLifetimeSp = spForLevel(60), name = "Nova",
            look = "Star crown with an orbit ring",
            personality = "Confident",
            hintStyle = "Two hints a day. Recalls past choices and builds sets around how you actually use the phone.",
            abilities = listOf(
                "Two hints a day", "Recalls past choices",
                "Usage-based suggestion sets"
            ),
            maxHintsPerDay = 2
        ),
        EvolutionStage(
            level = 80, minLifetimeSp = spForLevel(80), name = "Quasar",
            look = "Twin jets, twin orbits, bright core",
            personality = "Wise",
            hintStyle = "Previews full combinations, plans the week of suggestions around your habits, and keeps hints short.",
            abilities = listOf(
                "Preview full combinations", "Weekly suggestion plan",
                "Two hints a day"
            ),
            maxHintsPerDay = 2
        ),
        EvolutionStage(
            level = MAX_LEVEL, minLifetimeSp = spForLevel(MAX_LEVEL), name = "Zenith",
            look = "Final form — big wings, crown, halo, gold eyes",
            personality = "Confident",
            hintStyle = "Proactive suggestions and up to three hints a day. The companion at its best.",
            abilities = listOf(
                "Proactive suggestions", "Three hints a day",
                "Highest daily SP cap (500)"
            ),
            maxHintsPerDay = 3
        )
    )

    /** Evolution stage for a lifetime SP total. */
    fun stageFor(lifetimeSp: Int): EvolutionStage =
        STAGES.lastOrNull { lifetimeSp >= it.minLifetimeSp } ?: STAGES.first()

    fun nextStage(lifetimeSp: Int): EvolutionStage? =
        STAGES.firstOrNull { lifetimeSp < it.minLifetimeSp }

    /** SP still needed to reach the next evolution stage, or null at Zenith. */
    fun spToNextStage(lifetimeSp: Int): Int? =
        nextStage(lifetimeSp)?.let { it.minLifetimeSp - lifetimeSp }

    // --- Level perks (automatic, free) ---

    /** A perk that unlocks on its own when its level is reached. */
    data class LevelPerk(
        val level: Int,
        val name: String,
        val description: String
    )

    /**
     * Automatic unlocks between evolutions, so most levels on the
     * way to 99 open something up. The early ones (5/10/15) are the
     * original starter-pack abilities, kept at their old levels.
     */
    val PERKS = listOf(
        LevelPerk(5, "Memory", "Remembers a preference — dock suggestions unlock."),
        LevelPerk(10, "Combos", "Combo hints, theme and layout suggestions unlock."),
        LevelPerk(15, "Sets", "Suggestions chain into font + icon + layout sets."),
        LevelPerk(25, "Steady earner", "Daily SP cap rises from 200 to 260."),
        LevelPerk(35, "Streak keeper", "7-day streak bonus rises from +25 to +35 SP."),
        LevelPerk(45, "Restyler", "Customization changes earn +15 SP instead of +10."),
        LevelPerk(50, "Big earner", "Daily SP cap rises from 260 to 325."),
        LevelPerk(65, "Early riser", "Daily check-in earns +10 SP instead of +5."),
        LevelPerk(70, "Streak master", "7-day streak bonus rises from +35 to +50 SP."),
        LevelPerk(75, "Top earner", "Daily SP cap rises from 325 to 400."),
        LevelPerk(85, "Sharp hints", "Applying a hint or suggestion earns +20 SP instead of +15.")
    )

    fun perksUnlocked(level: Int): List<LevelPerk> = PERKS.filter { it.level <= level }

    fun nextPerk(level: Int): LevelPerk? = PERKS.firstOrNull { it.level > level }

    // --- Companion upgrades (unlock shop, level-gated) ---

    /**
     * A cosmetic companion upgrade in the unlock shop. It opens at
     * its level and is bought with balance SP, like the font/icon/
     * layout/theme packs. Spending never lowers your level.
     */
    data class CompanionUpgrade(
        val id: String,
        val name: String,
        val description: String,
        val requiredLevel: Int,
        val costSp: Int
    )

    val UPGRADES = listOf(
        CompanionUpgrade(
            "upgrade-accent-trail", "Accent Trail",
            "A faint accent trail follows the companion dot.", 10, 100
        ),
        CompanionUpgrade(
            "upgrade-glow-aura", "Glow Aura",
            "A soft aura around Glow's shape.", 20, 150
        ),
        CompanionUpgrade(
            "upgrade-orbit-ring", "Orbit Ring",
            "A thin ring orbits the companion.", 30, 200
        ),
        CompanionUpgrade(
            "upgrade-flare-halo", "Flare Halo",
            "A warm halo for Flare's fuller shape.", 40, 250
        ),
        CompanionUpgrade(
            "upgrade-twin-orbit", "Twin Orbit",
            "A second orbit ring, counter-rotating.", 55, 300
        ),
        CompanionUpgrade(
            "upgrade-nova-core", "Nova Core",
            "A bright core at the center of Nova's silhouette.", 70, 400
        ),
        CompanionUpgrade(
            "upgrade-quasar-beam", "Quasar Beam",
            "Twin beams from Quasar's bright core.", 85, 500
        ),
        CompanionUpgrade(
            "upgrade-zenith-crown", "Zenith Crown",
            "The final crown, only for a level 99 Zenith.", MAX_LEVEL, 750
        )
    )

    fun upgradeFor(id: String): CompanionUpgrade? = UPGRADES.firstOrNull { it.id == id }

    /** The fanciest owned cosmetic upgrade, for the companion panel. */
    fun highestOwnedUpgrade(unlockedItems: Set<String>): CompanionUpgrade? =
        UPGRADES.lastOrNull { it.id in unlockedItems }

    /** Every owned cosmetic upgrade, in shop order. */
    fun ownedUpgrades(unlockedItems: Set<String>): List<CompanionUpgrade> =
        UPGRADES.filter { it.id in unlockedItems }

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
            "Try a mono font for app names — sharp and typewriter-clean on dark.",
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
            "icon-square",
            "Square icons look sharp and technical against a dark background.",
            1, "icon", "Square Icons"
        ),
        Hint(
            "icon-round",
            "Round icons plus a dark wallpaper looks softer. Square icons look sharper.",
            1, "icon", "Round Icons"
        ),
    )

    // Combo hints unlock at level 10 (the Combos perk) and above.
    val COMBO_HINTS = listOf(
        Hint(
            "combo-grid",
            "Try this as a set: condensed font, outline icons, and a 5-column grid.",
            10, "combo", "Condensed Set"
        ),
        Hint(
            "combo-dark",
            "Dark set: condensed font, outline icons, and the Midnight look would tie this screen together.",
            10, "combo", "Dark Set"
        )
    )

    // Master hints unlock as the companion evolves: Flare (40), Nova (60), Quasar (80).
    val MASTER_HINTS = listOf(
        Hint(
            "combo-flare",
            "Flare set: bold sans, round icons, and the Ember look — warm without getting loud.",
            40, "combo", "Flare Set"
        ),
        Hint(
            "combo-nova",
            "Nova set: mono clock, outline icons, 5-column grid, and the Midnight look for late nights.",
            60, "combo", "Nova Set"
        ),
        Hint(
            "combo-quasar",
            "Quasar set: condensed font, square icons, and the Frost look — sharp and cold, in a good way.",
            80, "combo", "Quasar Set"
        )
    )

    /** What applying a combo hint actually changes. */
    data class ComboSet(
        val font: String,
        val icon: String,
        val layout: String?,
        val lookId: String?
    )

    /**
     * The set each combo hint applies — must match its text, so the
     * recorded setup never lies. A null layout keeps the current one.
     */
    fun comboFor(hintId: String): ComboSet = when (hintId) {
        "combo-flare" -> ComboSet("Bold Sans", "Round Icons", null, "ember")
        "combo-nova" -> ComboSet("Mono Clock", "Outline Icons", "5-column grid", "midnight")
        "combo-quasar" -> ComboSet("Condensed", "Square Icons", null, "frost")
        "combo-dark" -> ComboSet("Condensed", "Outline Icons", null, "midnight")
        else -> ComboSet("Condensed", "Outline Icons", "5-column grid", null)
    }

    /** Hints for this level, excluding anything already in use. */
    fun hintsFor(
        level: Int,
        currentFont: String?,
        currentIcon: String?,
        currentLayout: String? = null,
        currentLookId: String? = null
    ): List<Hint> {
        val all = FONT_HINTS + ICON_HINTS +
            (if (level >= 10) COMBO_HINTS else emptyList()) +
            MASTER_HINTS.filter { it.minLevel <= level }
        return all.filter { hint ->
            if (hint.minLevel > level) return@filter false
            if (hint.kind == "combo") {
                // Suppress only when the WHOLE set is applied.
                // Font+icon matching used to hide combos whose
                // layout/look part was never applied.
                val set = comboFor(hint.id)
                set.font != currentFont || set.icon != currentIcon ||
                    (set.layout != null && set.layout != currentLayout) ||
                    (set.lookId != null && set.lookId != currentLookId)
            } else {
                hint.about != currentFont && hint.about != currentIcon
            }
        }
    }
}
