package com.chronicproductions.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.EditText
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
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
    // App list cached per resume: grid, dock and folder suggestions
    // share one package query instead of running it three times.
    private var cachedApps: List<ResolveInfo>? = null
    private var dockPackages: Set<String> = emptySet()
    private var lastPanelActionAt: Long = 0
    // Separate nav guards: tapping the avatar must not swallow a
    // Settings tap (or vice versa) within the guard window.
    private var lastAvatarNavAt: Long = 0
    private var lastSettingsNavAt: Long = 0
    // Launch guard is per package: only a re-tap of the same app
    // within the window is blocked.
    private var lastLaunchPackage: String? = null
    private var lastLaunchAt: Long = 0
    private var isResumedNow: Boolean = false
    private var updateCheckInFlight: Boolean = false
    private var pendingUpdate: UpdateChecker.Update? = null
    // Date the update prompt last showed in this process. "Later"
    // snoozes for the day, not forever: this activity is resident
    // for days, so a once-ever flag meant no re-prompt next day
    // and no offer of a newer release either.
    private var updatePromptedOn: String? = null
    // Stack of open dialogs, top last. Dialogs can stack (folder
    // dialog, then its app-options dialog on top); tracking only
    // the newest orphaned the one underneath, so Home/destroy
    // left it sitting on screen. currentDialog is the top, which
    // keeps the "one dialog at a time" guard semantics.
    private val dialogStack = mutableListOf<AlertDialog>()
    private val currentDialog: AlertDialog?
        get() = dialogStack.lastOrNull()
    private var dismissingAllDialogs: Boolean = false
    // Drop outcomes waiting for their dialog (check-in + level-up
    // can both hit in one resume; show them one at a time).
    private val pendingDrops = mutableListOf<CompanionStore.DropOutcome>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = CompanionStore(this)

        // A launcher's home screen absorbs Back; the default
        // handling would finish this activity. Dialogs still
        // dismiss first via their own cancel handling.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { /* stay home */ }
        })

        hintText = findViewById(R.id.hintText)
        applyHintButton = findViewById(R.id.applyHintButton)
        dismissHintButton = findViewById(R.id.dismissHintButton)

        applyHintButton.setOnClickListener {
            if (!panelActionAllowed()) return@setOnClickListener
            when {
                currentFolderSuggestion != null -> applyFolderSuggestion()
                currentSuggestion != null -> applyCurrentSuggestion()
                else -> applyCurrentHint()
            }
        }
        dismissHintButton.setOnClickListener {
            if (!panelActionAllowed()) return@setOnClickListener
            val folderSuggestion = currentFolderSuggestion
            if (folderSuggestion != null) {
                // Dismissed for good — the companion won't ask again
                // about this app. JP can still long-press to move it.
                store.dismissFolderSuggestion(folderSuggestion.first.activityInfo.packageName)
                currentFolderSuggestion = null
                showHint()
                return@setOnClickListener
            }
            // Dismissing a suggestion records it for good, so the
            // companion doesn't nag with the same one again.
            // Info-only streak/recap are exempt: they refresh as
            // the streak/top app changes.
            currentSuggestion?.let {
                store.markSuggestionShown(it.id)
                if (it.action !is Suggestions.Action.None) {
                    store.recordSuggestionDismissed(it.id)
                }
            }
            store.markHintShown()
            showHint()
        }
        findViewById<CompanionAvatarView>(R.id.companionIcon).setOnClickListener {
            if (navActionAllowed(settings = false)) showAvatarStageDialog()
        }
        findViewById<Button>(R.id.settingsButton).setOnClickListener {
            // Double-tap used to stack two Settings instances,
            // the lower one stale.
            if (navActionAllowed(settings = true)) {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
        }

        // Grid/dock/panel/check-in/rotation/update all run in
        // onResume, which always follows onCreate.
    }

    /**
     * A queued second tap must not act on the next panel item (the
     * handlers replace it immediately) — especially dismiss, which
     * is permanent for a folder suggestion JP never saw.
     */
    private fun panelActionAllowed(): Boolean {
        // elapsedRealtime, not wall clock: a clock set backwards
        // would freeze the panel buttons until it caught up.
        val now = SystemClock.elapsedRealtime()
        if (now - lastPanelActionAt < 600) return false
        lastPanelActionAt = now
        return true
    }

    /**
     * Customization SP feedback, once per exact change per day:
     * flipping between two values must not farm the daily cap.
     */
    private fun earnCustomizationOnce(key: String): String {
        val requested = Companion.customizationSp(store.level())
        val earned = store.earnOnceToday(key, requested)
            ?: return "+0 SP — already earned for that today"
        return store.awardFeedback(requested, earned)
    }

    /** Same double-tap guard for Settings/avatar navigation, per target. */
    private fun navActionAllowed(settings: Boolean): Boolean {
        val now = SystemClock.elapsedRealtime()
        val last = if (settings) lastSettingsNavAt else lastAvatarNavAt
        if (now - last < 600) return false
        if (settings) lastSettingsNavAt = now else lastAvatarNavAt = now
        return true
    }

    /**
     * Show a dialog tracked as current, so pressing Home
     * (onNewIntent) or destroying the activity clears it instead
     * of leaving it sitting on the home screen / leaking a window.
     */
    private fun AlertDialog.Builder.showTracked(): AlertDialog {
        val dialog = create()
        trackDialog(dialog)
        dialog.show()
        return dialog
    }

    /**
     * Push [dialog] on the stack; dismissing it removes just it
     * (wherever it sits), restoring the dialog underneath as
     * current. [onDismiss] chains any extra dismiss behavior the
     * caller needs (e.g. showing the next queued drop) instead of
     * overwriting this listener. It is skipped while dismissing
     * the whole stack, so clearing dialogs cannot spawn a new one.
     */
    private fun trackDialog(dialog: AlertDialog, onDismiss: (() -> Unit)? = null) {
        dialogStack.remove(dialog)
        dialogStack.add(dialog)
        dialog.setOnDismissListener {
            dialogStack.remove(dialog)
            if (!dismissingAllDialogs) onDismiss?.invoke()
        }
    }

    /** Dismiss every stacked dialog, top first. */
    private fun dismissAllDialogs() {
        if (dialogStack.isEmpty()) return
        dismissingAllDialogs = true
        try {
            // Copy: each dismiss removes itself from the stack.
            dialogStack.toList().asReversed().forEach { it.dismiss() }
        } finally {
            dismissingAllDialogs = false
            dialogStack.clear()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home pressed while dialogs were open: clear them all.
        dismissAllDialogs()
    }

    override fun onDestroy() {
        dismissAllDialogs()
        super.onDestroy()
    }

    /** Once-a-day update check; prompts only when a newer release exists. */
    private fun checkForUpdate() {
        if (updateCheckInFlight) return
        if (updatePromptedOn == LocalDate.now().toString()) return
        // "Later" in Settings snoozes today too, not just here.
        if (UpdateChecker.promptedToday(this)) return
        updateCheckInFlight = true
        UpdateChecker.check(this, force = false) { result ->
            updateCheckInFlight = false
            val update = result.update ?: return@check
            if (isFinishing || isDestroyed) return@check
            if (isResumedNow) {
                showUpdatePrompt(update)
            } else {
                // Do not stack a dialog on a paused home screen;
                // show it when JP comes back.
                pendingUpdate = update
            }
        }
    }

    private fun showUpdatePrompt(update: UpdateChecker.Update) {
        if (updatePromptedOn == LocalDate.now().toString()) return
        if (isFinishing || isDestroyed) return
        updatePromptedOn = LocalDate.now().toString()
        UpdateChecker.markPrompted(this)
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
            .showTracked()
    }

    override fun onPause() {
        super.onPause()
        isResumedNow = false
    }

    override fun onResume() {
        super.onResume()
        isResumedNow = true
        cachedApps = null
        // Everything daily lives here, not onCreate: as the default
        // Home app this activity is singleTask and may not recreate
        // for days, so onCreate-only work (check-in, look rotation,
        // update check) would effectively never run again.
        val lifetimeBefore = store.lifetimeSp
        val checkIn = store.dailyCheckIn()
        if (checkIn > 0) {
            Toast.makeText(this, "Daily check-in +$checkIn SP", Toast.LENGTH_SHORT).show()
            // Daily drop roll (once a day, guarded in the store).
            store.rollForDrop(DropLooks.Trigger.CHECK_IN)?.let { pendingDrops.add(it) }
        }
        // Also pays any evolution bonus owed from an earlier earn
        // that crossed a stage without announcing it.
        announceProgress(lifetimeBefore)
        val rotated = store.rotateIfDue()
        if (rotated != null) {
            Toast.makeText(
                this,
                "New look: ${rotated.name} — your companion switched things up",
                Toast.LENGTH_SHORT
            ).show()
        }
        setupAppGrid()
        setupDock()
        refreshCompanionPanel()
        showNextDrop()
        pendingUpdate?.let { pendingUpdate = null; showUpdatePrompt(it) }
        checkForUpdate()
    }

    private fun loadLaunchableApps(): List<ResolveInfo> {
        cachedApps?.let { return it }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        // One entry per package: apps with several launcher
        // activities otherwise show up duplicated in grid/dock.
        // The launcher itself is excluded: it listed its own tile,
        // counted self-taps as usage, and could get suggested
        // (and pinned) into its own dock. Labels are loaded once
        // per app for the sort, not on every comparison.
        val apps = packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            // MATCH_ALL includes disabled/non-exported activities;
            // drop them before distinctBy so a dead activity cannot
            // shadow the package's real launcher entry (or show a
            // tile that can never launch).
            .filter {
                it.activityInfo.packageName != packageName &&
                    it.activityInfo.enabled &&
                    it.activityInfo.applicationInfo.enabled &&
                    it.activityInfo.exported
            }
            .distinctBy { it.activityInfo.packageName }
            .map { it to it.loadLabel(packageManager).toString().lowercase() }
            .sortedBy { it.second }
            .map { it.first }
        cachedApps = apps
        return apps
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
        // Keep the scroll position across the per-resume rebuild.
        val scrollState = grid.layoutManager?.onSaveInstanceState()
        val span = if (store.currentLayout == "5-column grid") 5 else 4
        grid.layoutManager = GridLayoutManager(this, span)
        grid.adapter = HomeAdapter(
            this, folderItems, loose, store.currentLook(),
            onAppClicked = { app -> launchApp(app) },
            onAppLongClicked = { app -> showMoveToFolderDialog(app) },
            onFolderClicked = { folder, folderApps -> showFolderDialog(folder, folderApps) },
            onFolderLongClicked = { folder -> showFolderOptionsDialog(folder) },
            fontName = store.currentFont,
            iconName = store.currentIcon,
            span = span
        )
        if (scrollState != null) {
            grid.layoutManager?.onRestoreInstanceState(scrollState)
        }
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
        val pad = (16 * resources.displayMetrics.density).toInt()
        val grid = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@MainActivity, 4)
            setPadding(pad, pad, pad, pad)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(folder.name)
            .setView(grid)
            .setNegativeButton("Close", null)
            .create()
        trackDialog(dialog)
        grid.adapter = AppAdapter(
            this, apps, store.currentLook(),
            onAppClicked = { app -> dialog.dismiss(); launchApp(app) },
            fontName = store.currentFont,
            iconName = store.currentIcon,
            onAppLongClicked = { app ->
                // Options, not instant removal: long-pressing a
                // folder app used to remove it (and permanently
                // dismiss its folder suggestion) with no undo,
                // when JP likely wanted to move it.
                showFolderAppOptionsDialog(app, folder, dialog)
            }
        )
        dialog.show()
    }

    /** Long-press an app inside a folder: move it, or remove it. */
    private fun showFolderAppOptionsDialog(
        app: ResolveInfo,
        folder: Folders.Folder,
        folderDialog: AlertDialog
    ) {
        val label = app.loadLabel(packageManager).toString()
        AlertDialog.Builder(this)
            .setTitle(label)
            .setItems(arrayOf("Move to another folder…", "Remove from folder")) { _, which ->
                folderDialog.dismiss()
                if (which == 0) {
                    showMoveToFolderDialog(app)
                } else {
                    store.removeFromFolder(app.activityInfo.packageName)
                    // JP took it out on purpose: never re-suggest
                    // putting it back (nag loop and SP farm).
                    store.dismissFolderSuggestion(app.activityInfo.packageName)
                    Toast.makeText(
                        this, "Removed from ${folder.name}", Toast.LENGTH_SHORT
                    ).show()
                    setupAppGrid()
                    refreshCompanionPanel()
                }
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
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
                val lifetimeBefore = store.lifetimeSp
                store.assignToFolder(app.activityInfo.packageName, folders[which].id)
                val feedback = if (alreadyThere) "already there"
                    else earnCustomizationOnce(
                        "move:${app.activityInfo.packageName}:${folders[which].id}"
                    )
                Toast.makeText(
                    this, "$label → ${folders[which].name} $feedback",
                    Toast.LENGTH_SHORT
                ).show()
                announceProgress(lifetimeBefore)
                setupAppGrid()
                refreshCompanionPanel()
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    /** Long-press a folder: rename it, or create a new colored folder. */
    private fun showFolderOptionsDialog(folder: Folders.Folder) {
        AlertDialog.Builder(this)
            .setTitle(folder.name)
            .setItems(arrayOf("Rename folder", "New folder")) { _, which ->
                if (which == 0) showRenameFolderDialog(folder) else showNewFolderDialog()
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    private fun showRenameFolderDialog(folder: Folders.Folder) {
        val input = EditText(this).apply { setText(folder.name) }
        // Positive button overridden after show(): AlertDialog
        // buttons always dismiss, which used to discard the typed
        // name on a duplicate/empty validation error.
        val dialog = AlertDialog.Builder(this)
            .setTitle("Rename folder")
            .setView(input)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .showTracked()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            // Compare the name as it will be stored, so delimiter
            // renames ("A B" -> "A;B") cannot pay SP repeatedly.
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
                    val lifetimeBefore = store.lifetimeSp
                    store.saveFolder(folder.copy(name = name))
                    Toast.makeText(
                        this, "Folder renamed " +
                            earnCustomizationOnce(
                                "rename:${folder.id}:${name.lowercase()}"
                            ),
                        Toast.LENGTH_SHORT
                    ).show()
                    dialog.dismiss()
                    announceProgress(lifetimeBefore)
                    setupAppGrid()
                    refreshCompanionPanel()
                }
            }
        }
    }

    private fun showNewFolderDialog() {
        val input = EditText(this).apply { hint = "Folder name" }
        val dialog = AlertDialog.Builder(this)
            .setTitle("New folder")
            .setView(input)
            .setPositiveButton("Create", null)
            .setNegativeButton("Cancel", null)
            .showTracked()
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
                    val lifetimeBefore = store.lifetimeSp
                    val color = Folders.NEW_FOLDER_COLORS[
                        store.folders().size % Folders.NEW_FOLDER_COLORS.size
                    ]
                    val id = "custom-" + name.lowercase()
                        .replace(Regex("[^a-z0-9]+"), "-").trim('-') +
                        "-" + System.currentTimeMillis()
                    store.saveFolder(Folders.Folder(id, name, color))
                    Toast.makeText(
                        this, "Folder created " +
                            earnCustomizationOnce(
                                "folder-create:${name.lowercase()}"
                            ),
                        Toast.LENGTH_SHORT
                    ).show()
                    dialog.dismiss()
                    announceProgress(lifetimeBefore)
                    setupAppGrid()
                    refreshCompanionPanel()
                }
            }
        }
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
            // An assignment to a folder that no longer exists counts
            // as loose, so it can be suggested again.
            if (assignments[pkg]?.let { it in foldersById } == true || pkg in dismissed) continue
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
        // Dead pins (uninstalled apps) must not keep their slots.
        store.pruneDockPins(
            allApps.map { it.activityInfo.packageName }.toSet()
        )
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
        dockPackages = dockApps.map { it.activityInfo.packageName }.toSet()
        val dock = findViewById<RecyclerView>(R.id.dockGrid)
        dock.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        // Slot width shares the screen (minus root padding) so
        // all 4 dock apps fit at any width/display zoom.
        val slotWidth = (resources.displayMetrics.widthPixels -
            (32 * resources.displayMetrics.density).toInt()) / 4
        dock.adapter = AppAdapter(
            this, dockApps, store.currentLook(),
            onAppClicked = { app -> launchApp(app) },
            onAppLongClicked = { app -> showDockOptionsDialog(app) },
            dock = true,
            fontName = store.currentFont,
            iconName = store.currentIcon,
            itemWidthPx = slotWidth
        )
    }

    /** Long-press a dock app: pin it there, or remove its pin. */
    private fun showDockOptionsDialog(app: ResolveInfo) {
        val pkg = app.activityInfo.packageName
        val label = app.loadLabel(packageManager).toString()
        val pinned = store.isDockPinned(pkg)
        AlertDialog.Builder(this)
            .setTitle(label)
            .setItems(
                arrayOf(if (pinned) "Unpin from dock" else "Pin to dock")
            ) { _, _ ->
                if (pinned) store.removeDockPin(pkg) else store.pinToDock(pkg)
                // "Unpinned", not "removed": an unpinned app can
                // immediately refill the dock as alphabetical
                // filler, so claiming removal would be wrong.
                Toast.makeText(
                    this,
                    if (pinned) "$label unpinned from dock" else "$label pinned to dock",
                    Toast.LENGTH_SHORT
                ).show()
                setupDock()
                refreshCompanionPanel()
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    private fun launchApp(app: ResolveInfo) {
        val pkg = app.activityInfo.packageName
        // Double-tap of the same app must not launch twice /
        // double-count usage; a different app right after is a
        // real tap, not a double-tap. Stamp only when the launch
        // attempt proceeds, so a blocked re-tap does not extend
        // the window.
        val now = SystemClock.elapsedRealtime()
        if (pkg == lastLaunchPackage && now - lastLaunchAt < 600) return
        lastLaunchPackage = pkg
        lastLaunchAt = now
        // Launch the exact activity the tile shows (label/icon
        // come from it); fall back to the package launch intent.
        val componentIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(pkg, app.activityInfo.name))
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            )
        val launched = try {
            startActivity(componentIntent)
            true
        } catch (e: Exception) {
            val fallback = packageManager.getLaunchIntentForPackage(pkg)
            try {
                if (fallback != null) {
                    startActivity(fallback)
                    true
                } else {
                    false
                }
            } catch (e2: Exception) {
                false
            }
        }
        if (launched) {
            // Record only real launches: the companion learns
            // which apps get opened and when, so its weekly
            // suggestions match real use. Failed/stale taps used
            // to count too.
            store.recordAppLaunch(
                pkg,
                app.loadLabel(packageManager).toString()
            )
        } else {
            // App uninstalled/disabled between loading and tapping.
            Toast.makeText(this, "Can't open that app", Toast.LENGTH_SHORT).show()
            cachedApps = null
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
        // Reconcile, not delta-check: a stage crossed by an earn path
        // that never announced (customization, shop) still gets its
        // bonus paid and announced here.
        val bonus = store.reconcileEvolutionBonus()
        val stageAfter = store.stage()
        // Drop rolls: evolution guarantees a drop, level-up rolls.
        // Guarded once per level in the store, so repeat calls
        // here (every resume/earn) cannot re-roll the same level.
        when {
            bonus > 0 -> store.rollForDrop(DropLooks.Trigger.EVOLUTION)
            store.level() > levelBefore -> store.rollForDrop(DropLooks.Trigger.LEVEL_UP)
            else -> null
        }?.let { pendingDrops.add(it) }
        if (bonus > 0) {
            Toast.makeText(
                this,
                "Your companion evolved into ${stageAfter.name}! (+$bonus SP bonus)",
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
        // Every owned upgrade shows, not just the fanciest, so a
        // lower purchase is never invisible after buying a higher one.
        val cosmetics = Companion.ownedUpgrades(store.unlockedItems())
        findViewById<TextView>(R.id.stageLook).text =
            if (cosmetics.isNotEmpty()) {
                "${stage.look} · " + cosmetics.joinToString(" · ") { it.name }
            } else {
                stage.look
            }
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
        findViewById<CompanionAvatarView>(R.id.companionIcon).setAvatar(
            stageName = stage.name,
            styleId = avatar.styleId,
            colorHex = avatar.colorHex,
            // Current look's secondary accent colors the aura.
            accent2Hex = store.currentLook().accent2Hex
        )

        // Applying a hint earns more SP at higher levels (Sharp hints perk).
        applyHintButton.text = "Apply hint (+${Companion.applyHintSp(level)} SP)"

        showHint()
        // A level-up/evolution earn just before this refresh may
        // have queued a drop dialog.
        showNextDrop()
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
            .showTracked()
    }

    private fun showAvatarStyleDialog(stage: Companion.EvolutionStage) {
        val styles = CompanionAvatars.STYLES
        AlertDialog.Builder(this)
            .setTitle("${stage.name} avatar style")
            .setItems(styles.map { "${it.symbol}  ${it.name}" }.toTypedArray()) { _, which ->
                showAvatarColorDialog(stage, styles[which].id)
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    private fun showAvatarColorDialog(stage: Companion.EvolutionStage, styleId: String) {
        val colors = CompanionAvatars.COLORS
        AlertDialog.Builder(this)
            .setTitle("${stage.name} avatar color")
            .setItems(colors.map { it.second }.toTypedArray()) { _, which ->
                val current = store.avatarFor(stage.name)
                val changed = current.styleId != styleId ||
                    current.colorHex != colors[which].first
                val lifetimeBefore = store.lifetimeSp
                store.saveAvatar(
                    stage.name,
                    CompanionAvatars.Avatar(styleId, colors[which].first)
                )
                Toast.makeText(
                    this, "${stage.name} avatar updated" +
                        if (changed) " " + earnCustomizationOnce(
                            "avatar:${stage.name}:$styleId:${colors[which].first}"
                        ) else "",
                    Toast.LENGTH_SHORT
                ).show()
                announceProgress(lifetimeBefore)
                refreshCompanionPanel()
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    /** Show queued drop dialogs one at a time. */
    private fun showNextDrop() {
        if (pendingDrops.isEmpty() || isFinishing || isDestroyed) return
        if (!isResumedNow) return // shown on next resume
        if (currentDialog != null) return // one dialog at a time
        val outcome = pendingDrops.removeAt(0)
        val series = outcome.series
        if (series == null) {
            Toast.makeText(
                this,
                "Drop roll hit — collection complete, +${outcome.bonusSp} SP instead",
                Toast.LENGTH_LONG
            ).show()
            showNextDrop()
            return
        }
        val density = resources.displayMetrics.density
        val preview = ImageView(this).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(
                (96 * density).toInt(), (96 * density).toInt()
            ).apply { gravity = android.view.Gravity.CENTER }
            setImageDrawable(DropLooks.previewDrawable(series, 18f * density))
        }
        val message = TextView(this).apply {
            text = "${series.rarity.label} series\n${series.description}\n" +
                "${store.ownedDropLookIds().size} of ${DropLooks.ALL.size} drop looks collected."
            setPadding((24 * density).toInt(), (12 * density).toInt(),
                (24 * density).toInt(), 0)
            gravity = android.view.Gravity.CENTER
        }
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(0, (16 * density).toInt(), 0, 0)
            addView(preview)
            addView(message)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("✦ New look dropped: ${series.name}!")
            .setView(container)
            .setPositiveButton("Equip now") { _, _ -> equipDropLook(series) }
            .setNegativeButton("Later") { _, _ ->
                Toast.makeText(
                    this,
                    "${series.name} is in Settings → Look collection",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .create()
        trackDialog(dialog) { showNextDrop() }
        dialog.show()
    }

    /** Equip a dropped look: colors + tiles change, SP once per look. */
    private fun equipDropLook(series: DropLooks.Series) {
        val lifetimeBefore = store.lifetimeSp
        store.setLook(series.id)
        val requested = Companion.customizationSp(store.level())
        val awarded = store.awardDropEquipOnce(series.id)
        val feedback = when {
            awarded == null -> ""
            awarded > 0 -> " " + store.awardFeedback(requested, awarded)
            else -> " " + store.awardFeedback(requested, 0)
        }
        Toast.makeText(this, "Look equipped: ${series.name}$feedback", Toast.LENGTH_SHORT).show()
        announceProgress(lifetimeBefore)
        setupAppGrid()
        setupDock()
        refreshCompanionPanel()
    }

    /**
     * Today's hint, in the companion panel. First the weekly suggestion
     * (usage-based, stage-matched, only on due days), then today's hint
     * from the starter-pack pool, rotated by day of year so it is
     * different each day. Max one hint per day — never nagging.
     */
    private fun showHint() {
        val level = store.level()
        // A due weekly suggestion goes first: folder suggestions used
        // to starve it (and hints) indefinitely, because there is
        // almost always another loose app to suggest a folder for.
        if (store.canShowHint()) {
            val suggestion = Suggestions.suggestionFor(
                store, appCount,
                installedPackages = loadLaunchableApps()
                    .map { it.activityInfo.packageName }.toSet(),
                dockPackages = dockPackages
            )
            if (suggestion != null) {
                currentFolderSuggestion = null
                currentSuggestion = suggestion
                currentHint = null
                applyHintButton.text = "Apply hint (+${Companion.applyHintSp(level)} SP)"
                hintText.text = suggestion.text
                // Info-only suggestions (streak, recap) have nothing
                // to apply, so only the dismiss button shows.
                applyHintButton.visibility =
                    if (suggestion.action is Suggestions.Action.None) View.GONE else View.VISIBLE
                dismissHintButton.visibility = View.VISIBLE
                return
            }
        }
        // Then folder suggestions: confirm-before-apply, one at a
        // time, dismissing is permanent for that app.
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

        val hints = Companion.hintsFor(
            level, store.currentFont, store.currentIcon,
            store.currentLayout, store.currentLookId
        ).filter {
            // IDs are "hint-<id>"; the old "hint-daily-" filter
            // never matched, so a dismissed hint could return
            // at once as a plain hint.
            "hint-${it.id}" != store.lastSuggestionId() &&
                "hint-${it.id}" !in store.dismissedSuggestionIds() &&
                "hint-${it.id}" !in store.appliedSuggestionIds()
        }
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
                if (action.layoutName != null) store.currentLayout = action.layoutName
                if (action.lookId != null) store.setLook(action.lookId)
            }
            Suggestions.Action.None -> { /* info-only: no change to apply */ }
        }
        store.recordSuggestionApplied(suggestion.id)
        store.markSuggestionShown(suggestion.id)
        store.markHintShown()
        Toast.makeText(this, "Suggestion applied " +
            store.awardFeedback(requested, earned), Toast.LENGTH_SHORT).show()
        announceProgress(lifetimeBefore)
        // Font/icon/layout/look changes are visible right away.
        setupAppGrid()
        setupDock()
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
                val set = Companion.comboFor(hint.id)
                store.currentFont = set.font
                store.currentIcon = set.icon
                if (set.layout != null) store.currentLayout = set.layout
                if (set.lookId != null) store.setLook(set.lookId)
            }
        }
        store.recordSuggestionApplied("hint-${hint.id}")
        store.markHintShown()
        Toast.makeText(this, "Hint applied " +
            store.awardFeedback(requested, earned), Toast.LENGTH_SHORT).show()
        announceProgress(lifetimeBefore)
        setupAppGrid()
        setupDock()
        refreshCompanionPanel()
    }
}
