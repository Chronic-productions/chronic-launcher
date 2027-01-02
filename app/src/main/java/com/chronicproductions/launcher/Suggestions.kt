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
        data class ApplyCombo(
            val fontName: String,
            val iconName: String,
            val layoutName: String?,
            val lookId: String? = null
        ) : Action()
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
        today: LocalDate = LocalDate.now(),
        installedPackages: Set<String>? = null,
        dockPackages: Set<String> = emptySet()
    ): Suggestion? {
        if (!store.canShowSuggestion(today)) return null
        val level = store.level()
        val applied = store.appliedSuggestionIds()
        val dismissed = store.dismissedSuggestionIds()
        val lastId = store.lastSuggestionId()
        val candidates = candidatesFor(
            today.dayOfWeek, store, level, appCount, today,
            installedPackages, dockPackages
        )
        // Dismissed means dismissed: only remembering the single
        // last-shown ID let a rejected suggestion return as soon
        // as another one overwrote it.
        // Info-only streak/recap are exempt from the lastId
        // filter too: dismissing one set lastId to its stable id
        // and blocked it on every future due day, since plain
        // hints never overwrite lastId. The shown-date stamp in
        // markSuggestionShown still prevents same-day re-shows.
        return candidates.firstOrNull {
            it.id !in applied && it.id !in dismissed &&
                (it.action is Action.None || it.id != lastId)
        } ?: fallbackHint(store, level, today, applied + dismissed, lastId)
    }

    /** One kind of suggestion per day, so the week feels varied. */
    // Suggestion IDs are action-stable (no weekday tag), so dismissing
    // one on Monday does not bring the same suggestion back Wednesday.
    private fun candidatesFor(
        day: DayOfWeek,
        store: CompanionStore,
        level: Int,
        appCount: Int,
        today: LocalDate,
        installedPackages: Set<String>?,
        dockPackages: Set<String>
    ): List<Suggestion> = when (day) {
        DayOfWeek.MONDAY -> listOfNotNull(
            dockSuggestion(store, level, installedPackages, dockPackages),
            fontSuggestion(store, level, today),
            iconSuggestion(store, level, today)
        )
        DayOfWeek.TUESDAY -> listOfNotNull(
            fontSuggestion(store, level, today),
            iconSuggestion(store, level, today)
        )
        DayOfWeek.WEDNESDAY -> listOfNotNull(
            layoutSuggestion(store, level, appCount),
            dockSuggestion(store, level, installedPackages, dockPackages)
        )
        DayOfWeek.THURSDAY -> listOfNotNull(
            streakSuggestion(store, level),
            fontSuggestion(store, level, today)
        )
        DayOfWeek.FRIDAY -> listOfNotNull(
            comboSuggestion(store, level),
            layoutSuggestion(store, level, appCount),
            iconSuggestion(store, level, today)
        )
        DayOfWeek.SATURDAY -> listOfNotNull(
            dockSuggestion(store, level, installedPackages, dockPackages, useTopApp = true),
            layoutSuggestion(store, level, appCount)
        )
        DayOfWeek.SUNDAY -> listOfNotNull(
            recapSuggestion(store, installedPackages),
            streakSuggestion(store, level)
        )
    }

    /** Offer the most-opened morning app (or most-opened app) a dock spot. */
    private fun dockSuggestion(
        store: CompanionStore,
        level: Int,
        installedPackages: Set<String>?,
        dockPackages: Set<String>,
        useTopApp: Boolean = false
    ): Suggestion? {
        if (level < 5) return null
        val morning = if (useTopApp) null else store.morningApp()
        // Morning app first, then most-opened: if the morning app
        // is gone/already docked, fall through instead of giving
        // up. Usage history outlives uninstalls; never suggest
        // docking an app that is gone, pinned, or already docked.
        // (installedPackages excludes the launcher itself, so it
        // can never suggest docking Chronic Launcher.)
        // The morning app only outranks the most-opened app once
        // it is a habit (>=3 morning launches); a single morning
        // launch should not beat the real favourite.
        val morningFirst = morning?.takeIf {
            store.morningLaunchCount(it.first) >= 3
        }
        val candidates = (listOfNotNull(morningFirst) + store.topApps(10) +
            listOfNotNull(morning)).distinctBy { it.first }
        // Skip apps whose dock suggestion was already dismissed
        // or applied: picking the same top app and filtering it
        // out afterwards blocked every other app from ever being
        // dock-suggested while it stayed top-ranked.
        val settled = store.appliedSuggestionIds() +
            store.dismissedSuggestionIds()
        val pick = candidates.firstOrNull { (pkg, _) ->
            "dock-$pkg" !in settled &&
                (installedPackages == null || pkg in installedPackages) &&
                pkg !in dockPackages && !store.isDockPinned(pkg) &&
                // A habit floor: one recorded launch ever (level
                // reachable by customization alone) used to earn
                // "You open X most often".
                (store.launchCount(pkg) >= 3 ||
                    store.morningLaunchCount(pkg) >= 3)
        } ?: return null
        val (pkg, label) = pick
        // "Most mornings" needs a habit behind it: below 3
        // recorded morning launches, say only that it is a
        // morning app.
        val whenText = when {
            pick == morning && store.morningLaunchCount(pkg) >= 3 ->
                "most mornings"
            pick == morning -> "in the morning"
            else -> "most often"
        }
        val base = if (level >= 10) {
            "You open $label $whenText — put it in your dock so it's one tap away?"
        } else {
            "You open $label $whenText — want it in your dock?"
        }
        val text = if (store.dockPins().size >= 4) {
            "$base Your dock is full, so your oldest pin would drop off."
        } else {
            base
        }
        return Suggestion(
            id = "dock-$pkg",
            text = text,
            kind = "dock",
            minLevel = 5,
            action = Action.DockApp(pkg, label)
        )
    }

    /** Font idea: usage-informed when the phone is used most in the evening. */
    private fun fontSuggestion(store: CompanionStore, level: Int, today: LocalDate): Suggestion? {
        // A dismissed/applied font-evening used to waste the
        // font slot forever; fall through to a static font hint.
        val eveningSettled = "font-evening" in store.appliedSuggestionIds() ||
            "font-evening" in store.dismissedSuggestionIds()
        if (!eveningSettled && store.busiestTimeOfDay() == "evening" &&
            store.currentFont != "Bold Sans"
        ) {
            return Suggestion(
                id = "font-evening",
                text = "You use your phone a lot in the evening — a bolder font reads easier in dim light.",
                kind = "font",
                minLevel = 1,
                action = Action.ApplyFont("Bold Sans")
            )
        }
        return staticHintAsSuggestion(store, level, "font", today)
    }

    private fun iconSuggestion(store: CompanionStore, level: Int, today: LocalDate): Suggestion? =
        staticHintAsSuggestion(store, level, "icon", today)

    /** A layout idea when a lot of apps are juggled. Level 10+ (Combos perk). */
    private fun layoutSuggestion(
        store: CompanionStore,
        level: Int,
        appCount: Int
    ): Suggestion? {
        if (level < 10) return null
        if (appCount < 15) return null
        if (store.currentLayout == "5-column grid") return null
        return Suggestion(
            id = "layout-grid",
            text = "You juggle a lot of apps — try a 5-column grid so more fit on screen.",
            kind = "layout",
            minLevel = 10,
            action = Action.ApplyLayout("5-column grid")
        )
    }

    /** A quiet streak nudge. Info only — no change to apply. */
    private fun streakSuggestion(store: CompanionStore, level: Int): Suggestion? {
        val streak = store.streakDays
        if (streak < 2) return null
        val bonus = Companion.streakBonusSp(level)
        val text = if (streak < 7) {
            "You're on a $streak-day streak — ${7 - streak} more " +
                (if (7 - streak == 1) "day" else "days") +
                " to the +$bonus bonus."
        } else {
            "$streak days in a row — nice streak. Your companion notices."
        }
        return Suggestion(
            id = "streak",
            text = text,
            kind = "streak",
            minLevel = 1,
            action = Action.None
        )
    }

    /** A full set: font + icons + layout together. Level 10+; sets from level 15. */
    private fun comboSuggestion(store: CompanionStore, level: Int): Suggestion? {
        if (level < 10) return null
        if (store.currentFont == "Condensed" &&
            store.currentIcon == "Outline Icons" &&
            store.currentLayout == "5-column grid"
        ) return null
        val text = if (level >= 15) {
            "Here's a set that fits how you use it: condensed font, outline icons, and a 5-column grid."
        } else {
            "Try this as a set: condensed font, outline icons, and a 5-column grid."
        }
        return Suggestion(
            id = "combo-set",
            text = text,
            kind = "combo",
            minLevel = 10,
            action = Action.ApplyCombo("Condensed", "Outline Icons", "5-column grid")
        )
    }

    /** A quiet recap of the week. Info only — no change to apply. */
    private fun recapSuggestion(
        store: CompanionStore,
        installedPackages: Set<String>?
    ): Suggestion? {
        // Top 10, matching what usage tracking keeps: with 5, an
        // uninstalled top app could hide the real recap pick
        // sitting at 6-10.
        // Skip dismissed recaps (dismissing one used to be
        // impossible, so it returned every Sunday) and require
        // a habit floor: one recorded launch is not a recap.
        val dismissed = store.dismissedSuggestionIds()
        val (pkg, label) = store.topApps(10).firstOrNull { (p, _) ->
            (installedPackages == null || p in installedPackages) &&
                "recap-$p" !in dismissed && store.launchCount(p) >= 3
        } ?: return null
        return Suggestion(
            id = "recap-$pkg",
            // Usage counts are cumulative (decayed), not a weekly
            // window, so do not claim "this week".
            text = "Your most-opened app so far is $label.",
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
        today: LocalDate
    ): Suggestion? {
        val hints = Companion.hintsFor(
                level, store.currentFont, store.currentIcon,
                store.currentLayout, store.currentLookId
            )
            .filter { it.kind == kind }
        if (hints.isEmpty()) return null
        val hint = hints[Math.floorMod(today.dayOfYear, hints.size)]
        return hintToSuggestion(hint)
    }

    /** Fallback: today's hint from the starter-pack pool, rotated by day. */
    private fun fallbackHint(
        store: CompanionStore,
        level: Int,
        today: LocalDate,
        applied: Set<String>,
        lastId: String?
    ): Suggestion? {
        val hints = Companion.hintsFor(
                level, store.currentFont, store.currentIcon,
                store.currentLayout, store.currentLookId
            )
        if (hints.isEmpty()) return null
        // Start at today's rotated hint, but keep looking through the
        // pool instead of giving up if that one was applied/dismissed.
        val start = Math.floorMod(today.dayOfYear, hints.size)
        for (offset in hints.indices) {
            val suggestion = hintToSuggestion(hints[(start + offset) % hints.size])
            if (suggestion.id !in applied && suggestion.id != lastId) {
                return suggestion
            }
        }
        return null
    }

    private fun hintToSuggestion(hint: Companion.Hint): Suggestion {
        val action = when (hint.kind) {
            "font" -> Action.ApplyFont(hint.about ?: "Rounded Sans")
            "icon" -> Action.ApplyIcon(hint.about ?: "Outline Icons")
            "combo" -> Companion.comboFor(hint.id).let { set ->
                Action.ApplyCombo(set.font, set.icon, set.layout, set.lookId)
            }
            else -> Action.None
        }
        return Suggestion(
            id = "hint-${hint.id}",
            text = hint.text,
            kind = hint.kind,
            minLevel = hint.minLevel,
            action = action
        )
    }
}
