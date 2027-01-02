package com.chronicproductions.launcher

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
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
    private var isResumedNow: Boolean = false
    private var pendingUpdateResult: UpdateChecker.Result? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        store = CompanionStore(this)

        refreshShop()
        refreshCollection()
        setupRotationControls()
        setupBackgroundControls()
        setupLookControls()
        refreshFolders()
        setupPageControls()
        refreshAvatars()
        setupSuggestionControls()
        setupSupportButton()
        setupUpdateButton()

        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }
        // (onResume below refreshes shop/folders/avatars, so a
        // stacked or returning Settings never shows stale state.)
        setupShopButton(R.id.buyFontButton, Companion.UnlockType.FONT_PACK, "font-pack")
        setupShopButton(R.id.buyIconButton, Companion.UnlockType.ICON_PACK, "icon-pack")
        setupShopButton(R.id.buyLayoutButton, Companion.UnlockType.LAYOUT, "layout-pack")
        setupShopButton(R.id.buyThemeButton, Companion.UnlockType.THEME, "theme-pack")
    }

    /**
     * Support / Donate: copies JP's $ChimeSign so it can be pasted
     * into Pay Anyone search in the Chime app. Chime has no public
     * pay-me URL, so copy-to-clipboard is the reliable route.
     */
    private fun setupSupportButton() {
        findViewById<Button>(R.id.supportButton).setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("ChimeSign", "\$chronicup"))
            Toast.makeText(
                this,
                "Copied \$chronicup — paste it into Pay in the Chime app",
                Toast.LENGTH_LONG
            ).show()
        }
        findViewById<Button>(R.id.contactButton).setOnClickListener {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:jpkosinski004@gmail.com")
                putExtra(Intent.EXTRA_SUBJECT, "Chronic Launcher feedback")
            }
            try {
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    "No email app found — write to jpkosinski004@gmail.com",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    /**
     * Award customization SP for a Settings change and return the
     * feedback text ("+10 SP", or the explicit daily-cap message).
     */
    private fun earnCustomization(key: String? = null): String {
        val levelBefore = store.level()
        val requested = Companion.customizationSp(levelBefore)
        // Once per action per day (keyed call sites, keyed by
        // action+subject, not target value): flipping between
        // two values must not farm the cap.
        val earned = if (key == null) store.earn(requested)
            else store.earnOnceToday(key, requested)
        val feedback = if (earned == null) {
            "+0 SP — already earned for that today"
        } else {
            store.awardFeedback(requested, earned)
        }
        return finishEarn(feedback, levelBefore)
    }

    /**
     * Customization SP for equipping a drop look (once per look
     * ever, in the store), with the same evolution-bonus +
     * drop-roll processing as every other earn. The look must
     * already be set. Used by both the collection and the look
     * picker, so neither path can pay twice or skip a bonus.
     */
    private fun earnDropEquip(lookId: String): String {
        val levelBefore = store.level()
        val requested = Companion.customizationSp(levelBefore)
        val awarded = store.awardDropEquipOnce(lookId)
        val feedback = if (awarded == null) {
            "+0 SP — already earned for equipping that look"
        } else {
            store.awardFeedback(requested, awarded)
        }
        return finishEarn(feedback, levelBefore)
    }

    /**
     * After an earn: pay any evolution bonus owed, roll for
     * drops (once per level/stage crossed), refresh headers so
     * they never go stale, and build the feedback suffix.
     */
    private fun finishEarn(feedback: String, levelBefore: Int): String {
        val progress = store.reconcileProgress(levelBefore)
        val bonus = progress.bonusSp
        val dropText = progress.drops.joinToString("") { drop ->
            val droppedSeries = drop.series
            if (droppedSeries != null) {
                " ✦ New look dropped: ${droppedSeries.name} " +
                    "(${droppedSeries.rarity.label})!" +
                    " Equip it in Look collection below."
            } else {
                " Drop roll hit — collection complete, " +
                    "+${drop.bonusSp} SP instead."
            }
        }
        refreshShop()
        // A stage crossed here unlocks its avatar button at once,
        // not only after leaving and re-entering Settings.
        refreshAvatars()
        // A drop rolled here must show as owned in the collection
        // at once — the toast says "Equip it in Look collection
        // below", but it still showed as locked until re-entry.
        refreshCollection()
        return when {
            bonus > 0 ->
                "$feedback Evolved into ${store.stage().name}! (+$bonus SP bonus)$dropText"
            // Level-ups/perks earned here used to be silent.
            store.level() > levelBefore -> {
                val perk = Companion.PERKS.firstOrNull { it.level == store.level() }
                val perkText = if (perk != null) " Perk unlocked: ${perk.name}." else ""
                "$feedback Level up! Level ${store.level()}.$perkText$dropText"
            }
            else -> feedback + dropText
        }
    }

    /** Manual update check (launch check is throttled to once a day). */
    private fun setupUpdateButton() {
        val status = findViewById<TextView>(R.id.updateStatus)
        status.text = "Version ${UpdateChecker.currentVersion(this)}"
        val checkButton = findViewById<Button>(R.id.checkUpdatesButton)
        checkButton.setOnClickListener {
            status.text = "Checking for updates…"
            checkButton.isEnabled = false
            UpdateChecker.check(this, force = true) { result ->
                if (isFinishing || isDestroyed) return@check
                if (!isResumedNow) {
                    // Don't stack a dialog on a paused Settings;
                    // show the result when JP comes back.
                    pendingUpdateResult = result
                    return@check
                }
                showUpdateResult(result)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        isResumedNow = false
    }

    override fun onResume() {
        super.onResume()
        isResumedNow = true
        // Refresh everything an earn/change elsewhere may have
        // moved, so this screen never shows stale state.
        refreshShop()
        refreshCollection()
        refreshFolders()
        refreshPages()
        refreshAvatars()
        pendingUpdateResult?.let {
            pendingUpdateResult = null
            // Home may have prompted (and snoozed) this same
            // update while Settings was paused; don't show the
            // dialog a second time. The status line still
            // updates via showUpdateResult's non-dialog paths —
            // for an update result, just refresh the status.
            if (it.update != null &&
                UpdateChecker.promptedToday(this, it.update.tag)
            ) {
                findViewById<TextView>(R.id.updateStatus).text =
                    "Update available: ${it.update.tag}"
                findViewById<Button>(R.id.checkUpdatesButton)
                    .isEnabled = true
            } else {
                showUpdateResult(it)
            }
        }
    }

    private fun showUpdateResult(result: UpdateChecker.Result) {
        val status = findViewById<TextView>(R.id.updateStatus)
        findViewById<Button>(R.id.checkUpdatesButton).isEnabled = true
        val update = result.update
        if (result.failed) {
            // Never claim "up to date" when the check failed.
            status.text = "Couldn't check for updates — " +
                "try again when you're online"
        } else if (update == null && result.pending) {
            // Newer release exists, APK still attaching: not
            // "up to date".
            status.text = "Update publishing — try again in a few minutes"
        } else if (update == null) {
            status.text = "Version ${UpdateChecker.currentVersion(this)} — up to date"
        } else {
            // A newer release may still be publishing its APK;
            // this download is the newest ready one, and the
            // per-tag snooze lets the newer one prompt later.
            status.text = "Update available: ${update.tag}" +
                if (result.pending) " (newer one still publishing)"
                else ""
            // Mark at show time, like the home prompt: tapping
            // Download, Back, or outside used to leave today
            // unmarked, so home re-prompted the same update.
            UpdateChecker.markPrompted(this, update.tag)
            AlertDialog.Builder(this)
                .setTitle("Update available")
                .setMessage(
                    "Chronic Launcher ${update.tag} is out. Download " +
                        "and install it over this version — your " +
                        "level and folders stay." +
                        if (result.pending) {
                            " A newer update is still publishing; " +
                                "you'll be offered it when ready."
                        } else {
                            ""
                        }
                )
                .setPositiveButton("Download") { _, _ ->
                    if (!UpdateChecker.openDownload(this, update)) {
                        Toast.makeText(
                            this,
                            "Couldn't open the download — no browser " +
                                "found. Get it from the GitHub releases " +
                                "page instead.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                .setNegativeButton("Later", null)
                .show()
        }
    }

    private fun setupShopButton(buttonId: Int, type: Companion.UnlockType, itemId: String) {
        // Font/icon/layout/theme packs have no content behind them
        // yet, so they must not take SP (or pay earn-back SP) for
        // nothing: refreshShop disables the button and labels it
        // "coming soon" (or "owned" for earlier buyers), and a
        // click does nothing. Parameters kept for the call sites
        // so re-enabling a real pack is a one-place change.
        findViewById<Button>(buttonId).setOnClickListener { /* coming soon */ }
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
            // Final stage reached but a perk still ahead (e.g.
            // Zenith at 80, perk at 85): status used to be blank.
            nextPerk != null ->
                "Next perk: ${nextPerk.name} at Level ${nextPerk.level} — " +
                    nextPerk.description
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
                    // Confirm before spending: a stray tap must not
                    // drain balance SP on a cosmetic.
                    AlertDialog.Builder(this@SettingsActivity)
                        .setTitle("Buy ${upgrade.name}?")
                        .setMessage(
                            "${upgrade.name} costs ${upgrade.costSp} SP. " +
                                "Your balance is ${store.balanceSp} SP."
                        )
                        .setPositiveButton("Buy") { _, _ ->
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
                        .setNegativeButton("Cancel", null)
                        .show()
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
            store.updateRotationEnabled(checked)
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
            // The collection's "· equipped" marker moves with it.
            refreshCollection()
        }
    }

    /**
     * Daily background controls: on/off toggle (date-based cosmic
     * variants, generated in code) and a fixed-background picker.
     * Picking a fixed background turns daily rotation off.
     */
    private fun setupBackgroundControls() {
        val bgSwitch = findViewById<Switch>(R.id.dailyBackgroundSwitch)
        bgSwitch.isChecked = store.dailyBackgroundEnabled
        bgSwitch.setOnCheckedChangeListener { _, checked ->
            store.dailyBackgroundEnabled = checked
            refreshShop()
        }
        findViewById<Button>(R.id.pickBackgroundButton).setOnClickListener {
            val variants = DailyBackgrounds.VARIANTS
            // First entry clears the fixed pick, so the look's own
            // background is reachable again after picking a fixed one.
            val currentBg = if (store.dailyBackgroundEnabled) {
                "Daily rotating background"
            } else {
                store.fixedBackgroundId?.let { id ->
                    variants.firstOrNull { it.id == id }?.name
                } ?: "Use my look's background"
            }
            // While daily rotation is on, mark today's variant
            // so the picker shows the current state instead of
            // no marker at all.
            val todayVariant = if (store.dailyBackgroundEnabled) {
                DailyBackgrounds.variantForDate().name
            } else {
                null
            }
            val labels = (listOf("Use my look's background") +
                variants.map { it.name }).map {
                when {
                    it == todayVariant ->
                        "$it (today — daily rotating)"
                    it == currentBg -> "$it (current)"
                    else -> it
                }
            }
            AlertDialog.Builder(this)
                .setTitle("Fixed background")
                .setItems(labels.toTypedArray()) { _, which ->
                    if (which == 0) {
                        val changed = store.dailyBackgroundEnabled ||
                            store.fixedBackgroundId != null
                        store.fixedBackgroundId = null
                        store.dailyBackgroundEnabled = false
                        bgSwitch.isChecked = false
                        Toast.makeText(
                            this,
                            "Background: your look's background" +
                                if (changed) " " +
                                    earnCustomization("background") else "",
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        val variant = variants[which - 1]
                        val changed = store.dailyBackgroundEnabled ||
                            store.fixedBackgroundId != variant.id
                        store.fixedBackgroundId = variant.id
                        store.dailyBackgroundEnabled = false
                        bgSwitch.isChecked = false
                        Toast.makeText(
                            this,
                            "Background: ${variant.name}" +
                                if (changed) " " +
                                    earnCustomization("background") else "",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    refreshShop()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    /** Icon look picker: starter looks plus owned drop series. */
    private fun setupLookControls() {
        findViewById<Button>(R.id.pickLookButton).setOnClickListener {
            val looks = store.ownedLooks()
            AlertDialog.Builder(this)
                .setTitle("Icon look")
                .setItems(
                    looks.map {
                        val rarity = it.rarityLabel?.let { r -> " ($r)" } ?: ""
                        val current = if (it.id == store.currentLookId) {
                            " (current)"
                        } else {
                            ""
                        }
                        "${it.name}$rarity$current — ${it.description}"
                    }.toTypedArray()
                ) { _, which ->
                    val changed = store.currentLookId != looks[which].id
                    // Only on a real change: re-picking the current
                    // look must not reset the rotation timer.
                    if (changed) store.setLook(looks[which].id)
                    // Drop looks pay once per look ever (same as
                    // the collection); starter looks pay once a
                    // day. Routing a drop look through the daily
                    // earn let it pay again after the collection
                    // equip already had.
                    val earnText = when {
                        !changed -> ""
                        looks[which].isDrop ->
                            " " + earnDropEquip(looks[which].id)
                        else -> " " + earnCustomization("look")
                    }
                    Toast.makeText(
                        this, "Look: ${looks[which].name}$earnText",
                        Toast.LENGTH_LONG
                    ).show()
                    if (changed) refreshCollection()
                    refreshShop()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    /**
     * Look collection: all 40 drop series. Owned ones tap to
     * equip; locked ones show as ??? with their rarity. Starter
     * looks are always owned and live in the picker above.
     */
    private fun refreshCollection() {
        val owned = store.ownedDropLookIds()
        findViewById<TextView>(R.id.collectionStatus).text =
            "${owned.size} of ${DropLooks.ALL.size} drop looks collected. " +
                "New looks drop randomly at daily check-in and level-ups, " +
                "and always on evolution. Tap an owned look to equip it."
        val container = findViewById<LinearLayout>(R.id.collectionContainer)
        container.removeAllViews()
        for (series in DropLooks.ALL) {
            val isOwned = series.id in owned
            val equipped = store.currentLookId == series.id
            val button = Button(this).apply {
                text = if (isOwned) {
                    "● ${series.name} — ${series.rarity.label}" +
                        if (equipped) " · equipped" else ""
                } else {
                    "◆ ??? — ${series.rarity.label}"
                }
                // Rarity/accent color on the dot only, name readable.
                val label = text.toString()
                text = SpannableString(label).apply {
                    setSpan(
                        ForegroundColorSpan(
                            Color.parseColor(
                                if (isOwned) series.accentHex
                                else series.rarity.colorHex
                            )
                        ),
                        0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                setTextColor(getColor(R.color.text_primary))
                setOnClickListener {
                    if (!isOwned) {
                        Toast.makeText(
                            this@SettingsActivity,
                            "Locked ${series.rarity.label} look — it drops randomly " +
                                "at check-in, level-ups, and evolutions",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else if (equipped) {
                        Toast.makeText(
                            this@SettingsActivity,
                            "${series.name} is already equipped",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        store.setLook(series.id)
                        // Same bonus/drop-roll processing as every
                        // other earn: crossing a level/stage here
                        // used to skip both.
                        val feedback = " " + earnDropEquip(series.id)
                        Toast.makeText(
                            this@SettingsActivity,
                            "Look equipped: ${series.name}$feedback",
                            Toast.LENGTH_LONG
                        ).show()
                        refreshShop()
                        refreshCollection()
                    }
                }
            }
            container.addView(button)
        }
    }

    /** Folder list: tap to rename or recolor; new folder at the end. */
    private fun refreshFolders() {
        val container = findViewById<LinearLayout>(R.id.foldersContainer)
        container.removeAllViews()
        for (folder in store.folders()) {
            val button = Button(this).apply {
                // Only the dot carries the folder color: dark
                // folder colors (Samsung navy, Social dark red)
                // made the whole name unreadable on dark.
                text = SpannableString("● ${folder.name}").apply {
                    setSpan(
                        ForegroundColorSpan(Color.parseColor(folder.colorHex)),
                        0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                setTextColor(getColor(R.color.text_primary))
                setOnClickListener { showFolderEditDialog(folder) }
            }
            container.addView(button)
        }
        val newButton = Button(this).apply {
            text = "+ New folder"
            setOnClickListener { showNewFolderDialog() }
        }
        container.addView(newButton)
    }

    private fun showFolderEditDialog(folder: Folders.Folder) {
        val isCustom = Folders.DEFAULTS.none { it.id == folder.id }
        val options = if (isCustom) {
            arrayOf("Rename folder", "Change color", "Delete folder")
        } else {
            arrayOf("Rename folder", "Change color")
        }
        AlertDialog.Builder(this)
            .setTitle(folder.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showRenameFolderDialog(folder)
                    1 -> showFolderColorDialog(folder)
                    else -> AlertDialog.Builder(this)
                        .setTitle("Delete ${folder.name}?")
                        .setMessage("Its apps go back to the home grid, loose.")
                        .setPositiveButton("Delete") { _, _ ->
                            if (store.deleteFolder(folder.id)) {
                                Toast.makeText(
                                    this, "${folder.name} deleted",
                                    Toast.LENGTH_SHORT
                                ).show()
                                refreshFolders()
                                refreshShop()
                                // Deleting cleans the folder's page
                                // pins in the store; the page
                                // buttons' pinned counts follow.
                                refreshPages()
                            }
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showRenameFolderDialog(folder: Folders.Folder) {
        val input = EditText(this).apply { setText(folder.name) }
        // Positive button overridden after show() so a validation
        // error keeps the dialog (and the typed name) instead of
        // AlertDialog's always-dismiss button behavior.
        val dialog = AlertDialog.Builder(this)
            .setTitle("Rename folder")
            .setView(input)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = store.cleanFolderName(input.text.toString())
            when {
                name == folder.name -> dialog.dismiss()
                name.isEmpty() -> Toast.makeText(
                    this, "Give the folder a name first", Toast.LENGTH_SHORT
                ).show()
                store.folderNameTaken(name, exceptId = folder.id) ->
                    Toast.makeText(
                        this, "A folder named $name already exists",
                        Toast.LENGTH_SHORT
                    ).show()
                else -> {
                    store.saveFolder(folder.copy(name = name))
                    Toast.makeText(
                        this, "Folder renamed " +
                            earnCustomization("folder-rename"),
                        Toast.LENGTH_LONG
                    ).show()
                    dialog.dismiss()
                    refreshFolders()
                }
            }
        }
    }

    private fun showFolderColorDialog(folder: Folders.Folder) {
        val colors = (Folders.NEW_FOLDER_COLORS +
            Folders.DEFAULTS.map { it.colorHex }).distinct()
        // Colored dot per entry (like the folder list): plain
        // hex codes forced picking a color by reading hex.
        val labels = colors.map { hex ->
            val label = "● $hex" +
                if (hex == folder.colorHex) " (current)" else ""
            SpannableString(label).apply {
                setSpan(
                    ForegroundColorSpan(Color.parseColor(hex)),
                    0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }.toTypedArray<CharSequence>()
        AlertDialog.Builder(this)
            .setTitle("${folder.name} color")
            .setItems(labels) { _, which ->
                if (colors[which] != folder.colorHex) {
                    store.saveFolder(folder.copy(colorHex = colors[which]))
                    Toast.makeText(
                        this@SettingsActivity,
                        "Folder color changed " +
                            earnCustomization("folder-color"),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(
                        this@SettingsActivity,
                        "That's already ${folder.name}'s color",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                refreshFolders()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showNewFolderDialog() {
        val input = EditText(this).apply { hint = "Folder name" }
        val dialog = AlertDialog.Builder(this)
            .setTitle("New folder")
            .setView(input)
            .setPositiveButton("Create", null)
            .setNegativeButton("Cancel", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = store.cleanFolderName(input.text.toString())
            when {
                name.isEmpty() -> Toast.makeText(
                    this, "Give the folder a name first", Toast.LENGTH_SHORT
                ).show()
                store.folderNameTaken(name) -> Toast.makeText(
                    this, "A folder named $name already exists",
                    Toast.LENGTH_SHORT
                ).show()
                else -> {
                    val color = Folders.NEW_FOLDER_COLORS[
                        store.folders().size % Folders.NEW_FOLDER_COLORS.size
                    ]
                    val id = "custom-" + name.lowercase()
                        .replace(Regex("[^a-z0-9]+"), "-").trim('-') +
                        "-" + System.currentTimeMillis()
                    store.saveFolder(Folders.Folder(id, name, color))
                    Toast.makeText(
                        this, "Folder created " +
                            earnCustomization("folder-create"),
                        Toast.LENGTH_LONG
                    ).show()
                    dialog.dismiss()
                    refreshFolders()
                }
            }
        }
    }


    /**
     * Home pages: swipeable pages on/off, custom page list
     * (rename/move/delete), add page, and start-page picker.
     * Page 1 is companion + folders, page 2 is all apps; custom
     * pages follow. Turning pages off restores the old single
     * scrolling home — folder/app data is never touched.
     */
    private fun setupPageControls() {
        val pagesSwitch = findViewById<Switch>(R.id.pagesSwitch)
        pagesSwitch.isChecked = store.homePagesEnabled
        pagesSwitch.setOnCheckedChangeListener { _, checked ->
            store.homePagesEnabled = checked
            refreshPages()
            refreshShop()
        }
        refreshPages()
    }

    private fun refreshPages() {
        val custom = store.customPages()
        val startName = when (store.homeStartPageKey) {
            HomePages.KEY_HOME -> "Folders"
            HomePages.KEY_ALL_APPS -> "All apps"
            else -> custom.firstOrNull { it.id == store.homeStartPageKey }
                ?.name ?: "Folders"
        }
        findViewById<TextView>(R.id.pagesStatus).text = if (
            store.homePagesEnabled
        ) {
            "Swipe between pages: Folders, All apps" +
                (if (custom.isEmpty()) "" else
                    ", " + custom.joinToString(", ") { it.name }) +
                ". Long-press an app or folder to pin it to a page; " +
                "long-press empty space for page options, or tap " +
                "\"+ Widget\" on a page to add a widget (Folders " +
                "and custom pages; tap a widget's ✎ to resize or " +
                "remove it). " +
                "Start page: $startName. " +
                "${2 + custom.size} of ${HomePages.MAX_PAGES} pages."
        } else {
            "Pages off — one scrolling home screen with folders " +
                "and loose apps, like before."
        }
        val container = findViewById<LinearLayout>(R.id.pagesContainer)
        container.removeAllViews()
        for (page in custom) {
            val button = Button(this).apply {
                text = "▦ ${page.name} — ${page.items.size} pinned"
                setOnClickListener { showPageEditDialog(page) }
            }
            container.addView(button)
        }
        val addButton = Button(this).apply {
            text = "+ Add page"
            isEnabled = custom.size < HomePages.MAX_CUSTOM_PAGES
            setOnClickListener { showAddPageDialog() }
        }
        container.addView(addButton)
        val startButton = Button(this).apply {
            text = "Start page: $startName"
            setOnClickListener { showStartPageDialog() }
        }
        container.addView(startButton)
    }

    private fun showStartPageDialog() {
        val custom = store.customPages()
        val keys = listOf(HomePages.KEY_HOME, HomePages.KEY_ALL_APPS) +
            custom.map { it.id }
        val labels = listOf("Folders", "All apps") + custom.map { it.name }
        AlertDialog.Builder(this)
            .setTitle("Start page")
            .setItems(labels.mapIndexed { i, label ->
                label + if (keys[i] == store.homeStartPageKey) {
                    " (current)"
                } else {
                    ""
                }
            }.toTypedArray()) { _, which ->
                store.homeStartPageKey = keys[which]
                Toast.makeText(
                    this, "Start page: ${labels[which]}", Toast.LENGTH_SHORT
                ).show()
                refreshPages()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pageNameTaken(name: String, exceptId: String? = null): Boolean =
        name.equals("Folders", ignoreCase = true) ||
            name.equals("All apps", ignoreCase = true) ||
            store.customPages().any {
                it.id != exceptId && it.name.equals(name, ignoreCase = true)
            }

    /** Smallest "Page N" (N >= 3) not already taken. */
    private fun defaultPageName(): String {
        var n = 3
        while (pageNameTaken("Page $n")) n++
        return "Page $n"
    }

    private fun showAddPageDialog() {
        if (store.customPages().size >= HomePages.MAX_CUSTOM_PAGES) {
            Toast.makeText(
                this,
                "Page limit reached (${HomePages.MAX_PAGES} pages)",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val input = EditText(this).apply {
            hint = "Page name"
            setText(defaultPageName())
            selectAll()
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("New page")
            .setView(input)
            .setPositiveButton("Create", null)
            .setNegativeButton("Cancel", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = HomePages.cleanName(input.text.toString())
            when {
                name.isEmpty() -> Toast.makeText(
                    this, "Give the page a name first", Toast.LENGTH_SHORT
                ).show()
                pageNameTaken(name) -> Toast.makeText(
                    this, "A page named $name already exists",
                    Toast.LENGTH_SHORT
                ).show()
                else -> {
                    val page = store.addCustomPage(name)
                    if (page == null) {
                        Toast.makeText(
                            this, "Page limit reached", Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        // Adding a page while pages are off turns
                        // them on, so the new page is reachable.
                        if (!store.homePagesEnabled) {
                            store.homePagesEnabled = true
                            findViewById<Switch>(R.id.pagesSwitch)
                                .isChecked = true
                        }
                        Toast.makeText(
                            this,
                            "Page created: ${page.name} " +
                                earnCustomization("page-add"),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    dialog.dismiss()
                    refreshPages()
                }
            }
        }
    }

    private fun showPageEditDialog(page: HomePages.CustomPage) {
        val pages = store.customPages()
        val index = pages.indexOfFirst { it.id == page.id }
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options.add("Rename page" to { showRenamePageDialog(page) })
        if (index > 0) {
            options.add("Move page left" to { movePage(page, -1) })
        }
        if (index in 0 until pages.lastIndex) {
            options.add("Move page right" to { movePage(page, 1) })
        }
        options.add("Delete page" to {
            AlertDialog.Builder(this)
                .setTitle("Delete ${page.name}?")
                .setMessage(
                    "The page goes away. Its apps and folders stay " +
                        "where they are — only the pins are removed. " +
                        "Widgets on the page are removed too."
                )
                .setPositiveButton("Delete") { _, _ ->
                    store.removeCustomPage(page.id)
                    Toast.makeText(
                        this, "${page.name} deleted", Toast.LENGTH_SHORT
                    ).show()
                    refreshPages()
                }
                .setNegativeButton("Cancel", null)
                .show()
        })
        AlertDialog.Builder(this)
            .setTitle(page.name)
            .setItems(options.map { it.first }.toTypedArray()) { _, which ->
                options[which].second()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun movePage(page: HomePages.CustomPage, delta: Int) {
        if (store.moveCustomPage(page.id, delta)) {
            Toast.makeText(
                this,
                // Flat key, not page-id-keyed: page ids are
                // timestamps, so delete+recreate minted a fresh
                // earn key and farmed the daily cap.
                "Page moved " + earnCustomization("page-move"),
                Toast.LENGTH_LONG
            ).show()
            refreshPages()
        }
    }

    private fun showRenamePageDialog(page: HomePages.CustomPage) {
        val input = EditText(this).apply { setText(page.name) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Rename page")
            .setView(input)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = HomePages.cleanName(input.text.toString())
            when {
                name == page.name -> dialog.dismiss()
                name.isEmpty() -> Toast.makeText(
                    this, "Give the page a name first", Toast.LENGTH_SHORT
                ).show()
                pageNameTaken(name, exceptId = page.id) -> Toast.makeText(
                    this, "A page named $name already exists",
                    Toast.LENGTH_SHORT
                ).show()
                else -> {
                    store.renameCustomPage(page.id, name)
                    Toast.makeText(
                        this,
                        "Page renamed " +
                            earnCustomization("page-rename"),
                        Toast.LENGTH_LONG
                    ).show()
                    dialog.dismiss()
                    refreshPages()
                }
            }
        }
    }

    /**
     * Per-stage companion avatars: auto-applied default per stage,
     * tap an unlocked stage to customize it (live preview).
     */
    private fun refreshAvatars() {
        val container = findViewById<LinearLayout>(R.id.avatarsContainer)
        container.removeAllViews()
        val level = store.level()
        for (stage in Companion.STAGES) {
            val unlocked = level >= stage.level
            val avatar = store.avatarFor(stage.name)
            val button = Button(this).apply {
                text = if (unlocked) {
                    "${CompanionAvatars.styleFor(avatar.styleId).symbol} " +
                        "${stage.name} (Lv ${stage.level}) — " +
                        CompanionAvatars.styleFor(avatar.styleId).name +
                        " · Customize"
                } else {
                    "${stage.name} — locked, reach Level ${stage.level}"
                }
                // Avatar color on the symbol only; a dark avatar
                // color must not hide the stage name.
                if (unlocked) {
                    val label = text.toString()
                    text = SpannableString(label).apply {
                        setSpan(
                            ForegroundColorSpan(Color.parseColor(avatar.colorHex)),
                            0, label.indexOf(' ').coerceAtLeast(1),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    }
                    setTextColor(getColor(R.color.text_primary))
                }
                isEnabled = unlocked
                setOnClickListener {
                    startActivity(
                        AvatarCustomizeActivity.intent(
                            this@SettingsActivity, stage.name
                        )
                    )
                }
            }
            container.addView(button)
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
            "Balance: ${store.balanceSp} SP · Level $level / ${Companion.MAX_LEVEL} ${stage.name} · " +
                "${store.earnedToday()}/${store.dailyCap()} SP today"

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

        findViewById<TextView>(R.id.backgroundStatus).text =
            if (store.dailyBackgroundEnabled) {
                "Daily background on — today: " +
                    "${DailyBackgrounds.variantForDate().name}. " +
                    "It changes on its own every day."
            } else {
                val fixed = store.fixedBackgroundId
                if (fixed != null) {
                    "Daily background off — fixed: " +
                        "${DailyBackgrounds.variantFor(fixed).name}."
                } else {
                    "Daily background off — using your look's background."
                }
            }

        findViewById<TextView>(R.id.suggestionStatus).text =
            if (!store.suggestionsEnabled) {
                "Weekly and folder suggestions off — daily hints still show."
            } else if (store.suggestionFrequency == Suggestions.FREQUENCY_DAILY) {
                "Weekly suggestions on — every day. " + suggestionTimingText()
            } else {
                "Weekly suggestions on — a few times a week (Mon, Wed, Fri). " +
                    suggestionTimingText()
            }

        // Packs have no content yet: owned ones say so, the rest
        // say "coming soon", and all are disabled so no SP is
        // taken for nothing.
        val packs = listOf(
            Triple(R.id.buyFontButton, "font-pack", R.string.buy_font),
            Triple(R.id.buyIconButton, "icon-pack", R.string.buy_icon),
            Triple(R.id.buyLayoutButton, "layout-pack", R.string.buy_layout),
            Triple(R.id.buyThemeButton, "theme-pack", R.string.buy_theme)
        )
        for ((buttonId, itemId, labelRes) in packs) {
            val button = findViewById<Button>(buttonId)
            val owned = store.isUnlocked(itemId)
            button.text = getString(labelRes) +
                if (owned) " — owned" else " — coming soon"
            button.isEnabled = false
        }

        refreshUpgrades()

        // Hints list for this level. Reading them is free; use Apply
        // on the home screen to earn SP for applying one.
        val hintsContainer = findViewById<LinearLayout>(R.id.hintsContainer)
        hintsContainer.removeAllViews()
        // Same filter as the home panel: applied/dismissed hints
        // (and the one just shared) do not reappear here.
        val visibleHints = Companion.hintsFor(
            level, store.currentFont, store.currentIcon,
            store.currentLayout, store.currentLookId
        ).filter {
            "hint-${it.id}" != store.lastSuggestionId() &&
                "hint-${it.id}" !in store.dismissedSuggestionIds() &&
                "hint-${it.id}" !in store.appliedSuggestionIds()
        }
        for (hint in visibleHints) {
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
                // Hints are level-based, not daily: promising one
                // tomorrow was false when all are applied/dismissed.
                text = "No new hints right now — more unlock as you level up."
                setTextColor(getColor(R.color.text_secondary))
                textSize = 14f
            }
            hintsContainer.addView(view)
        }
    }
}
