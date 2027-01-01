package com.chronicproductions.launcher

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Weekly suggestion system: the AI companion gives little subtle
 * suggestions through the week, based on how the phone is actually
 * used, and matched to the companion's current evolution stage.
 *
 * - Usage is tracked locally only (CompanionStore): which apps are
 *   opened, when, and which suggestions were applied. No account,
 *   no cloud sync.
 * - One suggestion per day at most, and only on the days the frequency
 *   setting allows (a few times a week by default). A different kind
 *   each day of the week, so the companion feels like it is keeping up
 *   with how the phone is used — not nagging.
 * - Suggestions are suggestions only: the user confirms before one is
 *   applied. The look rotation is the one automatic exception, and this
 *   system does not change that.
 * - Applying a suggestion earns SP, same as applying a hint
 *   (see docs/companion-starter-pack.md).
 *
 * Stage-matched style: levels run 1..99 with a named evolution
 * every 20 levels (Spark 1, Glow 20, Flare 40, Nova 60, Quasar 80,
 * Zenith 99). Abilities unlock as level perks between evolutions:
 * - Spark (1): short one-line hints, fonts and icons.
 * - Level 5 (Memory perk): specific, remembers one preference
 *   (e.g. your morning app), so dock suggestions unlock.
 * - Level 10 (Combos perk): full themes and layouts, explains why;
 *   combo hints.
 * - Level 15 (Sets perk): suggestion sets (font + icons + layout).
 * - Glow (20) and up: proactive, previews full combinations.
 */
object Suggestions {

    /** Frequency choices offered in Settings. */
    const val FREQUENCY_FEW = "few"      // a few times a week
    const val FREQUENCY_DAILY = "daily"  // every day
    const val DEFAULT_FREQUENCY = FREQUENCY_FEW

