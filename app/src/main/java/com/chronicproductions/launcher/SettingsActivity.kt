package com.chronicproductions.launcher

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * Settings and hints screen: current setup, unlock shop (spend SP),
 * automatic look rotation (the AI companion changes icons and
 * background themes on its own every few days), weekly suggestions
 * (little subtle hints through the week, based on how the phone is
 * used — suggestions only, you confirm before one is applied), and
 * the font/icon customization hints from the starter pack.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var store: CompanionStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        store = CompanionStore(this)

        refreshShop()
        setupRotationControls()
        setupSuggestionControls()

        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }
        setupShopButton(R.id.buyFontButton, Companion.UnlockType.FONT_PACK, "font-pack")
        setupShopButton(R.id.buyIconButton, Companion.UnlockType.ICON_PACK, "icon-pack")
        setupShopButton(R.id.buyLayoutButton, Companion.UnlockType.LAYOUT, "layout-pack")
        setupShopButton(R.id.buyThemeButton, Companion.UnlockType.THEME, "theme-pack")
    }

    private fun setupShopButton(buttonId: Int, type: Companion.UnlockType, itemId: String) {
        findViewById<Button>(buttonId).setOnClickListener {
            if (store.spend(type, itemId)) {
                Toast.makeText(this, "Unlocked! -${Companion.costOf(type)} SP", Toast.LENGTH_SHORT).show()
                // Making a customization change earns SP (+15 from level 45).
                store.earn(Companion.customizationSp(store.level()))
            } else {
                Toast.makeText(this, "Not enough SP yet, or already owned", Toast.LENGTH_SHORT).show()
            }
            refreshShop()
        }
    }

    /**
     * Companion upgrades: cosmetic unlocks that open at set levels
     * on the way to 99 and are bought with balance SP, in the same
     * style as the font/icon/layout/theme packs above. Locked ones
     * show the level they need; owned ones say so.
     */
    private fun refreshUpgrades() {
        val level = store.level()
        val nextStage = Companion.nextStage(store.lifetimeSp)
        val nextPerk = Companion.nextPerk(level)
        findViewById<TextView>(R.id.upgradesStatus).text = when {
            level >= Companion.MAX_LEVEL ->
                "Level ${Companion.MAX_LEVEL} Zenith — every upgrade is open."
            nextStage != null && nextPerk != null ->
                "Next evolution: ${nextStage.name} at Level ${nextStage.level} " +
                    "(${Companion.spToNextStage(store.lifetimeSp)} SP to go). " +
                    "Next perk: ${nextPerk.name} at Level ${nextPerk.level} — ${nextPerk.description}"
            nextStage != null ->
                "Next evolution: ${nextStage.name} at Level ${nextStage.level} " +
                    "(${Companion.spToNextStage(store.lifetimeSp)} SP to go)."
            else -> ""
        }

        val container = findViewById<LinearLayout>(R.id.upgradesContainer)
        container.removeAllViews()
        for (upgrade in Companion.UPGRADES) {
            val owned = store.isUnlocked(upgrade.id)
            val label = TextView(this).apply {
                text = "${upgrade.name} — ${upgrade.description}"
                setTextColor(getColor(R.color.text_secondary))
                textSize = 14f
                setPadding(0, 12, 0, 0)
            }
            container.addView(label)
            val button = Button(this).apply {
                text = when {
                    owned -> "${upgrade.name} — owned"
                    level < upgrade.requiredLevel ->
                        "${upgrade.name} — unlocks at Level ${upgrade.requiredLevel}"
                    else -> "Buy ${upgrade.name} — ${upgrade.costSp} SP"
                }
                isEnabled = !owned && level >= upgrade.requiredLevel
                setOnClickListener {
                    if (store.spendUpgrade(upgrade)) {
                        Toast.makeText(
                            this@SettingsActivity,
                            "Unlocked ${upgrade.name}! -${upgrade.costSp} SP",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            this@SettingsActivity,
                            "Not enough SP yet, or already owned",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    refreshShop()
                }
            }
            container.addView(button)
        }
    }

    /**
     * Auto-rotation controls: on/off toggle, interval picker
     * (2 / 3 / 5 / 7 days, default 3), and a manual
     * "Change my look now" button. Rotation is free — it never costs SP.
     */
    private fun setupRotationControls() {
        val rotationSwitch = findViewById<Switch>(R.id.rotationSwitch)
        rotationSwitch.isChecked = store.rotationEnabled
        rotationSwitch.setOnCheckedChangeListener { _, checked ->
            store.rotationEnabled = checked
            refreshShop()
        }

        val intervalGroup = findViewById<RadioGroup>(R.id.intervalGroup)
        when (store.rotationIntervalDays) {
            2 -> intervalGroup.check(R.id.interval2Button)
            5 -> intervalGroup.check(R.id.interval5Button)
            7 -> intervalGroup.check(R.id.interval7Button)
            else -> intervalGroup.check(R.id.interval3Button)
        }
        intervalGroup.setOnCheckedChangeListener { _, checkedId ->
            store.rotationIntervalDays = when (checkedId) {
                R.id.interval2Button -> 2
                R.id.interval5Button -> 5
                R.id.interval7Button -> 7
                else -> 3
            }
            refreshShop()
        }

        findViewById<Button>(R.id.rotateNowButton).setOnClickListener {
            val look = store.rotateNow()
            Toast.makeText(
                this,
                "New look: ${look.name} — free, from your companion",
                Toast.LENGTH_SHORT
            ).show()
            refreshShop()
        }
    }

    /**
     * Weekly suggestion controls: on/off toggle, and how often —
     * a few times a week (Mon, Wed, Fri) or every day. Default: on,
     * a few times a week. Suggestions are suggestions only; applying
     * one earns +15 SP and never happens without a tap.
     */
    private fun setupSuggestionControls() {
        val suggestionSwitch = findViewById<Switch>(R.id.suggestionSwitch)
        suggestionSwitch.isChecked = store.suggestionsEnabled
        suggestionSwitch.setOnCheckedChangeListener { _, checked ->
            store.suggestionsEnabled = checked
            refreshShop()
        }

        val frequencyGroup = findViewById<RadioGroup>(R.id.frequencyGroup)
        when (store.suggestionFrequency) {
            Suggestions.FREQUENCY_DAILY -> frequencyGroup.check(R.id.frequencyDailyButton)
            else -> frequencyGroup.check(R.id.frequencyFewButton)
        }
        frequencyGroup.setOnCheckedChangeListener { _, checkedId ->
            store.suggestionFrequency = when (checkedId) {
                R.id.frequencyDailyButton -> Suggestions.FREQUENCY_DAILY
                else -> Suggestions.FREQUENCY_FEW
            }
            refreshShop()
        }
    }

    /** One line saying whether a suggestion is waiting, or when the next one is due. */
    private fun suggestionTimingText(): String {
        val today = java.time.LocalDate.now()
        return when {
            store.suggestionShownToday() ->
                "Today's suggestion was already shared."
            Suggestions.dueToday(store.suggestionFrequency, today) ->
                "A suggestion is waiting on your home screen."
            else -> {
                val next = Suggestions.nextSuggestionDay(store.suggestionFrequency, today)
                val dayName = next.dayOfWeek.name.lowercase()
                    .replaceFirstChar { it.uppercase() }
                "Next suggestion: $dayName."
            }
        }
    }

    private fun refreshShop() {
        val stage = store.stage()
        val level = store.level()
        findViewById<TextView>(R.id.shopBalance).text =
            "Balance: ${store.balanceSp} SP · Level $level / ${Companion.MAX_LEVEL} ${stage.name}"

        val look = store.currentLook()
        findViewById<TextView>(R.id.currentSetup).text =
            "Font: ${store.currentFont ?: "default"}\n" +
            "Icons: ${store.currentIcon ?: "default"}\n" +
            "Layout: ${store.currentLayout ?: "default"}\n" +
            "Theme: ${store.currentTheme ?: "dark minimal"}\n" +
            "Look: ${look.name}"

        findViewById<TextView>(R.id.rotationStatus).text =
            if (store.rotationEnabled) {
                "Auto-rotation on — your companion changes the look " +
                    "every ${store.rotationIntervalDays} days. Current look: ${look.name}."
            } else {
                "Auto-rotation off — your companion won't change the look. " +
                    "Current look: ${look.name}."
            }

        findViewById<TextView>(R.id.suggestionStatus).text =
            if (!store.suggestionsEnabled) {
                "Weekly suggestions off — your companion won't suggest things."
            } else if (store.suggestionFrequency == Suggestions.FREQUENCY_DAILY) {
                "Weekly suggestions on — every day. " + suggestionTimingText()
            } else {
                "Weekly suggestions on — a few times a week (Mon, Wed, Fri). " +
                    suggestionTimingText()
            }

        refreshUpgrades()

        // Hints list for this level. Reading them is free; use Apply
        // on the home screen to earn SP for applying one.
        val hintsContainer = findViewById<LinearLayout>(R.id.hintsContainer)
        hintsContainer.removeAllViews()
        for (hint in Companion.hintsFor(level, store.currentFont, store.currentIcon)) {
            val view = TextView(this).apply {
                text = "• ${hint.text}"
                setTextColor(getColor(R.color.text_secondary))
                textSize = 14f
                setPadding(0, 8, 0, 8)
            }
            hintsContainer.addView(view)
        }
        if (hintsContainer.childCount == 0) {
            val view = TextView(this).apply {
                text = "No new hints right now — your companion will have one tomorrow."
                setTextColor(getColor(R.color.text_secondary))
                textSize = 14f
            }
            hintsContainer.addView(view)
        }
    }
}
