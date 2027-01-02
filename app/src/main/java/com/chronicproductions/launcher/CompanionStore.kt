package com.chronicproductions.launcher

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Alias: this class has its own companion object, which would shadow
// the top-level Companion object inside the class body.
import com.chronicproductions.launcher.Companion as CompanionLogic

/**
 * Local-only storage for the AI companion.
 * No account, no cloud sync in v1. Everything lives in SharedPreferences.
 *
 * Data kept (from docs/companion-starter-pack.md):
 * lifetime_sp, balance_sp, level (derived), streak_days,
 * unlocked_items, preferences (current font / icons / layout / theme).
 */
class CompanionStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // --- Skill points ---
    var lifetimeSp: Int
        get() = prefs.getInt(KEY_LIFETIME_SP, 0)
        private set(value) = prefs.edit().putInt(KEY_LIFETIME_SP, value).apply()

    var balanceSp: Int
        get() = prefs.getInt(KEY_BALANCE_SP, 0)
        private set(value) = prefs.edit().putInt(KEY_BALANCE_SP, value).apply()

    // --- Streak ---
    var streakDays: Int
        get() = prefs.getInt(KEY_STREAK_DAYS, 0)
        private set(value) = prefs.edit().putInt(KEY_STREAK_DAYS, value).apply()

    // --- Current setup (so hints never suggest what is already used) ---
    var currentFont: String?
        get() = prefs.getString(KEY_CURRENT_FONT, null)
        set(value) = prefs.edit().putString(KEY_CURRENT_FONT, value).apply()

    var currentIcon: String?
        get() = prefs.getString(KEY_CURRENT_ICON, null)
        set(value) = prefs.edit().putString(KEY_CURRENT_ICON, value).apply()

    var currentLayout: String?
        get() = prefs.getString(KEY_CURRENT_LAYOUT, null)
        set(value) = prefs.edit().putString(KEY_CURRENT_LAYOUT, value).apply()

    var currentTheme: String?
        get() = prefs.getString(KEY_CURRENT_THEME, null)
        set(value) = prefs.edit().putString(KEY_CURRENT_THEME, value).apply()

    fun unlockedItems(): Set<String> =
        prefs.getStringSet(KEY_UNLOCKED_ITEMS, emptySet()) ?: emptySet()

    fun isUnlocked(itemId: String): Boolean = unlockedItems().contains(itemId)

    /** Current level, 1..99, derived from lifetime SP. */
    fun level(): Int = CompanionLogic.levelFor(lifetimeSp)

    /** Current evolution stage (Spark, Glow, Flare, Nova, Quasar, Zenith). */
    fun stage(): CompanionLogic.EvolutionStage = CompanionLogic.stageFor(lifetimeSp)

    /**
     * Earn SP, respecting the daily cap for the current level
     * (200 SP at first, rising with level perks — see
     * [Companion.dailyEarnCap]). Returns the SP actually added.
     * Evolution bonuses bypass the cap (see [awardEvolutionBonus]).
     */
    /** SP earned so far today (0 on a new day). */
    fun earnedToday(today: String = LocalDate.now().toString()): Int {
        val stored = prefs.getString(KEY_EARN_DATE, "")
        return when {
            stored == today -> prefs.getInt(KEY_EARNED_TODAY, 0)
            // Clock moved back (or timezone travel west): a future
            // earn record means today's cap is already spent.
            // Returning 0 here let earn() overwrite the future
            // record and pay the cap again on both dates.
            stored != null && stored > today -> dailyCap()
            else -> 0
        }
    }

    /** Today's daily earn cap for the current level. */
    fun dailyCap(): Int = CompanionLogic.dailyEarnCap(level())

    /** SP still earnable today before the daily cap. */
    fun capRemainingToday(): Int = (dailyCap() - earnedToday()).coerceAtLeast(0)

    /**
     * Feedback suffix for an award: "+15 SP", or an explicit cap
     * message when the daily cap cut (or zeroed) the award, so the
     * user never silently gets less than the button promised.
     */
    // Cap in effect when the last earn() ran. The earn itself can
    // raise the cap (level-up perk), and feedback must name the cap
    // that actually limited the award, not the new higher one.
    private var capAtLastEarn: Int? = null

    fun awardFeedback(requested: Int, earned: Int): String {
        val cap = capAtLastEarn ?: dailyCap()
        return when {
            earned >= requested -> "+$earned SP"
            earned > 0 -> "+$earned SP (daily cap $cap reached — more tomorrow)"
            else -> "+0 SP — daily cap $cap reached, more SP tomorrow"
        }
    }

    fun earn(amount: Int, today: String = LocalDate.now().toString()): Int {
        if (amount <= 0) return 0
        val earnedToday = earnedToday(today)
        capAtLastEarn = CompanionLogic.dailyEarnCap(level())
        val room = (capAtLastEarn!! - earnedToday).coerceAtLeast(0)
        val added = amount.coerceAtMost(room)
        if (added > 0) {
            // One editor for the whole transaction, so a process
            // death mid-earn cannot persist half of it.
            prefs.edit()
                .putInt(KEY_LIFETIME_SP, lifetimeSp + added)
                .putInt(KEY_BALANCE_SP, balanceSp + added)
                .putString(KEY_EARN_DATE, today)
                .putInt(KEY_EARNED_TODAY, earnedToday + added)
                .apply()
        }
        return added
    }

    /**
     * Earn customization SP once per [key] per day. Keys are
     * action+subject (e.g. "look", "folder-rename",
     * "avatar-custom:<stage>"), never the target value:
     * oscillating between two looks/backgrounds/avatar colors/
     * folder names, moving one app back and forth, or
     * create/delete/recreate folders used to pay every time
     * until the daily cap (20 look flips = the whole 200 SP
     * cap, no net change).
     * Returns SP added, or null if this action already earned
     * today (the change itself still applies).
     */
    fun earnOnceToday(key: String, amount: Int): Int? {
        val today = LocalDate.now().toString()
        val awardedDate = prefs.getString(KEY_AWARDED_DATE, null)
        // Clock moved back: a future award record must not be
        // overwritten, or its keys could earn again on both
        // dates. Treat as already earned, record untouched.
        if (awardedDate != null && awardedDate > today) return null
        val awarded = if (awardedDate == today) {
            prefs.getStringSet(KEY_AWARDED_KEYS, emptySet()) ?: emptySet()
        } else {
            emptySet()
        }
        if (key in awarded) return null
        // Not enough cap room for the full award: pay nothing and
        // leave the key unrecorded, so redoing the change tomorrow
        // (or after a cap-raising level-up) can still earn in full
        // instead of the key burning on a zero/partial award.
        if (capRemainingToday() < amount) {
            capAtLastEarn = dailyCap()
            return 0
        }
        val added = earn(amount, today)
        prefs.edit()
            .putString(KEY_AWARDED_DATE, today)
            .putStringSet(KEY_AWARDED_KEYS, awarded + key)
            .apply()
        return added
    }

    /** True if [key] already earned its once-today award. */
    fun hasEarnedToday(key: String): Boolean {
        val today = LocalDate.now().toString()
        val awardedDate = prefs.getString(KEY_AWARDED_DATE, null)
        // Future record (clock moved back): earnOnceToday treats
        // it as already earned, so say so here too — the folder
        // button used to promise +15 for a +0 award.
        if (awardedDate != null && awardedDate > today) return true
        if (awardedDate != today) return false
        return key in (prefs.getStringSet(KEY_AWARDED_KEYS, emptySet())
            ?: emptySet())
    }

    /**
     * Evolution bonus. Bypasses the daily cap and is awarded once
     * per evolution stage reached (Glow +100, Flare +150, Nova +200,
     * Quasar +300, Zenith +500). Returns the SP awarded, or 0 if
     * this stage's bonus was already paid.
     */
    fun awardEvolutionBonus(stageLevel: Int): Int {
        // Pay every stage bonus up to [stageLevel] that has not been
        // paid yet, so jumping more than one stage at once (or a
        // bonus itself crossing the next stage) never skips a bonus.
        var lastAwarded = prefs.getInt(KEY_LAST_BONUS_STAGE, 0)
        var total = 0
        for (stage in CompanionLogic.STAGES) {
            if (stage.level in (lastAwarded + 1)..stageLevel && stage.level > 1) {
                total += CompanionLogic.evolutionBonus(stage.level)
                lastAwarded = stage.level
            }
        }
        if (total > 0) {
            prefs.edit()
                .putInt(KEY_LIFETIME_SP, lifetimeSp + total)
                .putInt(KEY_BALANCE_SP, balanceSp + total)
                .putInt(KEY_LAST_BONUS_STAGE, lastAwarded)
                .apply()
        }
        return total
    }

    /**
     * Pay any evolution bonus that is owed but unpaid, however the
     * stage was reached. Crossing a stage via a customization/shop
     * earn used to skip the bonus forever; reconciling on resume and
     * after earns pays it (including retroactively). Returns SP paid.
     */
    fun reconcileEvolutionBonus(): Int {
        var total = awardEvolutionBonus(stage().level)
        // The bonus itself can cross the next stage; keep paying
        // until the stage settles.
        while (true) {
            val more = awardEvolutionBonus(stage().level)
            if (more == 0) break
            total += more
        }
        return total
    }

    /** Spend SP on an unlock. Spending never lowers your level. */
    fun spend(type: CompanionLogic.UnlockType, itemId: String): Boolean {
        val cost = CompanionLogic.costOf(type)
        if (isUnlocked(itemId) || balanceSp < cost) return false
        spendAtomic(cost, itemId)
        return true
    }

    /** Deduct + unlock in one editor, so SP is never taken without the item. */
    private fun spendAtomic(cost: Int, itemId: String) {
        val updated = unlockedItems().toMutableSet().apply { add(itemId) }
        prefs.edit()
            .putInt(KEY_BALANCE_SP, balanceSp - cost)
            .putStringSet(KEY_UNLOCKED_ITEMS, updated)
            .apply()
    }

    /**
     * Buy a level-gated companion upgrade from the unlock shop.
     * Fails if the level is not reached yet, it is already owned,
     * or the balance is short. Spending never lowers your level.
     */
    fun spendUpgrade(upgrade: CompanionLogic.CompanionUpgrade): Boolean {
        if (level() < upgrade.requiredLevel) return false
        if (isUnlocked(upgrade.id) || balanceSp < upgrade.costSp) return false
        spendAtomic(upgrade.costSp, upgrade.id)
        return true
    }

    /**
     * Daily check-in: +5 SP the first time the launcher opens each
     * day (+10 from level 65). Updates the streak; a 7-day streak
     * pays a bonus (+25, rising with level perks).
     * Returns SP earned (0 if already checked in today).
     */
    fun dailyCheckIn(today: LocalDate = LocalDate.now()): Int {
        val todayStr = today.toString()
        val last = prefs.getString(KEY_LAST_CHECKIN, null)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (last == today) return 0
        // Clock moved back: a future check-in already paid and
        // holds the streak; paying again reset it to 1.
        if (last != null && last.isAfter(today)) return 0
        val newStreak = when {
            last == null -> 1
            last == today.minusDays(1) -> streakDays + 1
            else -> 1
        }
        val level = level()
        // Check-in always pays: it bypasses the daily cap (like the
        // evolution bonus), so staying up past midnight earning
        // customization SP cannot silently zero it.
        var earned = CompanionLogic.checkInSp(level)
        if (newStreak % CompanionLogic.STREAK_BONUS_DAYS == 0) {
            earned += CompanionLogic.streakBonusSp(level)
        }
        // One editor for streak + date + SP, so a process death
        // mid-check-in cannot persist the date without the SP
        // (lost check-in) or the SP without the date (double pay).
        prefs.edit()
            .putInt(KEY_STREAK_DAYS, newStreak)
            .putString(KEY_LAST_CHECKIN, todayStr)
            .putInt(KEY_LIFETIME_SP, lifetimeSp + earned)
            .putInt(KEY_BALANCE_SP, balanceSp + earned)
            .apply()
        return earned
    }

    /** True if the daily check-in is recorded for today. */
    fun checkedInToday(today: LocalDate = LocalDate.now()): Boolean =
        prefs.getString(KEY_LAST_CHECKIN, null) == today.toString()

    /**
     * Hints shared today. The companion never nags: 1 hint a day,
     * rising to 2 from Nova (level 60) and 3 at Zenith (99).
     * Counts the old one-hint-a-day record as 1, so upgrading the
     * app never re-shows a hint already shared today.
     */
    fun hintsShownToday(today: String = LocalDate.now().toString()): Int {
        val countDate = prefs.getString(KEY_HINT_COUNT_DATE, null)
        val lastDate = prefs.getString(KEY_LAST_HINT_DATE, null)
        // Future hint record (clock moved back): do not overwrite
        // it or hand out a second set of hints for that date.
        if ((countDate != null && countDate > today) ||
            (lastDate != null && lastDate > today)
        ) {
            return CompanionLogic.maxHintsPerDay(level())
        }
        if (countDate == today) {
            return prefs.getInt(KEY_HINT_COUNT, 0)
        }
        return if (lastDate == today) 1 else 0
    }

    fun canShowHint(today: String = LocalDate.now().toString()): Boolean =
        hintsShownToday(today) < CompanionLogic.maxHintsPerDay(level())

    fun markHintShown(today: String = LocalDate.now().toString()) {
        val countDate = prefs.getString(KEY_HINT_COUNT_DATE, null)
        if (countDate != null && countDate > today) return
        prefs.edit()
            .putString(KEY_LAST_HINT_DATE, today)
            .putString(KEY_HINT_COUNT_DATE, today)
            .putInt(KEY_HINT_COUNT, hintsShownToday(today) + 1)
            .apply()
    }

    // --- Automatic look rotation (the companion changes icons + background on its own) ---
    var rotationEnabled: Boolean
        get() = prefs.getBoolean(KEY_ROTATION_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_ROTATION_ENABLED, value).apply()

    /**
     * Turn rotation on/off from Settings. Turning it back on
     * stamps today, so a stale last-rotation date from before it
     * was switched off cannot rotate the look the moment JP
     * returns home (first-ever enable already waited).
     */
    fun updateRotationEnabled(enabled: Boolean) {
        if (enabled && !rotationEnabled) {
            prefs.edit()
                .putBoolean(KEY_ROTATION_ENABLED, true)
                .putString(KEY_LAST_ROTATION_DATE, LocalDate.now().toString())
                .apply()
        } else {
            rotationEnabled = enabled
        }
    }

    var rotationIntervalDays: Int
        get() = prefs.getInt(KEY_ROTATION_INTERVAL_DAYS, ThemeRotation.DEFAULT_INTERVAL_DAYS)
            .let { if (it in ThemeRotation.INTERVAL_OPTIONS_DAYS) it else ThemeRotation.DEFAULT_INTERVAL_DAYS }
        set(value) = prefs.edit().putInt(KEY_ROTATION_INTERVAL_DAYS, value).apply()

    var currentLookId: String
        get() {
            // One-time migration: gold-on-black became the default look
            // (Jan 1, 2027), so existing installs still on the old smoke
            // default switch to gold once. Rotation works normally after.
            if (!prefs.getBoolean(KEY_GOLD_DEFAULT_APPLIED, false)) {
                // Only move installs still on the old smoke default;
                // a look JP picked himself is never overridden.
                val existing = prefs.getString(KEY_CURRENT_LOOK, null)
                val editor = prefs.edit().putBoolean(KEY_GOLD_DEFAULT_APPLIED, true)
                if (existing == null || existing == "smoke") {
                    editor.putString(KEY_CURRENT_LOOK, ThemeRotation.DEFAULT_LOOK_ID)
                }
                editor.apply()
            }
            return prefs.getString(KEY_CURRENT_LOOK, ThemeRotation.DEFAULT_LOOK_ID)
                ?: ThemeRotation.DEFAULT_LOOK_ID
        }
        private set(value) = prefs.edit().putString(KEY_CURRENT_LOOK, value).apply()

    var lastRotationDate: String?
        get() = prefs.getString(KEY_LAST_ROTATION_DATE, null)
        private set(value) = prefs.edit().putString(KEY_LAST_ROTATION_DATE, value).apply()

    fun currentLook(): ThemeRotation.LookTheme = ThemeRotation.lookFor(currentLookId)

    /**
     * True if the companion auto-rotated the look today AND that
     * look is still current (banner). Without the look check, a
     * manual pick later the same day got announced as the
     * companion's switch. Records from before the look id was
     * stored have no id; those keep the old date-only behavior
     * for that one day.
     */
    fun rotatedToday(today: LocalDate = LocalDate.now()): Boolean {
        if (prefs.getString(KEY_LAST_AUTO_ROTATION_DATE, null) !=
            today.toString()
        ) return false
        val rotatedTo = prefs.getString(KEY_LAST_AUTO_ROTATION_LOOK, null)
        return rotatedTo == null || rotatedTo == currentLookId
    }

    /**
     * Rotate to the next look if it is due. Free — rotation never costs SP.
     * Returns the new look, or null if rotation is off, not due yet, or this
     * is the first launch (the starting look is kept and today is recorded).
     */
    fun rotateIfDue(today: LocalDate = LocalDate.now()): ThemeRotation.LookTheme? {
        if (!rotationEnabled) return null
        val last = lastRotationDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (last == null) {
            lastRotationDate = today.toString()
            return null
        }
        val daysSince = ChronoUnit.DAYS.between(last, today)
        if (daysSince < rotationIntervalDays) return null
        val next = ThemeRotation.nextLook(currentLookId, ownedLooks())
        saveLook(next.id, today, autoRotated = true)
        return next
    }

    /** Change the look right now. Free — rotation never costs SP. */
    fun rotateNow(today: LocalDate = LocalDate.now()): ThemeRotation.LookTheme {
        val next = ThemeRotation.nextLook(currentLookId, ownedLooks())
        saveLook(next.id, today, autoRotated = false)
        return next
    }

    /** Look + rotation date in one editor (never half-persisted). */
    private fun saveLook(lookId: String, today: LocalDate, autoRotated: Boolean) {
        val editor = prefs.edit()
            .putString(KEY_CURRENT_LOOK, lookId)
            .putString(KEY_LAST_ROTATION_DATE, today.toString())
        if (autoRotated) {
            editor.putString(KEY_LAST_AUTO_ROTATION_DATE, today.toString())
            editor.putString(KEY_LAST_AUTO_ROTATION_LOOK, lookId)
        }
        editor.apply()
    }

    /**
     * Pick a specific look (icon style/accent) in Settings. Free.
     * Resets the rotation timer too, so auto-rotation cannot undo
     * JP's pick a day later just because the interval had elapsed.
     */
    fun setLook(lookId: String, today: LocalDate = LocalDate.now()) {
        val resolved = ThemeRotation.lookFor(lookId).id
        // Re-picking the current look changes nothing; it must not
        // silently reset the auto-rotation timer either.
        if (resolved == currentLookId) return
        saveLook(resolved, today, autoRotated = false)
    }

    // --- Collectible drop looks (40 series, see DropLooks) ---
    // Starter looks are owned by default; drop series are owned
    // once they drop. Rolls only happen on the legit hooks:
    // daily check-in (once a day), level-up (once per level),
    // evolution (guaranteed). Guards match the clock-back rules
    // elsewhere: a future-dated roll record blocks re-rolls.

    /** Drop series ids JP owns. */
    fun ownedDropLookIds(): Set<String> =
        (prefs.getStringSet(KEY_OWNED_DROP_LOOKS, emptySet()) ?: emptySet())
            .filter { DropLooks.seriesFor(it) != null }
            .toSet()

    /** Looks JP can equip/rotate through: starters + owned drops. */
    fun ownedLooks(): List<ThemeRotation.LookTheme> {
        val owned = ownedDropLookIds()
        return ThemeRotation.LOOKS +
            DropLooks.ALL.filter { it.id in owned }.map { it.toLookTheme() }
    }

    /** What a drop roll produced: a new series, or bonus SP. */
    data class DropOutcome(val series: DropLooks.Series?, val bonusSp: Int)

    /**
     * Roll for a drop look. Returns null when the trigger's guard
     * already ran (check-in roll done today / this level already
     * rolled) or the chance roll missed. A hit never duplicates:
     * the series comes from the unowned pool, and once all 40 are
     * owned a hit converts to +50 SP (daily cap still applies).
     */
    fun rollForDrop(
        trigger: DropLooks.Trigger,
        today: LocalDate = LocalDate.now(),
        random: kotlin.random.Random = kotlin.random.Random.Default
    ): DropOutcome? {
        if (trigger == DropLooks.Trigger.CHECK_IN) {
            val last = prefs.getString(KEY_LAST_DROP_ROLL_DATE, null)
            // >= : today already rolled, or a future record
            // (clock moved back) must not be overwritten.
            if (last != null && last >= today.toString()) return null
            prefs.edit().putString(KEY_LAST_DROP_ROLL_DATE, today.toString()).apply()
            return rollDropOutcome(trigger, random)
        }
        return rollForDropAt(trigger, level(), random)
    }

    /**
     * Roll for one specific level crossed. The guard advances
     * only to [forLevel] (never straight to the current level),
     * so a multi-level jump rolls once per level instead of
     * once total. Evolution rolls are not guard-blocked: each
     * stage's bonus is paid once, and its guaranteed roll rides
     * on that payment (see [reconcileProgress]).
     */
    private fun rollForDropAt(
        trigger: DropLooks.Trigger,
        forLevel: Int,
        random: kotlin.random.Random = kotlin.random.Random.Default,
        advanceGuard: Boolean = true
    ): DropOutcome? {
        val guard = prefs.getInt(KEY_LAST_DROP_LEVEL, 0)
        if (trigger == DropLooks.Trigger.LEVEL_UP && guard >= forLevel) {
            return null
        }
        if (advanceGuard) {
            prefs.edit()
                .putInt(KEY_LAST_DROP_LEVEL, maxOf(guard, forLevel))
                .apply()
        }
        return rollDropOutcome(trigger, random)
    }

    /** Chance roll + series pick (or full-collection SP conversion). */
    private fun rollDropOutcome(
        trigger: DropLooks.Trigger,
        random: kotlin.random.Random
    ): DropOutcome? {
        if (random.nextDouble() >= DropLooks.dropChance(trigger, level())) {
            return null
        }
        val series = DropLooks.rollDrop(ownedDropLookIds(), random)
        if (series == null) {
            // Collection complete: convert the drop to SP. Bypasses
            // the daily cap like the evolution bonus: the roll guard
            // has already advanced, so a capped conversion would
            // permanently eat a (possibly guaranteed) drop for +0.
            return DropOutcome(null, earnBypassingCap(50))
        }
        prefs.edit()
            .putStringSet(KEY_OWNED_DROP_LOOKS, ownedDropLookIds() + series.id)
            .apply()
        return DropOutcome(series, 0)
    }

    /** Award SP outside the daily cap (one-time/guaranteed awards). */
    private fun earnBypassingCap(amount: Int): Int {
        if (amount <= 0) return 0
        prefs.edit()
            .putInt(KEY_LIFETIME_SP, lifetimeSp + amount)
            .putInt(KEY_BALANCE_SP, balanceSp + amount)
            .apply()
        return amount
    }

    /** Evolution bonus paid + drop outcomes from [reconcileProgress]. */
    data class ProgressOutcome(val bonusSp: Int, val drops: List<DropOutcome>)

    /**
     * Shared post-earn processing for every earn path: pay any
     * evolution bonus owed, then roll for a drop once per level
     * crossed since [levelBefore] (guaranteed evolution roll
     * for each stage crossed, level-up roll for the rest), in
     * ascending order so the guard advances level by level.
     *
     * Loops (bounded) because a full-collection conversion
     * (+50 SP) or an evolution bonus can itself cross another
     * level/stage, which then earns its own bonus/roll instead
     * of being skipped. A capped-out chain leaves the guard at
     * the last level rolled, and the next call picks the
     * remaining levels up from there.
     */
    fun reconcileProgress(levelBefore: Int): ProgressOutcome {
        var bonusTotal = 0
        val drops = mutableListOf<DropOutcome>()
        val guard = prefs.getInt(KEY_LAST_DROP_LEVEL, 0)
        // Levels above the guard but at/below levelBefore were
        // crossed without rolling (capped chain, or an earn path
        // that skipped processing): roll them now. Guard 0 means
        // no level has rolled yet, so there is no backlog to
        // invent for levels reached before this existed.
        var processedLevel =
            if (guard in 1 until levelBefore) guard else levelBefore
        var iterations = 0
        while (iterations < 10) {
            iterations++
            val bonusStageBefore = prefs.getInt(KEY_LAST_BONUS_STAGE, 0)
            val bonus = reconcileEvolutionBonus()
            bonusTotal += bonus
            val bonusStageAfter = prefs.getInt(KEY_LAST_BONUS_STAGE, 0)
            val evolutionLevels = CompanionLogic.STAGES
                .filter {
                    it.level > 1 &&
                        it.level in (bonusStageBefore + 1)..bonusStageAfter
                }
                .map { it.level }
            // A stage paid retroactively (already passed before
            // this earn) still gets its guaranteed roll.
            for (stageLevel in evolutionLevels.filter { it <= processedLevel }) {
                // advanceGuard=false: a retroactive stage below
                // the current level must not move the guard into
                // 1 until levelBefore, or the next reconcile
                // invents a backlog of level-up rolls for levels
                // crossed long ago.
                rollForDropAt(
                    DropLooks.Trigger.EVOLUTION, stageLevel,
                    advanceGuard = false
                )?.let { drops.add(it) }
            }
            val currentLevel = level()
            var rolledLevel = false
            while (processedLevel < currentLevel) {
                val nextLevel = processedLevel + 1
                val trigger = if (nextLevel in evolutionLevels) {
                    DropLooks.Trigger.EVOLUTION
                } else {
                    DropLooks.Trigger.LEVEL_UP
                }
                rollForDropAt(trigger, nextLevel)?.let { drops.add(it) }
                processedLevel = nextLevel
                rolledLevel = true
            }
            // Done once every crossed level rolled and no bonus
            // is owed; otherwise a conversion/bonus crossed more
            // and the next iteration handles it.
            if (processedLevel >= level() &&
                bonusStageAfter >= stage().level
            ) {
                break
            }
            if (bonus == 0 && !rolledLevel && evolutionLevels.isEmpty()) break
        }
        return ProgressOutcome(bonusTotal, drops)
    }

    /**
     * Customization SP for equipping a drop look, once per look
     * ever (not per day — flipping looks must not farm). Returns
     * SP added, or null if this look already paid. If the daily
     * cap zeroed the award it is not recorded, so equipping again
     * tomorrow can still pay.
     */
    fun awardDropEquipOnce(lookId: String): Int? {
        val awarded = prefs.getStringSet(KEY_DROP_EQUIP_AWARDED, emptySet())
            ?: emptySet()
        if (lookId in awarded) return null
        val requested = CompanionLogic.customizationSp(level())
        // Same cap guard as earnOnceToday: a partial award used to
        // record the once-ever key and lose the remainder forever.
        if (capRemainingToday() < requested) {
            capAtLastEarn = dailyCap()
            return 0
        }
        val added = earn(requested)
        if (added > 0) {
            prefs.edit()
                .putStringSet(KEY_DROP_EQUIP_AWARDED, awarded + lookId)
                .apply()
        }
        return added
    }

    // --- Daily backgrounds (code-generated cosmic variants) ---
    // On by default: background changes every day, picked from the
    // date. Off: the fixed background JP picked, or the look's own
    // gradient if he never picked one. Local prefs only.

    var dailyBackgroundEnabled: Boolean
        get() = prefs.getBoolean(KEY_DAILY_BG_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_DAILY_BG_ENABLED, value).apply()

    var fixedBackgroundId: String?
        get() = prefs.getString(KEY_FIXED_BG_ID, null)
        set(value) = prefs.edit().putString(KEY_FIXED_BG_ID, value).apply()

    /** Background variant to show today, or null for the look gradient. */
    fun currentBackground(today: LocalDate = LocalDate.now()): DailyBackgrounds.Variant? =
        when {
            dailyBackgroundEnabled -> DailyBackgrounds.variantForDate(today)
            fixedBackgroundId != null -> DailyBackgrounds.variantFor(fixedBackgroundId)
            else -> null
        }

    // --- Weekly suggestions: local usage tracking ---
    // Everything is local-only: which apps are opened, when, and which
    // suggestions were applied. No account, no cloud sync. Counts decay
    // once they get large, so old habits fade and the companion keeps up
    // with how the phone is used now.

    var suggestionsEnabled: Boolean
        get() = prefs.getBoolean(KEY_SUGGESTIONS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_SUGGESTIONS_ENABLED, value).apply()

    var suggestionFrequency: String
        get() = prefs.getString(KEY_SUGGESTION_FREQUENCY, Suggestions.DEFAULT_FREQUENCY)
            ?: Suggestions.DEFAULT_FREQUENCY
        set(value) = prefs.edit().putString(KEY_SUGGESTION_FREQUENCY, value).apply()

    /** Record one app launch: counts per app, per time of day, and morning apps. */
    fun recordAppLaunch(packageName: String, label: String, hour: Int = java.time.LocalTime.now().hour) {
        val safeLabel = label.replace(Regex("[=;,]"), " ").trim().take(40)
            .ifEmpty { packageName }
        val apps = parseCountMap(prefs.getString(KEY_USAGE_APPS, null))
        apps[packageName] = (apps[packageName] ?: 0) + 1
        val labels = parseLabelMap(prefs.getString(KEY_USAGE_LABELS, null))
        labels[packageName] = safeLabel
        val morning = parseCountMap(prefs.getString(KEY_USAGE_MORNING, null))
        if (hour in 6..11) morning[packageName] = (morning[packageName] ?: 0) + 1
        val hours = parseCountMap(prefs.getString(KEY_USAGE_HOURS, null))
        val bucket = when (hour) {
            in 6..11 -> "morning"
            in 12..17 -> "afternoon"
            in 18..23 -> "evening"
            else -> "night"
        }
        hours[bucket] = (hours[bucket] ?: 0) + 1

        // Decay every 200 recorded launches, so old habits fade.
        // A persisted counter, not the retained map's sum: once
        // the map was trimmed, its sum stopped growing when JP
        // stopped launching the incumbents, decay never fired
        // again, and no new app could ever break in.
        var launchesSinceDecay =
            prefs.getInt(KEY_USAGE_LAUNCHES_SINCE_DECAY, 0) + 1
        if (launchesSinceDecay >= 200) {
            decayCounts(apps)
            decayCounts(morning)
            decayCounts(hours)
            launchesSinceDecay = 0
        }
        // Keep a wide pool (50), not just the top 10 the
        // suggestions read: trimming to 10 on every launch meant
        // a new app entered at count 1, ranked below the
        // incumbents, and was trimmed before its count could
        // ever accumulate — topApps froze to old habits forever.
        // Morning keeps its own pool for the same reason (the
        // real morning app must not be erased by all-day apps).
        // Always retain the just-launched app through the trim:
        // with 50 incumbents at count >=1, a new app entered at
        // count 1, ranked last on the stable sort, and was
        // trimmed on every launch — it could never accumulate
        // no matter how often JP opened it.
        fun trimPool(map: Map<String, Int>): Map<String, Int> {
            val sorted = map.entries.sortedByDescending { it.value }
            val kept = sorted.take(50).toMutableList()
            if (kept.none { it.key == packageName }) {
                map[packageName]?.let { count ->
                    if (kept.size >= 50) kept.removeAt(kept.lastIndex)
                    kept.add(
                        java.util.AbstractMap.SimpleEntry(packageName, count)
                    )
                }
            }
            return kept.associate { it.key to it.value }
        }
        val trimmed = trimPool(apps)
        val morningTrimmed = trimPool(morning)
        prefs.edit()
            .putInt(KEY_USAGE_LAUNCHES_SINCE_DECAY, launchesSinceDecay)
            .putString(KEY_USAGE_APPS, encodeCountMap(trimmed))
            .putString(
                KEY_USAGE_LABELS,
                encodeLabelMap(
                    labels.filterKeys { it in trimmed || it in morningTrimmed }
                )
            )
            .putString(KEY_USAGE_MORNING, encodeCountMap(morningTrimmed))
            .putString(KEY_USAGE_HOURS, encodeCountMap(hours))
            .apply()
    }

    private fun decayCounts(map: MutableMap<String, Int>) {
        val halved = map.mapValues { it.value / 2 }.filterValues { it > 0 }
        map.clear()
        map.putAll(halved)
    }

    private fun parseCountMap(raw: String?): MutableMap<String, Int> {
        val map = mutableMapOf<String, Int>()
        raw?.split(";")?.forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) {
                val value = part.substring(eq + 1).toIntOrNull()
                if (value != null && value > 0) map[part.substring(0, eq)] = value
            }
        }
        return map
    }

    private fun encodeCountMap(map: Map<String, Int>): String =
        map.entries.joinToString(";") { "${it.key}=${it.value}" }

    private fun parseLabelMap(raw: String?): MutableMap<String, String> {
        val map = mutableMapOf<String, String>()
        raw?.split(";")?.forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) map[part.substring(0, eq)] = part.substring(eq + 1)
        }
        return map
    }

    private fun encodeLabelMap(map: Map<String, String>): String =
        map.entries.joinToString(";") { "${it.key}=${it.value}" }

    /** Most-launched apps, as (packageName, label) pairs, most first. */
    fun topApps(limit: Int = 5): List<Pair<String, String>> {
        val apps = parseCountMap(prefs.getString(KEY_USAGE_APPS, null))
        val labels = parseLabelMap(prefs.getString(KEY_USAGE_LABELS, null))
        return apps.entries.sortedByDescending { it.value }.take(limit)
            .map { it.key to (labels[it.key] ?: it.key) }
    }

    /** Most-launched app between 6am and noon, or null if none yet. */
    fun morningApp(): Pair<String, String>? {
        val morning = parseCountMap(prefs.getString(KEY_USAGE_MORNING, null))
        val labels = parseLabelMap(prefs.getString(KEY_USAGE_LABELS, null))
        val top = morning.entries.maxByOrNull { it.value } ?: return null
        return top.key to (labels[top.key] ?: top.key)
    }

    /** Recorded morning launches (6am-noon) for one app. */
    fun morningLaunchCount(packageName: String): Int =
        parseCountMap(prefs.getString(KEY_USAGE_MORNING, null))[packageName] ?: 0

    /** Recorded launches (all day) for one app. */
    fun launchCount(packageName: String): Int =
        parseCountMap(prefs.getString(KEY_USAGE_APPS, null))[packageName] ?: 0

    /** "morning", "afternoon", "evening" or "night" — whichever has the most launches. */
    fun busiestTimeOfDay(): String? {
        // Require a real sample: one 7pm launch ever used to make
        // "evening" the busiest time and trigger a suggestion
        // claiming heavy evening use.
        val top = parseCountMap(prefs.getString(KEY_USAGE_HOURS, null))
            .entries.maxByOrNull { it.value } ?: return null
        return if (top.value >= 5) top.key else null
    }

    fun totalLaunches(): Int =
        parseCountMap(prefs.getString(KEY_USAGE_APPS, null)).values.sum()

    // --- Dock pins (a suggestion can offer an app a dock spot) ---

    fun dockPins(): List<String> =
        prefs.getString(KEY_DOCK_PINS, "")?.split(",")?.filter { it.isNotBlank() }
            ?: emptyList()

    fun pinToDock(packageName: String) {
        val updated = (listOf(packageName) + dockPins()).distinct().take(4)
        prefs.edit().putString(KEY_DOCK_PINS, updated.joinToString(",")).apply()
    }

    fun isDockPinned(packageName: String): Boolean = dockPins().contains(packageName)

    /** Remove a dock pin by hand (long-press a dock app). */
    fun removeDockPin(packageName: String) {
        prefs.edit()
            .putString(KEY_DOCK_PINS, (dockPins() - packageName).joinToString(","))
            .apply()
    }

    /**
     * Drop pins for apps that are no longer installed. Dead pins
     * used to keep occupying slots, so the dock looked 3-pinned
     * while the next pin evicted the oldest live pin.
     */
    fun pruneDockPins(installedPackages: Set<String>) {
        val pins = dockPins()
        val live = pins.filter { it in installedPackages }
        if (live.size != pins.size) {
            prefs.edit().putString(KEY_DOCK_PINS, live.joinToString(",")).apply()
        }
    }

    // --- App folders (colored, like JP's phone layout) ---
    // Assignments and custom/renamed folders are local-only prefs;
    // existing SP/level data is untouched.

    /** packageName -> folderId for apps JP put (or accepted) into a folder. */
    fun folderAssignments(): Map<String, String> =
        (prefs.getString(KEY_FOLDER_ASSIGNMENTS, "") ?: "")
            .split(";").filter { it.contains("=") }
            .associate { it.substringBefore("=") to it.substringAfter("=") }

    fun folderOf(packageName: String): String? = folderAssignments()[packageName]

    fun assignToFolder(packageName: String, folderId: String) {
        val updated = folderAssignments() + (packageName to folderId)
        prefs.edit().putString(
            KEY_FOLDER_ASSIGNMENTS,
            updated.entries.joinToString(";") { "${it.key}=${it.value}" }
        ).apply()
    }

    fun removeFromFolder(packageName: String) {
        val updated = folderAssignments() - packageName
        prefs.edit().putString(
            KEY_FOLDER_ASSIGNMENTS,
            updated.entries.joinToString(";") { "${it.key}=${it.value}" }
        ).apply()
    }

    /** All folders: defaults, with JP's renames/custom folders merged in. */
    fun folders(): List<Folders.Folder> {
        val custom = (prefs.getString(KEY_CUSTOM_FOLDERS, "") ?: "")
            .split(";").filter { it.count { c -> c == '|' } >= 2 }
            .map {
                val parts = it.split("|")
                Folders.Folder(
                    parts[0], parts[1],
                    if (parts[2].matches(Regex("#[0-9A-Fa-f]{6}"))) parts[2]
                    else "#5D6D7E"
                )
            }
        val byId = (Folders.DEFAULTS + custom).associateBy { it.id }
        val order = Folders.DEFAULTS.map { it.id } +
            custom.map { it.id }.filter { id -> Folders.DEFAULTS.none { it.id == id } }
        return order.mapNotNull { byId[it] }
    }

    fun saveFolder(folder: Folders.Folder) {
        // Names/colors are stored delimiter-separated; strip the
        // delimiters so a name like "Fun;Games|2" cannot corrupt
        // the folder list (which would orphan its apps).
        val safe = folder.copy(
            name = folder.name.replace(Regex("[;|=]"), " ").trim()
                .ifEmpty { "Folder" },
            colorHex = if (folder.colorHex.matches(Regex("#[0-9A-Fa-f]{6}")))
                folder.colorHex else "#5D6D7E"
        )
        val custom = folders().filter { it.id == safe.id || it !in Folders.DEFAULTS }
            .associateBy { it.id } + (safe.id to safe)
        // Keep only folders that differ from (or aren't) defaults.
        val toStore = custom.values.filter { f ->
            Folders.DEFAULTS.firstOrNull { it.id == f.id } != f
        }
        prefs.edit().putString(
            KEY_CUSTOM_FOLDERS,
            toStore.joinToString(";") { "${it.id}|${it.name}|${it.colorHex}" }
        ).apply()
    }

    /** Folder name as it will actually be stored (delimiters stripped). */
    fun cleanFolderName(name: String): String =
        name.replace(Regex("[;|=]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            // Trim again after truncating: "<39 chars> x" used to
            // clean to "<39 chars> ", slip past the duplicate-name
            // check, then store trimmed as a duplicate (and pay
            // rename SP for a no-op).
            .take(40)
            .trim()

    /** True if another folder already uses this name (any case). */
    fun folderNameTaken(name: String, exceptId: String? = null): Boolean =
        folders().any { it.id != exceptId && it.name.equals(name, ignoreCase = true) }

    /**
     * Delete a custom folder; its apps go back to loose. Default
     * folders cannot be deleted (they are rebuilt from DEFAULTS).
     * Returns false for a default/unknown folder.
     */
    fun deleteFolder(folderId: String): Boolean {
        if (Folders.DEFAULTS.any { it.id == folderId }) return false
        if (folders().none { it.id == folderId }) return false
        val toStore = folders()
            .filter { it.id != folderId && it !in Folders.DEFAULTS }
        val assignments = folderAssignments().filterValues { it != folderId }
        // A deleted folder must not linger as a dead pin on a
        // custom home page.
        val pages = customPages().map { page ->
            page.copy(items = page.items - HomePages.folderItem(folderId))
        }
        prefs.edit()
            .putString(
                KEY_CUSTOM_FOLDERS,
                toStore.joinToString(";") { "${it.id}|${it.name}|${it.colorHex}" }
            )
            .putString(
                KEY_FOLDER_ASSIGNMENTS,
                assignments.entries.joinToString(";") { "${it.key}=${it.value}" }
            )
            .putString(KEY_HOME_CUSTOM_PAGES, HomePages.encode(pages))
            .apply()
        return true
    }

    /** Apps JP dismissed a folder suggestion for — never nagged again. */
    fun dismissedFolderSuggestions(): Set<String> =
        prefs.getStringSet(KEY_DISMISSED_FOLDER_SUGGESTIONS, emptySet()) ?: emptySet()


    // --- Swipeable home pages ---
    // Presentation only: folder assignments and app data are
    // untouched, so turning pages off restores the old single
    // scrolling home exactly. Corrupt page data decodes to the
    // default folders + all-apps pair (see HomePages.decode).

    /** Pages on (default) or the old single-scroll home. */
    var homePagesEnabled: Boolean
        get() = prefs.getBoolean(KEY_HOME_PAGES_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_HOME_PAGES_ENABLED, value).apply()

    /** Page shown first on a cold start: home / all-apps / custom id. */
    var homeStartPageKey: String
        get() = prefs.getString(KEY_HOME_START_PAGE, HomePages.KEY_HOME)
            ?: HomePages.KEY_HOME
        set(value) = prefs.edit().putString(KEY_HOME_START_PAGE, value).apply()

    fun customPages(): List<HomePages.CustomPage> =
        HomePages.decode(prefs.getString(KEY_HOME_CUSTOM_PAGES, null))

    private fun saveCustomPages(pages: List<HomePages.CustomPage>) {
        prefs.edit()
            .putString(KEY_HOME_CUSTOM_PAGES, HomePages.encode(pages))
            .apply()
    }

    /** Add a custom page, or null when already at the page cap. */
    fun addCustomPage(name: String): HomePages.CustomPage? {
        val pages = customPages()
        if (pages.size >= HomePages.MAX_CUSTOM_PAGES) return null
        val page = HomePages.CustomPage(
            id = "page-" + System.currentTimeMillis(),
            name = HomePages.cleanName(name).ifEmpty { "Page ${pages.size + 3}" }
        )
        saveCustomPages(pages + page)
        return page
    }

    fun removeCustomPage(pageId: String): Boolean {
        val pages = customPages()
        if (pages.none { it.id == pageId }) return false
        saveCustomPages(pages.filter { it.id != pageId })
        if (homeStartPageKey == pageId) homeStartPageKey = HomePages.KEY_HOME
        return true
    }

    fun renameCustomPage(pageId: String, name: String): Boolean {
        val clean = HomePages.cleanName(name)
        if (clean.isEmpty()) return false
        val pages = customPages()
        if (pages.none { it.id == pageId }) return false
        saveCustomPages(pages.map {
            if (it.id == pageId) it.copy(name = clean) else it
        })
        return true
    }

    /** Move a custom page one slot earlier/later among custom pages. */
    fun moveCustomPage(pageId: String, delta: Int): Boolean {
        val pages = customPages().toMutableList()
        val from = pages.indexOfFirst { it.id == pageId }
        val to = from + delta
        if (from < 0 || to !in pages.indices) return false
        val page = pages.removeAt(from)
        pages.add(to, page)
        saveCustomPages(pages)
        return true
    }

    /** Pin an app/folder item to a custom page. True if it changed. */
    fun pinToPage(pageId: String, item: String): Boolean {
        val pages = customPages()
        val page = pages.firstOrNull { it.id == pageId } ?: return false
        if (item in page.items) return false
        saveCustomPages(pages.map {
            if (it.id == pageId) it.copy(items = it.items + item) else it
        })
        return true
    }

    /** Remove a pinned item from a custom page. True if it changed. */
    fun removeFromPage(pageId: String, item: String): Boolean {
        val pages = customPages()
        val page = pages.firstOrNull { it.id == pageId } ?: return false
        if (item !in page.items) return false
        saveCustomPages(pages.map {
            if (it.id == pageId) it.copy(items = it.items - item) else it
        })
        return true
    }

    /**
     * Drop page pins for apps/folders that no longer exist.
     * Dead pins rendered nothing and could not be removed (the
     * remove option lives on the pin's tile), yet Settings still
     * counted them. Same tradeoff as pruneDockPins: a
     * temporarily disabled app loses its pin.
     */
    fun pruneDeadPagePins(
        installedPackages: Set<String>,
        folderIds: Set<String>
    ) {
        val pages = customPages()
        val pruned = pages.map { page ->
            page.copy(items = page.items.filter { item ->
                when {
                    item.startsWith("app:") ->
                        item.removePrefix("app:") in installedPackages
                    item.startsWith("folder:") ->
                        item.removePrefix("folder:") in folderIds
                    else -> false
                }
            })
        }
        if (pruned != pages) saveCustomPages(pruned)
    }

    // --- Home-page widgets ---
    // Placements only (page, AppWidgetHost id, provider, size);
    // MainActivity owns the host and deletes ids it removes.
    // Corrupt data decodes to no widgets (see HomeWidgets).

    fun widgetPlacements(): List<HomeWidgets.Placement> =
        HomeWidgets.decode(prefs.getString(KEY_HOME_WIDGETS, null))

    private fun saveWidgetPlacements(
        placements: List<HomeWidgets.Placement>
    ) {
        prefs.edit()
            .putString(KEY_HOME_WIDGETS, HomeWidgets.encode(placements))
            .apply()
    }

    /** Add a placement. False if it does not fit on its page. */
    fun addWidgetPlacement(placement: HomeWidgets.Placement): Boolean {
        val existing = widgetPlacements()
        if (existing.any { it.appWidgetId == placement.appWidgetId }) {
            return false
        }
        if (!HomeWidgets.fits(existing, placement)) return false
        saveWidgetPlacements(existing + placement)
        return true
    }

    fun removeWidgetPlacement(appWidgetId: Int): Boolean {
        val existing = widgetPlacements()
        if (existing.none { it.appWidgetId == appWidgetId }) return false
        saveWidgetPlacements(
            existing.filter { it.appWidgetId != appWidgetId }
        )
        return true
    }

    /** Resize a placed widget. False if unknown or over page cap. */
    fun resizeWidgetPlacement(
        appWidgetId: Int,
        widthCells: Int,
        heightCells: Int
    ): Boolean {
        val existing = widgetPlacements()
        val current = existing.firstOrNull {
            it.appWidgetId == appWidgetId
        } ?: return false
        val resized = current.copy(
            widthCells = HomeWidgets.cleanCells(widthCells),
            heightCells = HomeWidgets.cleanCells(heightCells)
        )
        if (!HomeWidgets.fits(existing, resized)) return false
        saveWidgetPlacements(existing.map {
            if (it.appWidgetId == appWidgetId) resized else it
        })
        return true
    }

    /**
     * A widget add in flight (bind/configure screens showing),
     * persisted so process death mid-flow can still finish or
     * clean up the allocated id. Stored as one encoded placement.
     */
    var pendingWidget: HomeWidgets.Placement?
        get() = HomeWidgets.decode(
            prefs.getString(KEY_PENDING_WIDGET, null)
        ).firstOrNull()
        set(value) {
            val editor = prefs.edit()
            if (value == null) {
                editor.remove(KEY_PENDING_WIDGET)
            } else {
                editor.putString(
                    KEY_PENDING_WIDGET,
                    HomeWidgets.encode(listOf(value))
                )
            }
            // commit, not apply: process death right after setting
            // pending must not lose the only record of the
            // allocated widget id.
            editor.commit()
        }

    // --- Per-stage companion avatars ---
    // Auto-applied default per evolution stage; JP can override any
    // unlocked stage's style/color. Stored stageName -> "style|color".

    fun avatarFor(stageName: String): CompanionAvatars.Avatar {
        val saved = prefs.getString(KEY_STAGE_AVATARS, "") ?: ""
        val entry = saved.split(";").firstOrNull { it.startsWith("$stageName=") }
            ?.substringAfter("=")
        if (entry != null && entry.contains("|")) {
            val color = entry.substringAfter("|")
            return CompanionAvatars.Avatar(
                entry.substringBefore("|"),
                if (color.matches(Regex("#[0-9A-Fa-f]{6}"))) color
                else CompanionAvatars.defaultFor(stageName).colorHex
            )
        }
        return CompanionAvatars.defaultFor(stageName)
    }

    fun saveAvatar(stageName: String, avatar: CompanionAvatars.Avatar) {
        val existing = (prefs.getString(KEY_STAGE_AVATARS, "") ?: "")
            .split(";").filter { it.isNotBlank() && !it.startsWith("$stageName=") }
        val updated = existing + "$stageName=${avatar.styleId}|${avatar.colorHex}"
        prefs.edit().putString(KEY_STAGE_AVATARS, updated.joinToString(";")).apply()
    }

    // --- Avatar customization (per stage, layered on style/color) ---
    // Stored stageName -> AvatarCustomization.Customization.encode().
    // No entry = migrated default from the saved style+color, so
    // existing avatars render unchanged until JP customizes.

    /**
     * Premium avatar pack entitlement. Always false for now: there
     * is no payment code yet ($0 rule). A future paid pack only has
     * to set KEY_PREMIUM_AVATAR_PACK once billing verifies a
     * purchase; every premium option in AvatarCustomization then
     * unlocks with no other code change.
     */
    fun premiumAvatarPackUnlocked(): Boolean =
        prefs.getBoolean(KEY_PREMIUM_AVATAR_PACK, false)

    fun avatarCustomizationFor(stageName: String): AvatarCustomization.Customization {
        val fallback = AvatarCustomization.defaultFor(stageName, avatarFor(stageName))
        val saved = prefs.getString(KEY_AVATAR_CUSTOMIZATION, "") ?: ""
        val entry = saved.split(";").firstOrNull { it.startsWith("$stageName=") }
            ?.substringAfter("=")
        val decoded = AvatarCustomization.decode(entry, fallback)
        // Locked premium choices never render without entitlement
        // (e.g. corrupt/legacy prefs); fall back per-field.
        // Normalized last, so a stripped premium palette falls
        // back to classic with its color intact, while a free
        // non-classic palette drops the invisible classic color.
        val stripped = if (premiumAvatarPackUnlocked()) decoded
            else AvatarCustomization.withoutPremium(decoded, fallback)
        return stripped.normalized()
    }

    fun saveAvatarCustomization(
        stageName: String,
        customIn: AvatarCustomization.Customization
    ) {
        // Single normalization point: the classic color is only
        // stored under the classic palette (see normalized()).
        val custom = customIn.normalized()
        val existing = (prefs.getString(KEY_AVATAR_CUSTOMIZATION, "") ?: "")
            .split(";").filter { it.isNotBlank() && !it.startsWith("$stageName=") }
        val updated = existing + "$stageName=${custom.encode()}"
        prefs.edit()
            .putString(KEY_AVATAR_CUSTOMIZATION, updated.joinToString(";"))
            .apply()
        // Keep the legacy style/color in sync so older dialogs,
        // labels, and a downgrade still show the right avatar.
        val palette = AvatarCustomization.paletteFor(custom.paletteId)
        saveAvatar(
            stageName,
            CompanionAvatars.Avatar(
                custom.crestId,
                if (custom.paletteId == "classic") custom.colorHex
                else palette.primaryHex
            )
        )
    }

    /**
     * Folder suggestion last put in the panel, as "date|package".
     * An ignored one (shown on an earlier day, still pending)
     * yields the panel to a plain hint for a day instead of
     * starving hints forever; it returns the day after.
     */
    fun folderSuggestionShown(): Pair<String, String>? {
        val raw = prefs.getString(KEY_FOLDER_SUGGESTION_SHOWN, null)
            ?: return null
        val parts = raw.split("|", limit = 2)
        return if (parts.size == 2) parts[0] to parts[1] else null
    }

    fun markFolderSuggestionShown(packageName: String) {
        prefs.edit().putString(
            KEY_FOLDER_SUGGESTION_SHOWN,
            "${LocalDate.now()}|$packageName"
        ).apply()
    }

    fun clearFolderSuggestionShown() {
        prefs.edit().remove(KEY_FOLDER_SUGGESTION_SHOWN).apply()
    }

    /**
     * Folder suggestion that yielded the panel to a plain hint
     * today, as "date|package". Clearing the shown marker alone
     * let the very next panel refresh (every resume) re-mark and
     * re-show it the same day, so the yield lasted one refresh
     * instead of the day.
     */
    fun folderSuggestionYielded(): Pair<String, String>? {
        val raw = prefs.getString(KEY_FOLDER_SUGGESTION_YIELDED, null)
            ?: return null
        val parts = raw.split("|", limit = 2)
        return if (parts.size == 2) parts[0] to parts[1] else null
    }

    fun markFolderSuggestionYielded(packageName: String) {
        prefs.edit().putString(
            KEY_FOLDER_SUGGESTION_YIELDED,
            "${LocalDate.now()}|$packageName"
        ).apply()
    }

    fun dismissFolderSuggestion(packageName: String) {
        prefs.edit().putStringSet(
            KEY_DISMISSED_FOLDER_SUGGESTIONS,
            dismissedFolderSuggestions() + packageName
        ).apply()
    }

    // --- Suggestion history (so the companion never nags the same one) ---

    fun appliedSuggestionIds(): Set<String> =
        prefs.getStringSet(KEY_APPLIED_SUGGESTIONS, emptySet()) ?: emptySet()

    fun recordSuggestionApplied(id: String) {
        val updated = appliedSuggestionIds().toMutableSet().apply { add(id) }
        prefs.edit().putStringSet(KEY_APPLIED_SUGGESTIONS, updated).apply()
    }

    /** Suggestions JP dismissed — never offered again (info-only exempt). */
    fun dismissedSuggestionIds(): Set<String> =
        prefs.getStringSet(KEY_DISMISSED_SUGGESTIONS, emptySet()) ?: emptySet()

    fun recordSuggestionDismissed(id: String) {
        val updated = dismissedSuggestionIds().toMutableSet().apply { add(id) }
        prefs.edit().putStringSet(KEY_DISMISSED_SUGGESTIONS, updated).apply()
    }

    fun lastSuggestionId(): String? = prefs.getString(KEY_LAST_SUGGESTION_ID, null)

    fun lastSuggestionDate(): String? = prefs.getString(KEY_LAST_SUGGESTION_DATE, null)

    fun markSuggestionShown(id: String, today: String = LocalDate.now().toString()) {
        prefs.edit()
            .putString(KEY_LAST_SUGGESTION_ID, id)
            .putString(KEY_LAST_SUGGESTION_DATE, today)
            .apply()
    }

    fun suggestionShownToday(today: String = LocalDate.now().toString()): Boolean {
        val last = lastSuggestionDate() ?: return false
        // >= so a future record (clock moved back) is not overwritten.
        return last >= today
    }

    /** A suggestion is due today: enabled, a due day for the frequency, not shown yet. */
    fun canShowSuggestion(today: LocalDate = LocalDate.now()): Boolean =
        suggestionsEnabled &&
            Suggestions.dueToday(suggestionFrequency, today) &&
            !suggestionShownToday(today.toString())

    companion object {
        private const val PREFS_NAME = "companion"
        private const val KEY_LIFETIME_SP = "lifetime_sp"
        private const val KEY_BALANCE_SP = "balance_sp"
        private const val KEY_STREAK_DAYS = "streak_days"
        private const val KEY_CURRENT_FONT = "current_font"
        private const val KEY_CURRENT_ICON = "current_icon"
        private const val KEY_CURRENT_LAYOUT = "current_layout"
        private const val KEY_CURRENT_THEME = "current_theme"
        private const val KEY_UNLOCKED_ITEMS = "unlocked_items"
        private const val KEY_EARN_DATE = "earn_date"
        private const val KEY_EARNED_TODAY = "earned_today"
        private const val KEY_LAST_CHECKIN = "last_checkin"
        private const val KEY_LAST_HINT_DATE = "last_hint_date"
        private const val KEY_HINT_COUNT_DATE = "hint_count_date"
        private const val KEY_HINT_COUNT = "hint_count"
        private const val KEY_LAST_BONUS_STAGE = "last_bonus_stage"
        private const val KEY_ROTATION_ENABLED = "rotation_enabled"
        private const val KEY_ROTATION_INTERVAL_DAYS = "rotation_interval_days"
        private const val KEY_CURRENT_LOOK = "current_look"
        private const val KEY_GOLD_DEFAULT_APPLIED = "gold_default_applied"
        private const val KEY_LAST_ROTATION_DATE = "last_rotation_date"
        private const val KEY_LAST_AUTO_ROTATION_DATE = "last_auto_rotation_date"
        private const val KEY_LAST_AUTO_ROTATION_LOOK = "last_auto_rotation_look"
        private const val KEY_DAILY_BG_ENABLED = "daily_bg_enabled"
        private const val KEY_FIXED_BG_ID = "fixed_bg_id"
        private const val KEY_STAGE_AVATARS = "stage_avatars"
        private const val KEY_AVATAR_CUSTOMIZATION = "avatar_customization"
        private const val KEY_PREMIUM_AVATAR_PACK = "premium_avatar_pack_unlocked"
        private const val KEY_FOLDER_ASSIGNMENTS = "folder_assignments"
        private const val KEY_CUSTOM_FOLDERS = "custom_folders"
        private const val KEY_DISMISSED_FOLDER_SUGGESTIONS = "dismissed_folder_suggestions"
        private const val KEY_FOLDER_SUGGESTION_SHOWN = "folder_suggestion_shown"
        private const val KEY_FOLDER_SUGGESTION_YIELDED =
            "folder_suggestion_yielded"
        private const val KEY_SUGGESTIONS_ENABLED = "suggestions_enabled"
        private const val KEY_SUGGESTION_FREQUENCY = "suggestion_frequency"
        private const val KEY_USAGE_APPS = "usage_apps"
        private const val KEY_USAGE_LABELS = "usage_labels"
        private const val KEY_USAGE_MORNING = "usage_morning"
        private const val KEY_USAGE_HOURS = "usage_hours"
        private const val KEY_USAGE_LAUNCHES_SINCE_DECAY =
            "usage_launches_since_decay"
        private const val KEY_DOCK_PINS = "dock_pins"
        private const val KEY_APPLIED_SUGGESTIONS = "applied_suggestions"
        private const val KEY_LAST_SUGGESTION_ID = "last_suggestion_id"
        private const val KEY_LAST_SUGGESTION_DATE = "last_suggestion_date"
        private const val KEY_AWARDED_DATE = "awarded_date"
        private const val KEY_AWARDED_KEYS = "awarded_keys"
        private const val KEY_DISMISSED_SUGGESTIONS = "dismissed_suggestions"
        private const val KEY_OWNED_DROP_LOOKS = "owned_drop_looks"
        private const val KEY_LAST_DROP_ROLL_DATE = "last_drop_roll_date"
        private const val KEY_LAST_DROP_LEVEL = "last_drop_level"
        private const val KEY_DROP_EQUIP_AWARDED = "drop_equip_awarded"
        private const val KEY_HOME_PAGES_ENABLED = "home_pages_enabled"
        private const val KEY_HOME_CUSTOM_PAGES = "home_custom_pages"
        private const val KEY_HOME_START_PAGE = "home_start_page"
        private const val KEY_HOME_WIDGETS = "home_widgets"
        private const val KEY_PENDING_WIDGET = "pending_widget"
    }
}
