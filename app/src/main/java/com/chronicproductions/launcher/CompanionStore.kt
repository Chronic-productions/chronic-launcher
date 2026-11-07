package com.chronicproductions.launcher

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate
import java.time.temporal.ChronoUnit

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

    private fun unlock(itemId: String) {
        val updated = unlockedItems().toMutableSet().apply { add(itemId) }
        prefs.edit().putStringSet(KEY_UNLOCKED_ITEMS, updated).apply()
    }

    /**
     * Earn SP, respecting the 50 SP daily cap. Returns the SP actually added.
     * Level-up bonuses bypass the cap (see [awardLevelUpBonus]).
     */
    fun earn(amount: Int, today: String = LocalDate.now().toString()): Int {
        val earnedToday = if (prefs.getString(KEY_EARN_DATE, "") == today) {
            prefs.getInt(KEY_EARNED_TODAY, 0)
        } else {
            0
        }
        val room = (Companion.DAILY_EARN_CAP - earnedToday).coerceAtLeast(0)
        val added = amount.coerceAtMost(room)
        if (added > 0) {
            lifetimeSp += added
            balanceSp += added
            prefs.edit()
                .putString(KEY_EARN_DATE, today)
                .putInt(KEY_EARNED_TODAY, earnedToday + added)
                .apply()
        }
        return added
    }

    /**
     * Level-up bonus (+50 SP). Bypasses the daily cap.
     * Awarded once per evolution stage reached.
     */
    fun awardLevelUpBonus(stageLevel: Int): Boolean {
        val lastAwarded = prefs.getInt(KEY_LAST_BONUS_STAGE, 0)
        if (stageLevel <= lastAwarded) return false
        lifetimeSp += Companion.SP_LEVEL_UP_BONUS
        balanceSp += Companion.SP_LEVEL_UP_BONUS
        prefs.edit().putInt(KEY_LAST_BONUS_STAGE, stageLevel).apply()
        return true
    }

    /** Spend SP on an unlock. Spending never lowers your level. */
    fun spend(type: Companion.UnlockType, itemId: String): Boolean {
        val cost = Companion.costOf(type)
        if (isUnlocked(itemId) || balanceSp < cost) return false
        balanceSp -= cost
        unlock(itemId)
        return true
    }

    /**
     * Daily check-in: +5 SP the first time the launcher opens each day.
     * Updates the streak; a 7-day streak pays a +25 SP bonus.
     * Returns SP earned (0 if already checked in today).
     */
    fun dailyCheckIn(today: LocalDate = LocalDate.now()): Int {
        val todayStr = today.toString()
        val last = prefs.getString(KEY_LAST_CHECKIN, null)?.let(LocalDate::parse)
        if (last == today) return 0
        streakDays = when {
            last == null -> 1
            last == today.minusDays(1) -> streakDays + 1
            else -> 1
        }
        prefs.edit().putString(KEY_LAST_CHECKIN, todayStr).apply()
        var earned = earn(Companion.SP_DAILY_CHECKIN, todayStr)
        if (streakDays % Companion.STREAK_BONUS_DAYS == 0) {
            earned += earn(Companion.SP_STREAK_BONUS, todayStr)
        }
        return earned
    }

    /** Max one hint per day (levels 1-9 per the pack; Zenith proactive max one per day too). */
    fun canShowHint(today: String = LocalDate.now().toString()): Boolean =
        prefs.getString(KEY_LAST_HINT_DATE, null) != today

    fun markHintShown(today: String = LocalDate.now().toString()) {
        prefs.edit().putString(KEY_LAST_HINT_DATE, today).apply()
    }

    // --- Automatic look rotation (the companion changes icons + background on its own) ---
    var rotationEnabled: Boolean
        get() = prefs.getBoolean(KEY_ROTATION_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_ROTATION_ENABLED, value).apply()

    var rotationIntervalDays: Int
        get() = prefs.getInt(KEY_ROTATION_INTERVAL_DAYS, ThemeRotation.DEFAULT_INTERVAL_DAYS)
            .let { if (it in ThemeRotation.INTERVAL_OPTIONS_DAYS) it else ThemeRotation.DEFAULT_INTERVAL_DAYS }
        set(value) = prefs.edit().putInt(KEY_ROTATION_INTERVAL_DAYS, value).apply()

    var currentLookId: String
        get() = prefs.getString(KEY_CURRENT_LOOK, ThemeRotation.DEFAULT_LOOK_ID)
            ?: ThemeRotation.DEFAULT_LOOK_ID
        private set(value) = prefs.edit().putString(KEY_CURRENT_LOOK, value).apply()

    var lastRotationDate: String?
        get() = prefs.getString(KEY_LAST_ROTATION_DATE, null)
        private set(value) = prefs.edit().putString(KEY_LAST_ROTATION_DATE, value).apply()

    fun currentLook(): ThemeRotation.LookTheme = ThemeRotation.lookFor(currentLookId)

    /** True if the companion rotated the look today (so MainActivity can announce it). */
    fun rotatedToday(today: LocalDate = LocalDate.now()): Boolean =
        lastRotationDate == today.toString()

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
        val next = ThemeRotation.nextLook(currentLookId)
        currentLookId = next.id
        lastRotationDate = today.toString()
        return next
    }

    /** Change the look right now. Free — rotation never costs SP. */
    fun rotateNow(today: LocalDate = LocalDate.now()): ThemeRotation.LookTheme {
        val next = ThemeRotation.nextLook(currentLookId)
        currentLookId = next.id
        lastRotationDate = today.toString()
        return next
    }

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
        private const val KEY_LAST_BONUS_STAGE = "last_bonus_stage"
        private const val KEY_ROTATION_ENABLED = "rotation_enabled"
        private const val KEY_ROTATION_INTERVAL_DAYS = "rotation_interval_days"
        private const val KEY_CURRENT_LOOK = "current_look"
        private const val KEY_LAST_ROTATION_DATE = "last_rotation_date"
    }
}