    /** Days a suggestion is due on "a few times a week" (Mon, Wed, Fri). */
    val FEW_DAYS = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)

    fun dueToday(frequency: String, today: LocalDate = LocalDate.now()): Boolean =
        when (frequency) {
            FREQUENCY_DAILY -> true
            else -> today.dayOfWeek in FEW_DAYS
        }

    /** Next day a suggestion is due (today, if one is due today). */
    fun nextSuggestionDay(frequency: String, today: LocalDate = LocalDate.now()): LocalDate {
        if (frequency == FREQUENCY_DAILY) return today
        var day = today
        repeat(7) {
            if (day.dayOfWeek in FEW_DAYS) return day
            day = day.plusDays(1)
        }
        return day
    }

    /** What applying a suggestion does. Nothing happens without a tap. */
    sealed class Action {
        data class DockApp(val packageName: String, val label: String) : Action()
        data class ApplyFont(val fontName: String) : Action()
        data class ApplyIcon(val iconName: String) : Action()
        data class ApplyLayout(val layoutName: String) : Action()
        data class ApplyCombo(val fontName: String, val iconName: String, val layoutName: String) : Action()
        object None : Action()
    }

    data class Suggestion(
        val id: String,
        val text: String,
        val kind: String, // "dock", "font", "icon", "layout", "combo", "streak", "recap"
        val minLevel: Int,
        val action: Action
    )

    /**
     * Today's suggestion, or null if none is due, nothing fits yet
     * (e.g. no usage data), or the fitting ones were already applied.
     */
    fun suggestionFor(
        store: CompanionStore,
        appCount: Int = 0,
        today: LocalDate = LocalDate.now()
    ): Suggestion? {
        if (!store.canShowSuggestion(today)) return null
        val level = store.level()
        val applied = store.appliedSuggestionIds()
        val lastId = store.lastSuggestionId()

        // Try the day's kind first, then fall back to simpler kinds.
        val candidates = candidatesFor(today.dayOfWeek, store, level, appCount)
        return candidates.firstOrNull { it.id !in applied && it.id != lastId }
            ?: fallbackHint(store, level, today, applied, lastId)
    }

    /** One kind of suggestion per day, so the week feels varied. */
    private fun candidatesFor(
        day: DayOfWeek,
        store: CompanionStore,
        level: Int,
        appCount: Int
    ): List<Suggestion> = when (day) {
        DayOfWeek.MONDAY -> listOfNotNull(
            dockSuggestion(store, level, "mon"),
            fontSuggestion(store, level, "mon"),
            iconSuggestion(store, level, "mon")
        )
        DayOfWeek.TUESDAY -> listOfNotNull(
            fontSuggestion(store, level, "tue"),
            iconSuggestion(store, level, "tue")
        )
        DayOfWeek.WEDNESDAY -> listOfNotNull(
            layoutSuggestion(store, level, appCount, "wed"),
            dockSuggestion(store, level, "wed")
        )
        DayOfWeek.THURSDAY -> listOfNotNull(
            streakSuggestion(store, "thu"),
            fontSuggestion(store, level, "thu")
        )
        DayOfWeek.FRIDAY -> listOfNotNull(
            comboSuggestion(store, level, "fri"),
            layoutSuggestion(store, level, appCount, "fri"),
            iconSuggestion(store, level, "fri")
        )
        DayOfWeek.SATURDAY -> listOfNotNull(
            dockSuggestion(store, level, "sat", useTopApp = true),
            layoutSuggestion(store, level, appCount, "sat")
        )
        DayOfWeek.SUNDAY -> listOfNotNull(
            recapSuggestion(store, "sun"),
            streakSuggestion(store, "sun")
        )
    }

    /** Offer the most-opened morning app (or most-opened app) a dock spot. */
    private fun dockSuggestion(
        store: CompanionStore,
        level: Int,
        tag: String,
        useTopApp: Boolean = false
    ): Suggestion? {
        // Level 5+ (Memory perk): the companion remembers a preference.
        if (level < 5) return null
        val pick = if (useTopApp) {
            store.topApps(1).firstOrNull()
        } else {
            store.morningApp() ?: store.topApps(1).firstOrNull()
        } ?: return null
        val (pkg, label) = pick
        if (store.isDockPinned(pkg)) return null
        val whenText = if (useTopApp) "most often" else "most mornings"
        val text = if (level >= 10) {
            "You open $label $whenText — put it in your dock so it's one tap away?"
        } else {
            "You open $label $whenText — want it in your dock?"
        }
        return Suggestion(
            id = "dock-$tag-$pkg",
            text = text,
            kind = "dock",
            minLevel = 5,
            action = Action.DockApp(pkg, label)
        )
    }

    /** Font idea: usage-informed when the phone is used most in the evening. */
    private fun fontSuggestion(store: CompanionStore, level: Int, tag: String): Suggestion? {
        if (store.busiestTimeOfDay() == "evening" && store.currentFont != "Bold Sans") {
            return Suggestion(
                id = "font-evening-$tag",
                text = "You use your phone a lot in the evening — a bolder font reads easier in dim light.",
                kind = "font",
                minLevel = 1,
                action = Action.ApplyFont("Bold Sans")
            )
        }
        return staticHintAsSuggestion(store, level, "font", tag)
    }

    private fun iconSuggestion(store: CompanionStore, level: Int, tag: String): Suggestion? =
        staticHintAsSuggestion(store, level, "icon", tag)

    /** A layout idea when a lot of apps are juggled. Level 10+ (Combos perk). */
    private fun layoutSuggestion(
        store: CompanionStore,
        level: Int,
        appCount: Int,
        tag: String
    ): Suggestion? {
        if (level < 10) return null
        if (appCount < 15) return null
        if (store.currentLayout == "5-column grid") return null
        return Suggestion(
            id = "layout-grid-$tag",
            text = "You juggle a lot of apps — try a 5-column grid so more fit on screen.",
            kind = "layout",
            minLevel = 10,
            action = Action.ApplyLayout("5-column grid")
        )
    }

    /** A quiet streak nudge. Info only — no change to apply. */
    private fun streakSuggestion(store: CompanionStore, tag: String): Suggestion? {
        val streak = store.streakDays
        if (streak < 2) return null
        val text = if (streak < 7) {
            "You're on a $streak-day streak — ${7 - streak} more days to the +25 bonus."
        } else {
            "$streak days in a row — nice streak. Your companion notices."
        }
        return Suggestion(
            id = "streak-$tag",
            text = text,
            kind = "streak",
            minLevel = 1,
            action = Action.None
        )
    }

    /** A full set: font + icons + layout together. Level 10+; sets from level 15. */
    private fun comboSuggestion(store: CompanionStore, level: Int, tag: String): Suggestion? {
        if (level < 10) return null
        if (store.currentFont == "Condensed" && store.currentIcon == "Outline Icons") return null
        val text = if (level >= 15) {
            "Here's a set that fits how you use it: condensed font, outline icons, and a 5-column grid."
        } else {
            "Try this as a set: condensed font, outline icons, and a 5-column grid."
        }
        return Suggestion(
            id = "combo-set-$tag",
            text = text,
            kind = "combo",
            minLevel = 10,
            action = Action.ApplyCombo("Condensed", "Outline Icons", "5-column grid")
        )
    }

    /** A quiet recap of the week. Info only — no change to apply. */
    private fun recapSuggestion(store: CompanionStore, tag: String): Suggestion? {
        val (pkg, label) = store.topApps(1).firstOrNull() ?: return null
        return Suggestion(
            id = "recap-$tag-$pkg",
            text = "This week your most-opened app was $label.",
            kind = "recap",
            minLevel = 1,
            action = Action.None
        )
    }

    /** A static font/icon hint from the starter pack, as a suggestion. */
    private fun staticHintAsSuggestion(
        store: CompanionStore,
        level: Int,
        kind: String,
        tag: String
    ): Suggestion? {
        val hints = Companion.hintsFor(level, store.currentFont, store.currentIcon)
            .filter { it.kind == kind }
        if (hints.isEmpty()) return null
        // Rotate through the pool by day of year, so it is different each day.
        val hint = hints[Math.floorMod(LocalDate.now().dayOfYear, hints.size)]
        return hintToSuggestion(hint, tag)
    }

    /** Fallback: today's hint from the starter-pack pool, rotated by day. */
    private fun fallbackHint(
        store: CompanionStore,
        level: Int,
        today: LocalDate,
        applied: Set<String>,
        lastId: String?
    ): Suggestion? {
        val hints = Companion.hintsFor(level, store.currentFont, store.currentIcon)
        if (hints.isEmpty()) return null
        val hint = hints[Math.floorMod(today.dayOfYear, hints.size)]
        val suggestion = hintToSuggestion(hint, "daily")
        return if (suggestion.id in applied || suggestion.id == lastId) null else suggestion
    }

    private fun hintToSuggestion(hint: Companion.Hint, tag: String): Suggestion {
        val action = when (hint.kind) {
            "font" -> Action.ApplyFont(hint.about ?: "Rounded Sans")
            "icon" -> Action.ApplyIcon(hint.about ?: "Outline Icons")
            "combo" -> Action.ApplyCombo("Condensed", "Outline Icons", "5-column grid")
            else -> Action.None
        }
        return Suggestion(
            id = "hint-$tag-${hint.id}",
            text = hint.text,
            kind = hint.kind,
            minLevel = hint.minLevel,
            action = action
        )
    }
}
