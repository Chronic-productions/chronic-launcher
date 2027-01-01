package com.chronicproductions.launcher

import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.time.LocalDate

/**
 * Home screen: app grid, dock, and the AI companion panel.
 * Set this activity as the default Home app to use Chronic Launcher.
 *
 * On launch the companion also runs its automatic look rotation
 * (see ThemeRotation): if a new look is due, it applies it on its own
 * and announces it in the companion panel. It also shows one subtle
 * weekly suggestion (see Suggestions), based on how the phone is
 * actually used — suggestions only, you confirm before one is applied.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var store: CompanionStore
    private lateinit var hintText: TextView
    private lateinit var applyHintButton: Button
    private lateinit var dismissHintButton: Button
    private var currentHint: Companion.Hint? = null
    private var currentSuggestion: Suggestions.Suggestion? = null
    private var currentFolderSuggestion: Pair<ResolveInfo, Folders.Folder>? = null
    private var appCount: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = CompanionStore(this)

        // Daily check-in (+5 SP, streak bonus at 7 days), then any
        // level-up or evolution it earned.
        val lifetimeBefore = store.lifetimeSp
        val checkIn = store.dailyCheckIn()
        if (checkIn > 0) {
            Toast.makeText(this, "Daily check-in +$checkIn SP", Toast.LENGTH_SHORT).show()
        }
        announceProgress(lifetimeBefore)

        // Automatic look rotation: the companion changes the icons and
        // background theme on its own when a new look is due. Free, no SP.
        val rotated = store.rotateIfDue()
        if (rotated != null) {
            Toast.makeText(
                this,
                "New look: ${rotated.name} — your companion switched things up",
                Toast.LENGTH_SHORT
            ).show()
        }

        hintText = findViewById(R.id.hintText)
        applyHintButton = findViewById(R.id.applyHintButton)
        dismissHintButton = findViewById(R.id.dismissHintButton)

        applyHintButton.setOnClickListener {
            when {
                currentFolderSuggestion != null -> applyFolderSuggestion()
                currentSuggestion != null -> applyCurrentSuggestion()
                else -> applyCurrentHint()
            }
        }
        dismissHintButton.setOnClickListener {
            val folderSuggestion = currentFolderSuggestion
            if (folderSuggestion != null) {
                // Dismissed for good — the companion won't ask again
                // about this app. JP can still long-press to move it.
                store.dismissFolderSuggestion(folderSuggestion.first.activityInfo.packageName)
                currentFolderSuggestion = null
                showHint()
                return@setOnClickListener
            }
            // Dismissing a suggestion records it, so the companion
            // doesn't nag with the same one again.
            currentSuggestion?.let { store.markSuggestionShown(it.id) }
            store.markHintShown()
            showHint()
        }
        findViewById<TextView>(R.id.companionIcon).setOnClickListener {
            showAvatarStageDialog()
        }
        findViewById<Button>(R.id.settingsButton).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        setupAppGrid()
        setupDock()
        refreshCompanionPanel()
        checkForUpdate()
    }

    /** Once-a-day update check; prompts only when a newer release exists. */
    private fun checkForUpdate() {
        UpdateChecker.check(this, force = false) { update ->
            if (update != null && !isFinishing && !isDestroyed) {
                AlertDialog.Builder(this)
                    .setTitle("Update available")
                    .setMessage(
                        "Chronic Launcher ${update.tag} is out " +
                            "(you have ${UpdateChecker.currentVersion(this)}). " +
                            "Download and install it over this version — " +
                            "your level and folders stay."
                    )
                    .setPositiveButton("Download") { _, _ ->
                        UpdateChecker.openDownload(this, update)
                    }
                    .setNegativeButton("Later", null)
                    .show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Daily check-in also here: the launcher process can stay
        // alive across midnight, so onCreate alone would skip days.
        // dailyCheckIn() itself guards to once per day.
        val lifetimeBefore = store.lifetimeSp
        val checkIn = store.dailyCheckIn()
        if (checkIn > 0) {
            Toast.makeText(this, "Daily check-in +$checkIn SP", Toast.LENGTH_SHORT).show()
            announceProgress(lifetimeBefore)
        }
        // Re-applies the current look (in case rotation settings or the
        // "Change my look now" button were used in Settings).
        setupAppGrid()
        setupDock()
        refreshCompanionPanel()
    }

    private fun loadLaunchableApps(): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        // One entry per package: apps with several launcher
        // activities otherwise show up duplicated in grid/dock.
        return packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
    }

    private fun setupAppGrid() {
        val apps = loadLaunchableApps()
        appCount = apps.size
        val assignments = store.folderAssignments()
        val folderItems = store.folders().map { folder ->
            folder to apps.filter { assignments[it.activityInfo.packageName] == folder.id }
        }
        // Apps assigned to a folder that no longer exists count as
        // loose, so they can never disappear from the home screen.
        val knownFolderIds = folderItems.map { it.first.id }.toSet()
        val loose = apps.filter {
            assignments[it.activityInfo.packageName] !in knownFolderIds
        }
        val grid = findViewById<RecyclerView>(R.id.appGrid)
        grid.layoutManager = GridLayoutManager(this, 4)
        grid.adapter = HomeAdapter(
            this, folderItems, loose, store.currentLook(),
            onAppClicked = { app -> launchApp(app) },
            onAppLongClicked = { app -> showMoveToFolderDialog(app) },
            onFolderClicked = { folder, folderApps -> showFolderDialog(folder, folderApps) },
            onFolderLongClicked = { folder -> showFolderOptionsDialog(folder) }
        )
    }

    /** Open a colored folder: its apps in a grid, tap to launch. */
    private fun showFolderDialog(folder: Folders.Folder, apps: List<ResolveInfo>) {
        if (apps.isEmpty()) {
            Toast.makeText(
                this,
                "${folder.name} is empty — long-press an app to move it here",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val grid = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@MainActivity, 4)
            setPadding(24, 24, 24, 24)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(folder.name)
            .setView(grid)
            .setNegativeButton("Close", null)
            .create()
        grid.adapter = AppAdapter(
            this, apps, store.currentLook(),
            onAppClicked = { app -> dialog.dismiss(); launchApp(app) },
            onAppLongClicked = { app ->
                store.removeFromFolder(app.activityInfo.packageName)
                dialog.dismiss()
                Toast.makeText(this, "Removed from ${folder.name}", Toast.LENGTH_SHORT).show()
                setupAppGrid()
            }
        )
        dialog.show()
    }

    /** Long-press an app: move it into a folder (or out of one). */
    private fun showMoveToFolderDialog(app: ResolveInfo) {
        val folders = store.folders()
        val label = app.loadLabel(packageManager).toString()
        AlertDialog.Builder(this)
            .setTitle("Move $label to…")
            .setItems(folders.map { it.name }.toTypedArray()) { _, which ->
                // Organizing by hand earns SP too — doing what the
                // companion asks should pay however it is done.
                val alreadyThere =
                    store.folderOf(app.activityInfo.packageName) == folders[which].id
                store.assignToFolder(app.activityInfo.packageName, folders[which].id)
                val requested = Companion.customizationSp(store.level())
                val earned = if (alreadyThere) 0 else store.earn(requested)
                val feedback = if (alreadyThere) "already there"
                    else store.awardFeedback(requested, earned)
                Toast.makeText(
                    this, "$label → ${folders[which].name} $feedback",
                    Toast.LENGTH_SHORT
                ).show()
                setupAppGrid()
                refreshCompanionPanel()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Long-press a folder: rename it, or create a new colored folder. */
    private fun showFolderOptionsDialog(folder: Folders.Folder) {
        AlertDialog.Builder(this)
            .setTitle(folder.name)
            .setItems(arrayOf("Rename folder", "New folder")) { _, which ->
                if (which == 0) showRenameFolderDialog(folder) else showNewFolderDialog()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showRenameFolderDialog(folder: Folders.Folder) {
        val input = EditText(this).apply { setText(folder.name) }
        AlertDialog.Builder(this)
            .setTitle("Rename folder")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty() && name != folder.name) {
                    store.saveFolder(folder.copy(name = name))
                    val requested = Companion.customizationSp(store.level())
                    Toast.makeText(
                        this, "Folder renamed " +
                            store.awardFeedback(requested, store.earn(requested)),
                        Toast.LENGTH_SHORT
                    ).show()
                    setupAppGrid()
                    refreshCompanionPanel()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showNewFolderDialog() {
        val input = EditText(this).apply { hint = "Folder name" }
        AlertDialog.Builder(this)
            .setTitle("New folder")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val color = Folders.NEW_FOLDER_COLORS[
                        store.folders().size % Folders.NEW_FOLDER_COLORS.size
                    ]
                    val id = "custom-" + name.lowercase()
                        .replace(Regex("[^a-z0-9]+"), "-").trim('-') +
                        "-" + System.currentTimeMillis()
                    store.saveFolder(Folders.Folder(id, name, color))
                    val requested = Companion.customizationSp(store.level())
                    Toast.makeText(
                        this, "Folder created " +
                            store.awardFeedback(requested, store.earn(requested)),
                        Toast.LENGTH_SHORT
                    ).show()
                    setupAppGrid()
                    refreshCompanionPanel()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Next companion folder suggestion: first loose app the companion
     * has a folder guess for (brand folders first — Google apps to
     * Google, Meta apps to Meta, etc.), not previously dismissed.
     */
    private fun nextFolderSuggestion(): Pair<ResolveInfo, Folders.Folder>? {
        // The Settings suggestions toggle covers these too.
        if (!store.suggestionsEnabled) return null
        val assignments = store.folderAssignments()
        val dismissed = store.dismissedFolderSuggestions()
        val foldersById = store.folders().associateBy { it.id }
        for (app in loadLaunchableApps()) {
            val pkg = app.activityInfo.packageName
            if (assignments.containsKey(pkg) || pkg in dismissed) continue
            if (pkg == packageName) continue
            val folderId = Folders.suggestFolderId(
                pkg, app.loadLabel(packageManager).toString()
            ) ?: continue
            val folder = foldersById[folderId] ?: continue
            return app to folder
        }
        return null
    }

    private fun applyFolderSuggestion() {
        val (app, folder) = currentFolderSuggestion ?: return
        val lifetimeBefore = store.lifetimeSp
        store.assignToFolder(app.activityInfo.packageName, folder.id)
        val requested = Companion.applyHintSp(store.level())
        val earned = store.earn(requested)
        currentFolderSuggestion = null
        Toast.makeText(
            this,
            "${app.loadLabel(packageManager)} → ${folder.name} " +
                store.awardFeedback(requested, earned),
            Toast.LENGTH_SHORT
        ).show()
        announceProgress(lifetimeBefore)
        setupAppGrid()
        refreshCompanionPanel()
    }

    private fun setupDock() {
        // Dock: apps the companion pinned there first (from a dock
        // suggestion), then the first apps in alphabetical order for v1.
        val allApps = loadLaunchableApps()
        appCount = allApps.size
        val pinned = store.dockPins().mapNotNull { pkg ->
            allApps.firstOrNull { it.activityInfo.packageName == pkg }
        }
        val pinnedPackages = pinned.map { it.activityInfo.packageName }.toSet()
        val rest = allApps.filter {
            it.activityInfo.packageName !in pinnedPackages &&
                it.activityInfo.packageName != packageName
        }
        val dockApps = (pinned + rest).take(4)
        val dock = findViewById<RecyclerView>(R.id.dockGrid)
        dock.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        dock.adapter = AppAdapter(this, dockApps, store.currentLook(), onAppClicked = { app -> launchApp(app) })
    }

    private fun launchApp(app: ResolveInfo) {
        // Record the launch locally: the companion learns which apps get
        // opened and when, so its weekly suggestions match real use.
        store.recordAppLaunch(
            app.activityInfo.packageName,
            app.loadLabel(packageManager).toString()
        )
        val intent = packageManager.getLaunchIntentForPackage(app.activityInfo.packageName)
        try {
            if (intent != null) startActivity(intent)
            else Toast.makeText(this, "Can't open that app", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            // App uninstalled/disabled between loading the grid and tapping.
            Toast.makeText(this, "Can't open that app", Toast.LENGTH_SHORT).show()
            setupAppGrid()
            setupDock()
        }
    }

    /**
     * After earning SP: announce a level-up, and pay the one-time
     * bonus + announce it when an evolution stage is reached
     * (Glow at 20, Flare 40, Nova 60, Quasar 80, Zenith 99).
     */
    private fun announceProgress(lifetimeBefore: Int) {
        val levelBefore = Companion.levelFor(lifetimeBefore)
        val stageBefore = Companion.stageFor(lifetimeBefore)
        var stageAfter = store.stage()
        if (stageAfter.level > stageBefore.level) {
            var bonus = store.awardEvolutionBonus(stageAfter.level)
            // The bonus itself can cross the next stage; keep paying
            // and announcing until the stage settles.
            while (store.stage().level > stageAfter.level) {
                stageAfter = store.stage()
                bonus += store.awardEvolutionBonus(stageAfter.level)
            }
            val bonusText = if (bonus > 0) " (+$bonus SP bonus)" else ""
            Toast.makeText(
                this,
                "Your companion evolved into ${stageAfter.name}!$bonusText",
                Toast.LENGTH_LONG
            ).show()
        } else if (store.level() > levelBefore) {
            val perk = Companion.PERKS.firstOrNull { it.level == store.level() }
            val perkText = if (perk != null) " Perk unlocked: ${perk.name}." else ""
            Toast.makeText(
                this,
                "Level up! Level ${store.level()} ${stageAfter.name}.$perkText",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    /** Companion panel: skill points, level, evolution stage, progress, today's hint. */
    private fun refreshCompanionPanel() {
        val stage = store.stage()
        val level = store.level()
        val nextStage = Companion.nextStage(store.lifetimeSp)

        findViewById<TextView>(R.id.stageName).text =
            "${stage.name} · Level $level / ${Companion.MAX_LEVEL}"
        val cosmetic = Companion.highestOwnedUpgrade(store.unlockedItems())
        findViewById<TextView>(R.id.stageLook).text =
            if (cosmetic != null) "${stage.look} · ${cosmetic.name}" else stage.look
        findViewById<TextView>(R.id.stagePersonality).text =
            "Personality: ${stage.personality}"

        // Current look drives the background, accent and icon styles.
        applyLook(store.currentLook())

        findViewById<TextView>(R.id.spBalance).text =
            "${store.balanceSp} SP · ${store.lifetimeSp} lifetime · " +
                "${store.earnedToday()}/${store.dailyCap()} today"

        // Progress bar fills toward the next level; the line under
        // it also counts down to the next evolution.
        val progress = findViewById<ProgressBar>(R.id.stageProgress)
        val progressText = findViewById<TextView>(R.id.stageProgressText)
        val toNextLevel = Companion.spRemainingToNextLevel(store.lifetimeSp)
        if (toNextLevel != null) {
            val into = store.lifetimeSp - Companion.spForLevel(level)
            progress.max = Companion.spToNextLevel(level) ?: 1
            progress.progress = into
            progressText.text = if (nextStage != null) {
                "$toNextLevel SP to Level ${level + 1} · " +
                    "${Companion.spToNextStage(store.lifetimeSp)} SP to ${nextStage.name} " +
                    "(Level ${nextStage.level})"
            } else {
                "$toNextLevel SP to Level ${level + 1}"
            }
        } else {
            progress.max = 1
            progress.progress = 1
            progressText.text = "Level ${Companion.MAX_LEVEL} — Zenith, final form reached"
        }

        // Per-stage avatar: auto-applied when the stage is reached,
        // manually changeable per unlocked stage (tap the avatar).
        val avatar = store.avatarFor(stage.name)
        val avatarView = findViewById<TextView>(R.id.companionIcon)
        avatarView.text = CompanionAvatars.styleFor(avatar.styleId).symbol
        avatarView.setTextColor(Color.parseColor(avatar.colorHex))
        avatarView.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.BLACK)
            setStroke(3, Color.parseColor(avatar.colorHex))
        }

        // Applying a hint earns more SP at higher levels (Sharp hints perk).
        applyHintButton.text = "Apply hint (+${Companion.applyHintSp(level)} SP)"

        showHint()
    }

    /**
     * Applies the current look: background gradient, accent color on the
     * progress bar and SP balance, and the rotation banner when the
     * companion changed the look today.
     */
    private fun applyLook(look: ThemeRotation.LookTheme) {
        // Daily cosmic background (date-based) or JP's fixed pick;
        // falls back to the look's gradient when neither applies.
        val daily = store.currentBackground()
        val background = if (daily != null) {
            DailyBackgrounds.drawable(daily)
        } else {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor(look.backgroundTopHex),
                    Color.parseColor(look.backgroundBottomHex)
                )
            )
        }
        findViewById<View>(R.id.rootLayout).background = background

        val accent = Color.parseColor(look.accentHex)
        findViewById<ProgressBar>(R.id.stageProgress).progressTintList =
            ColorStateList.valueOf(accent)
        findViewById<TextView>(R.id.spBalance).setTextColor(accent)

        val banner = findViewById<TextView>(R.id.rotationBanner)
        if (store.rotatedToday()) {
            banner.text = ThemeRotation.announcement(look)
            banner.visibility = View.VISIBLE
        } else {
            banner.visibility = View.GONE
        }
    }

    /** Tap the companion avatar: pick an unlocked stage to customize. */
    private fun showAvatarStageDialog() {
        val level = store.level()
        val labels = Companion.STAGES.map { stage ->
            if (level >= stage.level) {
                val a = store.avatarFor(stage.name)
                "${stage.name} (Lv ${stage.level}) — " +
                    "${CompanionAvatars.styleFor(a.styleId).name}"
            } else {
                "${stage.name} — locked, reach Level ${stage.level}"
            }
        }
        AlertDialog.Builder(this)
            .setTitle("Companion avatars")
            .setItems(labels.toTypedArray()) { _, which ->
                val stage = Companion.STAGES[which]
                if (level >= stage.level) {
                    showAvatarStyleDialog(stage)
                } else {
                    Toast.makeText(
                        this,
                        "${stage.name} unlocks at Level ${stage.level}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showAvatarStyleDialog(stage: Companion.EvolutionStage) {
        val styles = CompanionAvatars.STYLES
        AlertDialog.Builder(this)
            .setTitle("${stage.name} avatar style")
            .setItems(styles.map { "${it.symbol}  ${it.name}" }.toTypedArray()) { _, which ->
                showAvatarColorDialog(stage, styles[which].id)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAvatarColorDialog(stage: Companion.EvolutionStage, styleId: String) {
        val colors = CompanionAvatars.COLORS
        AlertDialog.Builder(this)
            .setTitle("${stage.name} avatar color")
            .setItems(colors.map { it.second }.toTypedArray()) { _, which ->
                val current = store.avatarFor(stage.name)
                val changed = current.styleId != styleId ||
                    current.colorHex != colors[which].first
                store.saveAvatar(
                    stage.name,
                    CompanionAvatars.Avatar(styleId, colors[which].first)
                )
                val requested = Companion.customizationSp(store.level())
                Toast.makeText(
                    this, "${stage.name} avatar updated" +
                        if (changed) " " + store.awardFeedback(
                            requested, store.earn(requested)
                        ) else "",
                    Toast.LENGTH_SHORT
                ).show()
                refreshCompanionPanel()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Today's hint, in the companion panel. First the weekly suggestion
     * (usage-based, stage-matched, only on due days), then today's hint
     * from the starter-pack pool, rotated by day of year so it is
     * different each day. Max one hint per day — never nagging.
     */
    private fun showHint() {
        val level = store.level()
        // Companion folder suggestions first: confirm-before-apply,
        // one at a time, dismissing is permanent for that app.
        val folderSuggestion = nextFolderSuggestion()
        if (folderSuggestion != null) {
            currentFolderSuggestion = folderSuggestion
            currentSuggestion = null
            currentHint = null
            val (app, folder) = folderSuggestion
            hintText.text = "Your companion suggests putting " +
                "${app.loadLabel(packageManager)} in your ${folder.name} folder."
            applyHintButton.text =
                "Put in ${folder.name} (+${Companion.applyHintSp(level)} SP)"
            applyHintButton.visibility = View.VISIBLE
            dismissHintButton.visibility = View.VISIBLE
            return
        }
        currentFolderSuggestion = null
        if (!store.canShowHint()) {
            hintText.text = "No more hints today — your companion already shared " +
                "${store.hintsShownToday()}."
            applyHintButton.visibility = View.GONE
            dismissHintButton.visibility = View.GONE
            currentHint = null
            currentSuggestion = null
            return
        }

        applyHintButton.text = "Apply hint (+${Companion.applyHintSp(level)} SP)"
        // Weekly suggestion first: little subtle hints through the week,
        // based on how the phone is actually used.
        val suggestion = Suggestions.suggestionFor(store, appCount)
        if (suggestion != null) {
            currentSuggestion = suggestion
            currentHint = null
            hintText.text = suggestion.text
            // Info-only suggestions (streak, weekly recap) have nothing
            // to apply, so only the dismiss button shows.
            applyHintButton.visibility =
                if (suggestion.action is Suggestions.Action.None) View.GONE else View.VISIBLE
            dismissHintButton.visibility = View.VISIBLE
            return
        }

        val hints = Companion.hintsFor(level, store.currentFont, store.currentIcon)
            .filter { "hint-daily-${it.id}" != store.lastSuggestionId() }
        currentSuggestion = null
        currentHint = if (hints.isEmpty()) {
            null
        } else {
            // Offset by hints already shared today, so Nova/Zenith's
            // extra hints are different ones, not repeats.
            val index = LocalDate.now().dayOfYear + store.hintsShownToday()
            hints[Math.floorMod(index, hints.size)]
        }
        if (currentHint == null) {
            hintText.text = "Your companion has no new hint right now."
            applyHintButton.visibility = View.GONE
            dismissHintButton.visibility = View.GONE
            return
        }
        hintText.text = currentHint!!.text
        applyHintButton.visibility = View.VISIBLE
        dismissHintButton.visibility = View.VISIBLE
    }

    /** Apply the shown suggestion: earn SP, and make the change it suggested. */
    private fun applyCurrentSuggestion() {
        val suggestion = currentSuggestion ?: return
        val lifetimeBefore = store.lifetimeSp
        val requested = Companion.applyHintSp(store.level())
        val earned = store.earn(requested)
        when (val action = suggestion.action) {
            is Suggestions.Action.DockApp -> store.pinToDock(action.packageName)
            is Suggestions.Action.ApplyFont -> store.currentFont = action.fontName
            is Suggestions.Action.ApplyIcon -> store.currentIcon = action.iconName
            is Suggestions.Action.ApplyLayout -> store.currentLayout = action.layoutName
            is Suggestions.Action.ApplyCombo -> {
                store.currentFont = action.fontName
                store.currentIcon = action.iconName
                store.currentLayout = action.layoutName
            }
            Suggestions.Action.None -> { /* info-only: no change to apply */ }
        }
        store.recordSuggestionApplied(suggestion.id)
        store.markSuggestionShown(suggestion.id)
        store.markHintShown()
        Toast.makeText(this, "Suggestion applied " +
            store.awardFeedback(requested, earned), Toast.LENGTH_SHORT).show()
        announceProgress(lifetimeBefore)
        refreshCompanionPanel()
    }

    private fun applyCurrentHint() {
        val hint = currentHint ?: return
        // Applying a hint earns SP and records the suggested item as in use.
        val lifetimeBefore = store.lifetimeSp
        val requested = Companion.applyHintSp(store.level())
        val earned = store.earn(requested)
        when (hint.kind) {
            "font" -> store.currentFont = hint.about
            "icon" -> store.currentIcon = hint.about
            "combo" -> {
                store.currentFont = "Condensed"
                store.currentIcon = "Outline Icons"
            }
        }
        store.markHintShown()
        Toast.makeText(this, "Hint applied " +
            store.awardFeedback(requested, earned), Toast.LENGTH_SHORT).show()
        announceProgress(lifetimeBefore)
        refreshCompanionPanel()
    }
}
