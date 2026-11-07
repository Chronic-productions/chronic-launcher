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
 * background themes on its own every few days), and the font/icon
 * customization hints from the starter pack.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var store: CompanionStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        store = CompanionStore(this)

        refreshShop()
        setupRotationControls()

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
                // Making a customization change earns +10 SP.
                store.earn(Companion.SP_CUSTOMIZATION)
            } else {
                Toast.makeText(this, "Not enough SP yet, or already owned", Toast.LENGTH_SHORT).show()
            }
            refreshShop()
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

    private fun refreshShop() {
        val stage = Companion.stageFor(store.lifetimeSp)
        findViewById<TextView>(R.id.shopBalance).text =
            "Balance: ${store.balanceSp} SP · Level ${stage.level} ${stage.name}"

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

        // Hints list for this level. Reading them is free; use Apply on the
        // home screen to earn +15 SP for applying one.
        val hintsContainer = findViewById<LinearLayout>(R.id.hintsContainer)
        hintsContainer.removeAllViews()
        for (hint in Companion.hintsFor(stage.level, store.currentFont, store.currentIcon)) {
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
