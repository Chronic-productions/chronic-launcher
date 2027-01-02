package com.chronicproductions.launcher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.text.Editable
import android.text.TextWatcher
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.LinearLayout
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
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import java.time.LocalDate

// Widget host/request constants. Top-level, NOT a companion
// object: an own companion object would shadow the top-level
// Companion logic object used all over this activity.
private const val WIDGET_HOST_ID = 1024
private const val REQUEST_BIND_WIDGET = 4101
private const val REQUEST_CONFIGURE_WIDGET = 4102
private const val STATE_PAGE_KEY = "current_page_key"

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
    // Tag of the update prompt last shown in this process.
    // "Later" snoozes that release for the day (UpdateChecker
    // persists it), but a newer release still prompts: this
    // activity is resident for days, so a once-ever flag meant
    // no re-prompt next day and no offer of a newer release.
    private var updatePromptedTag: String? = null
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
    // Swipeable home pages. The companion panel is inflated once
    // and hosted on page 1 (or the single-scroll home when pages
    // are off); page containers/grids are cached by page key so
    // swiping and per-resume refreshes keep scroll positions.
    private lateinit var panelView: View
    private lateinit var pager: RecyclerView
    private lateinit var pagerLayoutManager: LinearLayoutManager
    private lateinit var pagerSnapHelper: PagerSnapHelper
    private var pageKeys: List<String> = emptyList()
    private val pageContainers = mutableMapOf<String, LinearLayout>()
    private val pageGrids = mutableMapOf<String, RecyclerView>()
    private val pageTitles = mutableMapOf<String, TextView>()
    private val pageEmptyHints = mutableMapOf<String, TextView>()
    private var currentPage: Int = 0
    // Identity of the current page, not just its index: moving
    // or deleting a page in Settings used to land JP on
    // whatever page inherited the old index.
    private var currentPageKey: String? = null
    private var initialPagePending: Boolean = true
    // Android app widgets on home/custom pages (not All apps,
    // which stays a clean A-Z list). Host views are cached by
    // appWidgetId like page grids, so resumes don't recreate
    // them; the area above each page's grid is rebuilt only
    // when that page's placements change.
    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AppWidgetHost
    private val pageWidgetAreas = mutableMapOf<String, LinearLayout>()
    private val widgetViews = mutableMapOf<Int, View>()
    private val widgetAreaSignatures = mutableMapOf<String, String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Recreation (font size, theme, multi-window) returns to
        // the page JP was on, not the start page.
        currentPageKey = savedInstanceState?.getString(STATE_PAGE_KEY)
        setContentView(R.layout.activity_main)
        store = CompanionStore(this)
        appWidgetManager = AppWidgetManager.getInstance(this)
        // Stable host id: allocated widget ids are tied to it
        // and must survive updates/restarts.
        appWidgetHost = AppWidgetHost(this, WIDGET_HOST_ID)
        if (savedInstanceState == null) {
            // Cold start: no bind/configure result can still be in
            // flight (a live flow recreates with saved state), so a
            // persisted pending widget is stale — delete its id
            // instead of leaking a bound phantom widget.
            store.pendingWidget?.let {
                deleteWidgetId(it.appWidgetId)
                store.pendingWidget = null
            }
        }

        // A launcher's home screen absorbs Back; the default
        // handling would finish this activity. Dialogs still
        // dismiss first via their own cancel handling.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Back from a later page returns to page 1;
                // on page 1 it stays home (never finishes).
                if (currentPage > 0) goToPage(0, smooth = true)
            }
        })

        panelView = layoutInflater.inflate(R.layout.companion_panel, null)
        hintText = panelView.findViewById(R.id.hintText)
        applyHintButton = panelView.findViewById(R.id.applyHintButton)
        dismissHintButton = panelView.findViewById(R.id.dismissHintButton)
        setupPager()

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
                // Recap is dismissible too (its text only changes
                // when the top app does); streak stays exempt
                // because its text changes as the streak grows.
                if (it.action !is Suggestions.Action.None ||
                    it.kind == "recap"
                ) {
                    store.recordSuggestionDismissed(it.id)
                }
            }
            // Same button, same meaning for plain hints: "Not now"
            // used to record nothing, so a lone remaining hint
            // returned every day no matter how often dismissed.
            currentHint?.let {
                store.recordSuggestionDismissed("hint-${it.id}")
            }
            store.markHintShown()
            showHint()
        }
        panelView.findViewById<CompanionAvatarView>(R.id.companionIcon).setOnClickListener {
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
     * Customization SP feedback, once per action per day (keyed
     * by action+subject, not target value): flipping between
     * two values must not farm the daily cap.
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
            if (!dismissingAllDialogs) {
                onDismiss?.invoke()
                // A drop earned inside an item-list dialog queues
                // while that dialog is still current; when it
                // dismisses, show the drop now instead of waiting
                // for the next resume/refresh.
                if (dialogStack.isEmpty()) {
                    showNextDrop()
                    // An update prompt deferred behind a dialog
                    // shows once the stack (and any drop) clears.
                    if (currentDialog == null) {
                        pendingUpdate?.let {
                            pendingUpdate = null
                            showUpdatePrompt(it)
                        }
                    }
                }
            }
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
        // Home pressed while dialogs were open: clear them all,
        // and return to page 1 (companion + folders).
        dismissAllDialogs()
        if (pageKeys.isNotEmpty()) goToPage(0, smooth = false)
    }

    override fun onDestroy() {
        dismissAllDialogs()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PAGE_KEY, currentPageKey)
    }

    /** Once-a-day update check; prompts only when a newer release exists. */
    private fun checkForUpdate() {
        if (updateCheckInFlight) return
        // No early snooze return: which release is snoozed is
        // only known after the check, and a newer release than
        // the snoozed one must still prompt. The check itself
        // is throttled (once a day / 30-min retry).
        updateCheckInFlight = true
        UpdateChecker.check(this, force = false) { result ->
            updateCheckInFlight = false
            val update = result.update ?: return@check
            if (UpdateChecker.promptedToday(this, update.tag)) {
                return@check
            }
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
        // One dialog at a time: defer behind a drop/folder
        // dialog instead of stacking over it (the dismiss
        // listener flushes pendingUpdate when the stack empties).
        if (currentDialog != null) {
            pendingUpdate = update
            return
        }
        if (updatePromptedTag == update.tag &&
            UpdateChecker.promptedToday(this, update.tag)
        ) return
        // A pending prompt must not override a "Later" tapped in
        // Settings while this check was in flight.
        if (UpdateChecker.promptedToday(this, update.tag)) return
        if (isFinishing || isDestroyed) return
        updatePromptedTag = update.tag
        UpdateChecker.markPrompted(this, update.tag)
        AlertDialog.Builder(this)
            .setTitle("Update available")
            .setMessage(
                "Chronic Launcher ${update.tag} is out " +
                    "(you have ${UpdateChecker.currentVersion(this)}). " +
                    "Download and install it over this version — " +
                    "your level and folders stay."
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
            .showTracked()
    }

    override fun onStart() {
        super.onStart()
        // Widgets only receive updates while the host listens.
        try {
            appWidgetHost.startListening()
        } catch (e: Exception) {
            // A dead provider must not take the home screen down.
        }
    }

    override fun onStop() {
        try {
            appWidgetHost.stopListening()
        } catch (e: Exception) {
            // Same guard as startListening.
        }
        super.onStop()
    }

    @Deprecated("Bind/configure results arrive here")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQUEST_BIND_WIDGET -> {
                if (resultCode == Activity.RESULT_OK) {
                    afterWidgetBound()
                } else {
                    cancelPendingWidget("Widget not added")
                }
            }
            REQUEST_CONFIGURE_WIDGET -> {
                if (resultCode == Activity.RESULT_OK) {
                    finishPendingWidget()
                } else {
                    cancelPendingWidget("Widget setup cancelled")
                }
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
        cachedApps = null
        // Everything daily lives here, not onCreate: as the default
        // Home app this activity is singleTask and may not recreate
        // for days, so onCreate-only work (check-in, look rotation,
        // update check) would effectively never run again.
        val lifetimeBefore = store.lifetimeSp
        val checkIn = store.dailyCheckIn()
        if (checkIn > 0) {
            Toast.makeText(this, "Daily check-in +$checkIn SP", Toast.LENGTH_SHORT).show()
        }
        if (store.checkedInToday()) {
            // Daily drop roll (once a day, guarded in the store).
            // Runs whenever today's check-in is recorded, not only
            // on the resume that paid it: if that resume died
            // before rolling, the day's roll was lost.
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

    // --- Swipeable home pages ---
    // Page 1: companion panel + folders. Page 2: all apps A-Z.
    // Then JP's custom pages with pinned apps/folders. Dock and
    // page dots stay visible on every page; Home returns to
    // page 1. Pages off = the old single scrolling home.

    private fun setupPager() {
        pager = findViewById(R.id.homePager)
        pagerLayoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        pager.layoutManager = pagerLayoutManager
        pager.itemAnimator = null
        pager.setHasFixedSize(true)
        pagerSnapHelper = PagerSnapHelper()
        pagerSnapHelper.attachToRecyclerView(pager)
        pager.adapter = PageAdapter({ pageKeys }, pageContainers)
        pager.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(
                recyclerView: RecyclerView, newState: Int
            ) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) return
                val snap = pagerSnapHelper.findSnapView(pagerLayoutManager)
                    ?: return
                val position = pagerLayoutManager.getPosition(snap)
                if (position != RecyclerView.NO_POSITION &&
                    position != currentPage
                ) {
                    currentPage = position
                    currentPageKey = pageKeys.getOrNull(position)
                    updatePageDots()
                }
            }
        })
    }

    // Plain nested class with providers, so it never captures
    // the activity (page containers are cached by the activity).
    private class PageAdapter(
        private val keys: () -> List<String>,
        private val containers: Map<String, LinearLayout>
    ) : RecyclerView.Adapter<PageAdapter.PageHolder>() {

        class PageHolder(val frame: FrameLayout) :
            RecyclerView.ViewHolder(frame)

        override fun onCreateViewHolder(
            parent: ViewGroup, viewType: Int
        ): PageHolder {
            val frame = FrameLayout(parent.context)
            // One page exactly fills the pager width, so the snap
            // helper settles page by page like a launcher.
            val metrics = parent.context.resources.displayMetrics
            val width = if (parent.width > 0) parent.width else {
                metrics.widthPixels - (32 * metrics.density).toInt()
            }
            frame.layoutParams = RecyclerView.LayoutParams(
                width, ViewGroup.LayoutParams.MATCH_PARENT
            )
            return PageHolder(frame)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            val key = keys().getOrNull(position) ?: return
            val container = containers[key] ?: return
            if (container.parent !== holder.frame) {
                (container.parent as? ViewGroup)?.removeView(container)
                holder.frame.removeAllViews()
                holder.frame.addView(
                    container,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
        }

        override fun getItemCount(): Int = keys().size
    }

    private fun goToPage(index: Int, smooth: Boolean) {
        if (pageKeys.isEmpty()) return
        val target = index.coerceIn(0, pageKeys.lastIndex)
        currentPage = target
        currentPageKey = pageKeys.getOrNull(target)
        updatePageDots()
        if (smooth) {
            pager.smoothScrollToPosition(target)
        } else {
            pager.scrollToPosition(target)
        }
    }

    private fun updatePageDots() {
        val dots = findViewById<TextView>(R.id.pageDots)
        if (pageKeys.size <= 1) {
            dots.text = ""
            return
        }
        val accent = Color.parseColor(store.currentLook().accentHex)
        val text = (0 until pageKeys.size).joinToString(" ") { "●" }
        dots.text = SpannableString(text).apply {
            for (i in pageKeys.indices) {
                setSpan(
                    ForegroundColorSpan(
                        if (i == currentPage) accent
                        else Color.argb(110, 255, 255, 255)
                    ),
                    i * 2, i * 2 + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
    }

    /** Page title for headers/settings: fixed pages by key. */
    private fun pageTitle(key: String): String = when (key) {
        HomePages.KEY_HOME -> "Folders"
        HomePages.KEY_ALL_APPS -> "All apps"
        HomePages.KEY_LEGACY -> "Home"
        else -> store.customPages().firstOrNull { it.id == key }?.name
            ?: "Page"
    }

    /**
     * Build (once, then cache) a page's container: optional
     * companion panel, header, empty hint, and its grid. Cached
     * containers keep their grid scroll position across refreshes.
     */
    private fun pageContainer(key: String): LinearLayout {
        pageContainers[key]?.let { return it }
        val density = resources.displayMetrics.density
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        if (key != HomePages.KEY_LEGACY) {
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    (4 * density).toInt(), (10 * density).toInt(),
                    0, (2 * density).toInt()
                )
            }
            val title = TextView(this).apply {
                textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(getColor(R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            }
            pageTitles[key] = title
            header.addView(title)
            if (widgetsAllowedOn(key)) {
                header.addView(Button(this).apply {
                    text = "+ Widget"
                    setOnClickListener { showWidgetPickerDialog(key) }
                })
            }
            if (key == HomePages.KEY_HOME) {
                header.addView(Button(this).apply {
                    text = "+ Page"
                    setOnClickListener { showAddPageDialog() }
                })
            }
            header.setOnLongClickListener {
                showPageOptionsDialog(key)
                true
            }
            container.addView(header)
        }
        val emptyHint = TextView(this).apply {
            text = "Nothing pinned here yet — long-press an app or " +
                "folder and choose \"Add to page…\"."
            textSize = 14f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(
                (4 * density).toInt(), (16 * density).toInt(),
                (4 * density).toInt(), 0
            )
            visibility = View.GONE
        }
        // Widgets stack above the grid; the grid keeps the
        // remaining height and its own scroll.
        val widgetArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        pageWidgetAreas[key] = widgetArea
        container.addView(widgetArea)
        pageEmptyHints[key] = emptyHint
        container.addView(emptyHint)
        val grid = RecyclerView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            setPadding(0, (6 * density).toInt(), 0, 0)
            clipToPadding = false
        }
        pageGrids[key] = grid
        container.addView(grid)
        // Long-press empty space: page options (add/rename/move/
        // delete). Item long-presses consume their own touches.
        val pageLongClick = View.OnLongClickListener {
            when {
                store.homePagesEnabled -> {
                    showPageOptionsDialog(key)
                    true
                }
                // Pages off: long-press still offers widgets.
                key == HomePages.KEY_LEGACY -> {
                    showWidgetPickerDialog(key)
                    true
                }
                else -> false
            }
        }
        container.setOnLongClickListener(pageLongClick)
        // RecyclerView consumes touches without running the View
        // long-press machinery, so grid.setOnLongClickListener
        // was dead code and long-pressing empty grid space (most
        // of the page) did nothing. Detect the long-press on
        // touches that miss every item instead; item touches
        // keep their own long-press options.
        val longPressDetector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onLongPress(e: MotionEvent) {
                    if (grid.findChildViewUnder(e.x, e.y) == null) {
                        pageLongClick.onLongClick(grid)
                    }
                }
            }
        )
        grid.addOnItemTouchListener(
            object : RecyclerView.SimpleOnItemTouchListener() {
                override fun onInterceptTouchEvent(
                    rv: RecyclerView, e: MotionEvent
                ): Boolean {
                    longPressDetector.onTouchEvent(e)
                    return false
                }
            }
        )
        pageContainers[key] = container
        return container
    }

    /** The companion panel lives on page 1 (or the legacy home). */
    private fun hostCompanionPanel() {
        val hostKey = if (store.homePagesEnabled) {
            HomePages.KEY_HOME
        } else {
            HomePages.KEY_LEGACY
        }
        val host = pageContainers[hostKey] ?: return
        if (panelView.parent === host) return
        (panelView.parent as? ViewGroup)?.removeView(panelView)
        host.addView(
            panelView, 0,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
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
        // Dead page pins (uninstalled app, deleted folder) are
        // pruned like dead dock pins: they rendered nothing,
        // could not be removed, and Settings still counted them.
        store.pruneDeadPagePins(
            apps.map { it.activityInfo.packageName }.toSet(),
            knownFolderIds
        )
        val enabled = store.homePagesEnabled
        val customPages = if (enabled) store.customPages() else emptyList()
        val keys = if (enabled) {
            listOf(HomePages.KEY_HOME, HomePages.KEY_ALL_APPS) +
                customPages.map { it.id }
        } else {
            listOf(HomePages.KEY_LEGACY)
        }
        val structureChanged = keys != pageKeys
        pageKeys = keys
        // Drop cached pages that no longer exist.
        pageContainers.keys.retainAll(keys.toSet())
        pageGrids.keys.retainAll(keys.toSet())
        pageTitles.keys.retainAll(keys.toSet())
        pageEmptyHints.keys.retainAll(keys.toSet())
        pageWidgetAreas.keys.retainAll(keys.toSet())
        widgetAreaSignatures.keys.retainAll(keys.toSet())
        keys.forEach { pageContainer(it) }
        hostCompanionPanel()
        refreshWidgets(keys)

        val span = if (store.currentLayout == "5-column grid") 5 else 4
        val look = store.currentLook()
        for (key in keys) {
            pageTitles[key]?.text = pageTitle(key)
            val grid = pageGrids[key] ?: continue
            // Keep each page's scroll position across refreshes.
            val scrollState = grid.layoutManager?.onSaveInstanceState()
            grid.layoutManager = GridLayoutManager(this, span)
            val custom = customPages.firstOrNull { it.id == key }
            grid.adapter = when {
                key == HomePages.KEY_HOME -> HomeAdapter(
                    this, folderItems, emptyList(), look,
                    onAppClicked = { app -> launchApp(app) },
                    onAppLongClicked = { app -> showAppOptionsDialog(app, null) },
                    onFolderClicked = { folder, folderApps ->
                        showFolderDialog(folder, folderApps)
                    },
                    onFolderLongClicked = { folder ->
                        showFolderOptionsDialog(folder, null)
                    },
                    fontName = store.currentFont,
                    iconName = store.currentIcon,
                    span = span
                )
                key == HomePages.KEY_LEGACY -> HomeAdapter(
                    this, folderItems, loose, look,
                    onAppClicked = { app -> launchApp(app) },
                    onAppLongClicked = { app -> showAppOptionsDialog(app, null) },
                    onFolderClicked = { folder, folderApps ->
                        showFolderDialog(folder, folderApps)
                    },
                    onFolderLongClicked = { folder ->
                        showFolderOptionsDialog(folder, null)
                    },
                    fontName = store.currentFont,
                    iconName = store.currentIcon,
                    span = span
                )
                key == HomePages.KEY_ALL_APPS -> AppAdapter(
                    this, apps, look,
                    onAppClicked = { app -> launchApp(app) },
                    onAppLongClicked = { app -> showAppOptionsDialog(app, null) },
                    fontName = store.currentFont,
                    iconName = store.currentIcon
                )
                custom != null -> {
                    // Pinned folders first, then pinned apps, each
                    // in pin order; dead pins (uninstalled app,
                    // deleted folder) simply don't render.
                    val pinnedFolders = custom.items
                        .filter { it.startsWith("folder:") }
                        .mapNotNull { item ->
                            folderItems.firstOrNull {
                                it.first.id == item.removePrefix("folder:")
                            }
                        }
                    val pinnedApps = custom.items
                        .filter { it.startsWith("app:") }
                        .mapNotNull { item ->
                            apps.firstOrNull {
                                it.activityInfo.packageName ==
                                    item.removePrefix("app:")
                            }
                        }
                    pageEmptyHints[key]?.visibility =
                        if (pinnedFolders.isEmpty() && pinnedApps.isEmpty() &&
                            placementsForPage(
                                key, store.widgetPlacements()
                            ).isEmpty()
                        ) {
                            View.VISIBLE
                        } else {
                            View.GONE
                        }
                    HomeAdapter(
                        this, pinnedFolders, pinnedApps, look,
                        onAppClicked = { app -> launchApp(app) },
                        onAppLongClicked = { app ->
                            showAppOptionsDialog(app, key)
                        },
                        onFolderClicked = { folder, folderApps ->
                            showFolderDialog(folder, folderApps)
                        },
                        onFolderLongClicked = { folder ->
                            showFolderOptionsDialog(folder, key)
                        },
                        fontName = store.currentFont,
                        iconName = store.currentIcon,
                        span = span
                    )
                }
                else -> AppAdapter(
                    this, emptyList(), look,
                    onAppClicked = { app -> launchApp(app) }
                )
            }
            if (custom == null) {
                pageEmptyHints[key]?.visibility = View.GONE
            }
            if (scrollState != null) {
                grid.layoutManager?.onRestoreInstanceState(scrollState)
            }
        }

        if (initialPagePending) {
            initialPagePending = false
            // Restored page (recreation) wins over the start page.
            val restoredIndex = currentPageKey?.let { keys.indexOf(it) }
                ?: -1
            val startIndex = keys.indexOf(store.homeStartPageKey)
            currentPage = when {
                restoredIndex >= 0 -> restoredIndex
                startIndex >= 0 -> startIndex
                else -> 0
            }
        } else if (structureChanged) {
            // Follow the page JP was on across moves/deletes
            // made in Settings; fall back to the old index
            // (coerced below) when that page is gone.
            val keyIndex = currentPageKey?.let { keys.indexOf(it) } ?: -1
            if (keyIndex >= 0) currentPage = keyIndex
        }
        currentPage = currentPage.coerceIn(0, keys.lastIndex)
        currentPageKey = keys.getOrNull(currentPage)
        if (structureChanged) {
            pager.adapter?.notifyDataSetChanged()
            val target = currentPage
            pager.post { goToPage(target, smooth = false) }
        }
        updatePageDots()
    }

    /** Long-press an app anywhere: folder, page, and dock options. */
    private fun showAppOptionsDialog(app: ResolveInfo, fromPageId: String?) {
        val pkg = app.activityInfo.packageName
        val label = app.loadLabel(packageManager).toString()
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options.add("Move to folder…" to { showMoveToFolderDialog(app) })
        if (store.homePagesEnabled) {
            options.add("Add to page…" to {
                showAddToPageDialog(HomePages.appItem(pkg), label)
            })
            if (fromPageId != null) {
                options.add("Remove from this page" to {
                    removeItemFromPage(fromPageId, HomePages.appItem(pkg), label)
                })
            }
        }
        val pinned = store.isDockPinned(pkg)
        options.add(
            (if (pinned) "Unpin from dock" else "Pin to dock") to {
                // A full dock silently evicted its oldest pin;
                // name it, like the dock suggestion already does.
                val evicted = if (!pinned &&
                    store.dockPins().size >= 4
                ) {
                    store.dockPins().lastOrNull()
                } else {
                    null
                }
                if (pinned) store.removeDockPin(pkg) else store.pinToDock(pkg)
                Toast.makeText(
                    this,
                    when {
                        pinned -> "$label unpinned from dock"
                        evicted != null && evicted != pkg ->
                            "$label pinned to dock — your oldest pin " +
                                "dropped off"
                        else -> "$label pinned to dock"
                    },
                    Toast.LENGTH_LONG
                ).show()
                setupDock()
                refreshCompanionPanel()
            }
        )
        AlertDialog.Builder(this)
            .setTitle(label)
            .setItems(options.map { it.first }.toTypedArray()) { _, which ->
                options[which].second()
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    private fun removeItemFromPage(pageId: String, item: String, label: String) {
        if (store.removeFromPage(pageId, item)) {
            Toast.makeText(
                this, "$label removed from ${pageTitle(pageId)}",
                Toast.LENGTH_SHORT
            ).show()
            setupAppGrid()
            refreshCompanionPanel()
        }
    }

    /** Pin an app/folder to a custom page (creating one if needed). */
    private fun showAddToPageDialog(item: String, label: String) {
        val pages = store.customPages()
        if (pages.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Add $label to a page")
                .setMessage(
                    "No custom pages yet. Create one and $label " +
                        "will be pinned to it."
                )
                .setPositiveButton("Create page") { _, _ ->
                    showAddPageDialog(item, label)
                }
                .setNegativeButton("Cancel", null)
                .showTracked()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Add $label to…")
            .setItems(pages.map { page ->
                page.name + if (item in page.items) " (already there)" else ""
            }.toTypedArray()) { _, which ->
                val page = pages[which]
                if (item in page.items) {
                    Toast.makeText(
                        this, "$label is already on ${page.name}",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setItems
                }
                val lifetimeBefore = store.lifetimeSp
                store.pinToPage(page.id, item)
                Toast.makeText(
                    this,
                    "$label pinned to ${page.name} " +
                        earnCustomizationOnce("page-pin"),
                    Toast.LENGTH_LONG
                ).show()
                announceProgress(lifetimeBefore)
                setupAppGrid()
                refreshCompanionPanel()
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    /**
     * Create a custom page (cap: [HomePages.MAX_PAGES] total).
     * Optionally pins [thenPinItem] to it right away.
     */
    private fun showAddPageDialog(
        thenPinItem: String? = null,
        thenPinLabel: String? = null
    ) {
        if (store.customPages().size >= HomePages.MAX_CUSTOM_PAGES) {
            Toast.makeText(
                this,
                "Page limit reached (${HomePages.MAX_PAGES} pages) — " +
                    "delete a page to add another",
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
            .showTracked()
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
                    val lifetimeBefore = store.lifetimeSp
                    val page = store.addCustomPage(name)
                    if (page == null) {
                        Toast.makeText(
                            this, "Page limit reached", Toast.LENGTH_SHORT
                        ).show()
                        dialog.dismiss()
                        return@setOnClickListener
                    }
                    var feedback = earnCustomizationOnce("page-add")
                    if (thenPinItem != null) {
                        store.pinToPage(page.id, thenPinItem)
                        feedback += " " +
                            earnCustomizationOnce("page-pin")
                    }
                    Toast.makeText(
                        this,
                        if (thenPinLabel != null) {
                            "Page created — $thenPinLabel pinned to " +
                                "${page.name} $feedback"
                        } else {
                            "Page created: ${page.name} $feedback"
                        },
                        Toast.LENGTH_SHORT
                    ).show()
                    dialog.dismiss()
                    announceProgress(lifetimeBefore)
                    setupAppGrid()
                    refreshCompanionPanel()
                    val index = pageKeys.indexOf(page.id)
                    if (index >= 0) pager.post { goToPage(index, smooth = true) }
                }
            }
        }
    }

    /** Smallest "Page N" (N >= 3) not already taken. */
    private fun defaultPageName(): String {
        var n = 3
        while (pageNameTaken("Page $n")) n++
        return "Page $n"
    }

    private fun pageNameTaken(name: String, exceptId: String? = null): Boolean =
        name.equals("Folders", ignoreCase = true) ||
            name.equals("All apps", ignoreCase = true) ||
            store.customPages().any {
                it.id != exceptId && it.name.equals(name, ignoreCase = true)
            }

    /** Long-press empty space / a page header: manage pages. */
    private fun showPageOptionsDialog(key: String) {
        if (!store.homePagesEnabled) return
        val custom = store.customPages().firstOrNull { it.id == key }
        val options = mutableListOf<Pair<String, () -> Unit>>()
        if (widgetsAllowedOn(key)) {
            options.add("Add widget…" to { showWidgetPickerDialog(key) })
        }
        options.add("Add page…" to { showAddPageDialog() })
        if (store.homeStartPageKey != key) {
            options.add("Make this my start page" to {
                store.homeStartPageKey = key
                Toast.makeText(
                    this, "Start page: ${pageTitle(key)}", Toast.LENGTH_SHORT
                ).show()
            })
        }
        if (custom != null) {
            options.add("Rename page" to { showRenamePageDialog(custom) })
            val index = store.customPages().indexOfFirst { it.id == key }
            if (index > 0) {
                options.add("Move page left" to { movePage(key, -1) })
            }
            if (index in 0 until store.customPages().lastIndex) {
                options.add("Move page right" to { movePage(key, 1) })
            }
            options.add("Delete page" to { confirmDeletePage(custom) })
        }
        AlertDialog.Builder(this)
            .setTitle(pageTitle(key))
            .setItems(options.map { it.first }.toTypedArray()) { _, which ->
                options[which].second()
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    private fun movePage(pageId: String, delta: Int) {
        val lifetimeBefore = store.lifetimeSp
        if (!store.moveCustomPage(pageId, delta)) return
        Toast.makeText(
            this,
            // Flat key: page ids are timestamps, so delete+
            // recreate minted a fresh earn key (SP farm).
            "Page moved " + earnCustomizationOnce("page-move"),
            Toast.LENGTH_LONG
        ).show()
        announceProgress(lifetimeBefore)
        setupAppGrid()
        refreshCompanionPanel()
        val index = pageKeys.indexOf(pageId)
        if (index >= 0) pager.post { goToPage(index, smooth = false) }
    }

    private fun showRenamePageDialog(page: HomePages.CustomPage) {
        val input = EditText(this).apply { setText(page.name) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Rename page")
            .setView(input)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .showTracked()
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
                    val lifetimeBefore = store.lifetimeSp
                    store.renameCustomPage(page.id, name)
                    Toast.makeText(
                        this,
                        "Page renamed " +
                            earnCustomizationOnce("page-rename"),
                        Toast.LENGTH_LONG
                    ).show()
                    dialog.dismiss()
                    announceProgress(lifetimeBefore)
                    setupAppGrid()
                    refreshCompanionPanel()
                }
            }
        }
    }

    private fun confirmDeletePage(page: HomePages.CustomPage) {
        AlertDialog.Builder(this)
            .setTitle("Delete ${page.name}?")
            .setMessage(
                "The page goes away. Its apps and folders stay " +
                    "where they are — only the pins are removed. " +
                    "Widgets on the page are removed too."
            )
            .setPositiveButton("Delete") { _, _ ->
                store.widgetPlacements()
                    .filter { it.pageKey == page.id }
                    .forEach { deleteWidgetId(it.appWidgetId) }
                widgetAreaSignatures.clear()
                store.removeCustomPage(page.id)
                Toast.makeText(
                    this, "${page.name} deleted", Toast.LENGTH_SHORT
                ).show()
                setupAppGrid()
                refreshCompanionPanel()
                goToPage(currentPage, smooth = false)
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    /** Open a colored folder: its apps in a grid, tap to launch. */
    private fun showFolderDialog(folder: Folders.Folder, apps: List<ResolveInfo>) {
        if (apps.isEmpty()) {
            // In pages mode loose apps are not on the Folders
            // page, so name where to long-press one.
            val where = if (store.homePagesEnabled) {
                "long-press an app on the All apps page to move it here"
            } else {
                "long-press an app to move it here"
            }
            Toast.makeText(
                this,
                "${folder.name} is empty — $where",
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
                    // Never re-suggest putting it back where JP
                    // just took it out of (nag loop and SP farm) —
                    // but only when that folder is the one the
                    // companion would suggest. Removing it from
                    // some other folder says nothing about the
                    // suggested one, so that suggestion stays.
                    if (Folders.suggestFolderId(
                            app.activityInfo.packageName, label
                        ) == folder.id
                    ) {
                        store.dismissFolderSuggestion(
                            app.activityInfo.packageName
                        )
                    }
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
                        "move:${app.activityInfo.packageName}"
                    )
                Toast.makeText(
                    this, "$label → ${folders[which].name} $feedback",
                    Toast.LENGTH_LONG
                ).show()
                announceProgress(lifetimeBefore)
                setupAppGrid()
                refreshCompanionPanel()
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    /** Long-press a folder: rename, new folder, or pin to a page. */
    private fun showFolderOptionsDialog(
        folder: Folders.Folder,
        fromPageId: String?
    ) {
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options.add("Rename folder" to { showRenameFolderDialog(folder) })
        options.add("New folder" to { showNewFolderDialog() })
        if (store.homePagesEnabled) {
            options.add("Add to page…" to {
                showAddToPageDialog(HomePages.folderItem(folder.id), folder.name)
            })
            if (fromPageId != null) {
                options.add("Remove from this page" to {
                    removeItemFromPage(
                        fromPageId, HomePages.folderItem(folder.id), folder.name
                    )
                })
            }
        }
        AlertDialog.Builder(this)
            .setTitle(folder.name)
            .setItems(options.map { it.first }.toTypedArray()) { _, which ->
                options[which].second()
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
                            earnCustomizationOnce("folder-rename"),
                        Toast.LENGTH_LONG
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
                            earnCustomizationOnce("folder-create"),
                        Toast.LENGTH_LONG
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
        val requested = Companion.applyHintSp(store.level())
        // If today's move award for this app already paid, this
        // pays +0 and burns nothing — the cap must not block
        // the move itself until tomorrow.
        if (!store.hasEarnedToday("move:${app.activityInfo.packageName}") &&
            store.capRemainingToday() < requested
        ) {
            // Applying at the cap would burn this app's one-time
            // suggestion award for +0/partial; leave it for tomorrow.
            Toast.makeText(
                this,
                "Daily SP cap reached — this suggestion will " +
                    "still be here tomorrow",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val lifetimeBefore = store.lifetimeSp
        store.assignToFolder(app.activityInfo.packageName, folder.id)
        // Shares the manual-move key: a raw earn here let
        // apply → move elsewhere → remove → re-suggest farm the
        // cap with no net change, and double-dip the same app.
        val earned = store.earnOnceToday(
            "move:${app.activityInfo.packageName}", requested
        )
        currentFolderSuggestion = null
        val label = try {
            app.loadLabel(packageManager).toString()
        } catch (e: Exception) {
            app.activityInfo.packageName
        }
        Toast.makeText(
            this,
            "$label → ${folder.name} " + if (earned == null) {
                "+0 SP — already earned for that today"
            } else {
                store.awardFeedback(requested, earned)
            },
            Toast.LENGTH_LONG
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
        // bonus paid and announced here. Drop rolls run once per
        // level/stage crossed (guarded per level in the store, so
        // repeat calls here — every resume/earn — cannot re-roll
        // the same level), and a full-collection conversion that
        // crosses another level/stage gets its follow-up too.
        val progress = store.reconcileProgress(levelBefore)
        val bonus = progress.bonusSp
        val stageAfter = store.stage()
        pendingDrops.addAll(progress.drops)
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

        panelView.findViewById<TextView>(R.id.stageName).text =
            "${stage.name} · Level $level / ${Companion.MAX_LEVEL}"
        // Every owned upgrade shows, not just the fanciest, so a
        // lower purchase is never invisible after buying a higher one.
        val cosmetics = Companion.ownedUpgrades(store.unlockedItems())
        panelView.findViewById<TextView>(R.id.stageLook).text =
            if (cosmetics.isNotEmpty()) {
                "${stage.look} · " + cosmetics.joinToString(" · ") { it.name }
            } else {
                stage.look
            }
        panelView.findViewById<TextView>(R.id.stagePersonality).text =
            "Personality: ${stage.personality}"

        // Current look drives the background, accent and icon styles.
        applyLook(store.currentLook())

        panelView.findViewById<TextView>(R.id.spBalance).text =
            "${store.balanceSp} SP · ${store.lifetimeSp} lifetime · " +
                "${store.earnedToday()}/${store.dailyCap()} today"

        // Progress bar fills toward the next level; the line under
        // it also counts down to the next evolution.
        val progress = panelView.findViewById<ProgressBar>(R.id.stageProgress)
        val progressText = panelView.findViewById<TextView>(R.id.stageProgressText)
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
        // customizable per unlocked stage (tap the avatar).
        panelView.findViewById<CompanionAvatarView>(R.id.companionIcon).setAvatar(
            stageName = stage.name,
            custom = store.avatarCustomizationFor(stage.name),
            // Current look's secondary accent colors the classic aura.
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
        panelView.findViewById<ProgressBar>(R.id.stageProgress).progressTintList =
            ColorStateList.valueOf(accent)
        // Lifted accent, like app labels: the darkest drop-look
        // accents (Blood Moon, Velvet Noir) were ~2.5:1 on the
        // near-black panel as raw accent text.
        panelView.findViewById<TextView>(R.id.spBalance)
            .setTextColor(AppAdapter.labelColor(look))

        val banner = panelView.findViewById<TextView>(R.id.rotationBanner)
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
                    startActivity(
                        AvatarCustomizeActivity.intent(this, stage.name)
                    )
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
                // Dismissing is permanent, so say so; only the
                // info-only streak is a plain "Not now".
                dismissHintButton.text =
                    if (suggestion.kind == "streak") "Not now"
                    else "Don't suggest again"
                dismissHintButton.visibility = View.VISIBLE
                return
            }
        }
        // Then folder suggestions: confirm-before-apply, one at a
        // time, dismissing is permanent for that app. One ignored
        // since an earlier day yields today to a plain hint
        // (marker cleared, so it is back tomorrow) instead of
        // starving hints indefinitely.
        var folderSuggestion = nextFolderSuggestion()
        if (folderSuggestion != null) {
            val shown = store.folderSuggestionShown()
            val yielded = store.folderSuggestionYielded()
            val pkg = folderSuggestion.first.activityInfo.packageName
            val today = LocalDate.now().toString()
            when {
                // Yielded earlier today: stay yielded all day,
                // not just for one panel refresh.
                yielded != null && yielded.second == pkg &&
                    yielded.first == today ->
                    folderSuggestion = null
                shown != null && shown.second == pkg &&
                    shown.first < today -> {
                    store.clearFolderSuggestionShown()
                    store.markFolderSuggestionYielded(pkg)
                    folderSuggestion = null
                }
                else -> store.markFolderSuggestionShown(pkg)
            }
        }
        if (folderSuggestion != null) {
            currentFolderSuggestion = folderSuggestion
            currentSuggestion = null
            currentHint = null
            val (app, folder) = folderSuggestion
            hintText.text = "Your companion suggests putting " +
                "${app.loadLabel(packageManager)} in your ${folder.name} folder."
            // The move key may already have paid today (manual
            // move, then remove): do not promise SP that will
            // not pay.
            val movePaid = store.hasEarnedToday(
                "move:${app.activityInfo.packageName}"
            )
            applyHintButton.text = if (movePaid) {
                "Put in ${folder.name} (+0 SP — already earned today)"
            } else {
                "Put in ${folder.name} (+${Companion.applyHintSp(level)} SP)"
            }
            applyHintButton.visibility = View.VISIBLE
            dismissHintButton.text = "Don't suggest again"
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
        dismissHintButton.text = "Don't suggest again"
        dismissHintButton.visibility = View.VISIBLE
    }

    /** Apply the shown suggestion: earn SP, and make the change it suggested. */
    private fun applyCurrentSuggestion() {
        val suggestion = currentSuggestion ?: return
        val requested = Companion.applyHintSp(store.level())
        if (store.capRemainingToday() < requested) {
            // Applied ids are permanent: applying at the cap would
            // burn this suggestion's award for +0/partial forever.
            Toast.makeText(
                this,
                "Daily SP cap reached — this suggestion will " +
                    "still be here tomorrow",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val lifetimeBefore = store.lifetimeSp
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
        val requested = Companion.applyHintSp(store.level())
        if (store.capRemainingToday() < requested) {
            // Same permanent-applied burn as suggestions: defer.
            Toast.makeText(
                this,
                "Daily SP cap reached — this hint will still " +
                    "be here tomorrow",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        // Applying a hint earns SP and records the suggested item as in use.
        val lifetimeBefore = store.lifetimeSp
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
    // --- Home-page widgets ---
    // Add: "+ Widget" in a page header or long-press empty
    // space -> "Add widget…". Bind via bindAppWidgetIdIfAllowed,
    // else the system ACTION_APPWIDGET_BIND permission screen
    // (BIND_APPWIDGET itself is signature-level, never declared).
    // Configure activity runs when the provider has one. Every
    // cancel/failure deletes the allocated id — no leaks.
    // Edit: small ✎ handle on each widget (resize/remove), so
    // the widget's own taps/long-presses are never stolen.

    private fun widgetsAllowedOn(key: String): Boolean =
        key != HomePages.KEY_ALL_APPS

    /** Placements shown on [key]; legacy home shows Folders widgets. */
    private fun placementsForPage(
        key: String,
        all: List<HomeWidgets.Placement>
    ): List<HomeWidgets.Placement> = when (key) {
        HomePages.KEY_LEGACY -> all.filter {
            it.pageKey == HomePages.KEY_HOME ||
                it.pageKey == HomePages.KEY_LEGACY
        }
        else -> all.filter { it.pageKey == key }
    }

    /**
     * Rebuild each page's widget area if its placements changed.
     * Host views are cached by id and re-parented, not recreated.
     * Widgets on a deleted custom page are cleaned up (id
     * deleted). Valid keys come from the saved pages, not the
     * visible ones, so the sweep also runs with pages off (a page
     * deleted in Settings then still frees its widgets) while
     * widgets on existing custom pages stay saved for when pages
     * return.
     */
    private fun refreshWidgets(keys: List<String>) {
        var all = store.widgetPlacements()
        val validKeys = setOf(HomePages.KEY_HOME, HomePages.KEY_LEGACY) +
            store.customPages().map { it.id }
        val orphans = all.filter { it.pageKey !in validKeys }
        if (orphans.isNotEmpty()) {
            orphans.forEach { deleteWidgetId(it.appWidgetId) }
            all = all.filter { it.pageKey in validKeys }
        }
        val liveIds = all.map { it.appWidgetId }.toSet()
        widgetViews.keys.retainAll(liveIds)
        for (key in keys) {
            val area = pageWidgetAreas[key] ?: continue
            val placements = if (widgetsAllowedOn(key)) {
                placementsForPage(key, all)
            } else {
                emptyList()
            }
            val signature = HomeWidgets.encode(placements)
            // A placement with no cached host view is showing the
            // unavailable placeholder; rebuild so a provider that
            // came back (reinstalled/re-enabled) is picked up
            // instead of the placeholder sticking for days.
            if (widgetAreaSignatures[key] == signature &&
                placements.all { it.appWidgetId in widgetViews }
            ) {
                continue
            }
            widgetAreaSignatures[key] = signature
            area.removeAllViews()
            for (placement in placements) {
                area.addView(widgetRow(placement))
            }
            area.visibility =
                if (placements.isEmpty()) View.GONE else View.VISIBLE
            // A custom page with only widgets is not "empty".
            if (placements.isNotEmpty()) {
                pageEmptyHints[key]?.visibility = View.GONE
            }
        }
    }

    private fun deleteWidgetId(appWidgetId: Int) {
        try {
            appWidgetHost.deleteAppWidgetId(appWidgetId)
        } catch (e: Exception) {
            // Already gone; placement removal still proceeds.
        }
        store.removeWidgetPlacement(appWidgetId)
        widgetViews.remove(appWidgetId)
    }

    /** One widget row: host view sized by cells + ✎ edit handle. */
    private fun widgetRow(
        placement: HomeWidgets.Placement
    ): View {
        val density = resources.displayMetrics.density
        val heightPx = (HomeWidgets.cellsToDp(placement.heightCells) *
            density).toInt()
        val frame = FrameLayout(this)
        val content = widgetContentView(placement)
        (content.parent as? ViewGroup)?.removeView(content)
        frame.addView(
            content,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        val handle = Button(this).apply {
            text = "✎"
            textSize = 13f
            minWidth = 0
            minimumWidth = 0
            setPadding(0, 0, 0, 0)
            alpha = 0.85f
            contentDescription = "Widget options"
            setOnClickListener { showWidgetOptionsDialog(placement) }
        }
        frame.addView(
            handle,
            FrameLayout.LayoutParams(
                (36 * density).toInt(), (36 * density).toInt(),
                Gravity.TOP or Gravity.END
            )
        )
        // Width by cells: weighted row with a spacer, so a 2-cell
        // widget takes half the page width on any screen.
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * density).toInt() }
        }
        row.addView(
            frame,
            LinearLayout.LayoutParams(
                0, heightPx, placement.widthCells.toFloat()
            )
        )
        val spacerCells = HomeWidgets.MAX_CELLS - placement.widthCells
        if (spacerCells > 0) {
            row.addView(
                View(this),
                LinearLayout.LayoutParams(
                    0, heightPx, spacerCells.toFloat()
                )
            )
        }
        return row
    }

    /**
     * Cached host view for a placement, or a removable
     * placeholder when the provider app is gone / the id no
     * longer resolves. Never crashes the home screen.
     */
    private fun widgetContentView(
        placement: HomeWidgets.Placement
    ): View {
        widgetViews[placement.appWidgetId]?.let { return it }
        val info = try {
            appWidgetManager.getAppWidgetInfo(placement.appWidgetId)
        } catch (e: Exception) {
            null
        }
        if (info != null &&
            info.provider.flattenToString() == placement.provider
        ) {
            try {
                val hostView = appWidgetHost.createView(
                    this, placement.appWidgetId, info
                )
                hostView.setAppWidget(placement.appWidgetId, info)
                updateWidgetSize(hostView, placement)
                // Only real host views are cached; caching the
                // placeholder made it permanent (see refreshWidgets).
                widgetViews[placement.appWidgetId] = hostView
                return hostView
            } catch (e: Exception) {
                // Fall through to the placeholder.
            }
        }
        return widgetPlaceholder(placement)
    }

    private fun widgetPlaceholder(
        placement: HomeWidgets.Placement
    ): View {
        val density = resources.displayMetrics.density
        val appName = placement.provider.substringBefore('/')
        return TextView(this).apply {
            text = "Widget unavailable — $appName is gone.\n" +
                "Tap ✎ to remove it."
            textSize = 14f
            setTextColor(getColor(R.color.text_secondary))
            gravity = Gravity.CENTER
            setPadding(
                (12 * density).toInt(), (12 * density).toInt(),
                (12 * density).toInt(), (12 * density).toInt()
            )
            setBackgroundResource(R.drawable.card_background)
        }
    }

    @Suppress("DEPRECATION")
    private fun updateWidgetSize(
        hostView: AppWidgetHostView,
        placement: HomeWidgets.Placement
    ) {
        val metrics = resources.displayMetrics
        val pageWidthDp = metrics.widthPixels / metrics.density - 32f
        val widthDp = (pageWidthDp * placement.widthCells /
            HomeWidgets.MAX_CELLS).toInt().coerceAtLeast(40)
        val heightDp = HomeWidgets.cellsToDp(placement.heightCells)
        try {
            hostView.updateAppWidgetSize(
                null, widthDp, heightDp, widthDp, heightDp
            )
        } catch (e: Exception) {
            // Sizing hint only; the view still renders.
        }
    }

    private fun showWidgetOptionsDialog(
        placement: HomeWidgets.Placement
    ) {
        val label = widgetLabel(placement)
        AlertDialog.Builder(this)
            .setTitle(label)
            .setItems(arrayOf("Resize…", "Remove widget")) { _, which ->
                if (which == 0) {
                    showWidgetResizeDialog(placement)
                } else {
                    confirmRemoveWidget(placement, label)
                }
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    private fun widgetLabel(placement: HomeWidgets.Placement): String {
        val info = try {
            appWidgetManager.getAppWidgetInfo(placement.appWidgetId)
        } catch (e: Exception) {
            null
        }
        // loadLabel throws if the provider vanished mid-call.
        return try {
            info?.loadLabel(packageManager)
        } catch (e: Exception) {
            null
        } ?: placement.provider.substringBefore('/')
    }

    private fun confirmRemoveWidget(
        placement: HomeWidgets.Placement,
        label: String
    ) {
        AlertDialog.Builder(this)
            .setTitle("Remove $label?")
            .setMessage("The widget comes off this page.")
            .setPositiveButton("Remove") { _, _ ->
                deleteWidgetId(placement.appWidgetId)
                widgetAreaSignatures.clear()
                Toast.makeText(
                    this, "$label removed", Toast.LENGTH_SHORT
                ).show()
                setupAppGrid()
                refreshCompanionPanel()
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    private fun showWidgetResizeDialog(
        placement: HomeWidgets.Placement
    ) {
        val info = try {
            appWidgetManager.getAppWidgetInfo(placement.appWidgetId)
        } catch (e: Exception) {
            null
        }
        val widths = cellRange(
            minDp = info?.minWidth ?: 0,
            maxDp = info?.maxResizeWidth ?: 0,
            resizable = info == null ||
                info.resizeMode and
                AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0,
            current = placement.widthCells
        )
        val heights = cellRange(
            minDp = info?.minHeight ?: 0,
            maxDp = info?.maxResizeHeight ?: 0,
            resizable = info == null ||
                info.resizeMode and
                AppWidgetProviderInfo.RESIZE_VERTICAL != 0,
            current = placement.heightCells
        )
        val sizes = widths.flatMap { w ->
            heights.map { h -> w to h }
        }
        AlertDialog.Builder(this)
            .setTitle("Widget size (width × height)")
            .setItems(sizes.map { (w, h) ->
                "$w × $h" + if (w == placement.widthCells &&
                    h == placement.heightCells
                ) {
                    " (current)"
                } else {
                    ""
                }
            }.toTypedArray()) { _, which ->
                val (w, h) = sizes[which]
                if (w == placement.widthCells &&
                    h == placement.heightCells
                ) {
                    return@setItems
                }
                if (!store.resizeWidgetPlacement(
                        placement.appWidgetId, w, h
                    )
                ) {
                    Toast.makeText(
                        this,
                        "Too tall for this page — remove or shrink " +
                            "another widget first",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setItems
                }
                // Force the area (and size hint) to rebuild.
                widgetViews.remove(placement.appWidgetId)
                widgetAreaSignatures.clear()
                setupAppGrid()
                refreshCompanionPanel()
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    /** Allowed cell counts for one dimension of a widget. */
    private fun cellRange(
        minDp: Int,
        maxDp: Int,
        resizable: Boolean,
        current: Int
    ): List<Int> {
        if (!resizable) return listOf(current)
        val min = HomeWidgets.dpToCells(minDp)
        val max = if (maxDp > 0) {
            HomeWidgets.dpToCells(maxDp)
        } else {
            HomeWidgets.MAX_CELLS
        }
        val lo = minOf(min, current)
        val hi = maxOf(max, current)
            .coerceAtMost(HomeWidgets.MAX_CELLS)
        return (lo..hi).toList().ifEmpty { listOf(current) }
    }

    /**
     * Widget picker: installed home-screen providers grouped by
     * app (sorted app, then widget), searchable, with size.
     */
    private fun showWidgetPickerDialog(pageKey: String) {
        val targetKey = if (pageKey == HomePages.KEY_LEGACY) {
            HomePages.KEY_HOME
        } else {
            pageKey
        }
        val existing = store.widgetPlacements()
            .filter { it.pageKey == targetKey }
        if (existing.size >= HomeWidgets.MAX_PER_PAGE) {
            Toast.makeText(
                this,
                "Widget limit on this page " +
                    "(${HomeWidgets.MAX_PER_PAGE}) — remove one first",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val providers = try {
            appWidgetManager.installedProviders
        } catch (e: Exception) {
            emptyList()
        }.filter {
            it.widgetCategory and
                AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0
        }.map { info ->
            val appLabel = try {
                packageManager.getApplicationLabel(
                    packageManager.getApplicationInfo(
                        info.provider.packageName, 0
                    )
                ).toString()
            } catch (e: Exception) {
                info.provider.packageName
            }
            val widgetLabel = try {
                info.loadLabel(packageManager)
            } catch (e: Exception) {
                appLabel
            }
            Triple(appLabel, widgetLabel, info)
        }.sortedWith(
            compareBy(
                { it.first.lowercase() }, { it.second.lowercase() }
            )
        )
        if (providers.isEmpty()) {
            Toast.makeText(
                this, "No widgets found on this phone",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val density = resources.displayMetrics.density
        val search = EditText(this).apply {
            hint = "Search widgets"
            setSingleLine(true)
        }
        val list = ListView(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                (16 * density).toInt(), (8 * density).toInt(),
                (16 * density).toInt(), 0
            )
            addView(search)
            addView(
                list,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (420 * density).toInt()
                )
            )
        }
        var shown = providers
        fun rowText(entry: Triple<String, String, AppWidgetProviderInfo>):
            String {
            val info = entry.third
            val w = HomeWidgets.dpToCells(info.minWidth)
            val h = HomeWidgets.dpToCells(info.minHeight)
            return "${entry.first} — ${entry.second}  ($w×$h)"
        }
        val adapter = ArrayAdapter(
            this, android.R.layout.simple_list_item_1,
            shown.map { rowText(it) }
        )
        list.adapter = adapter
        val dialog = AlertDialog.Builder(this)
            .setTitle("Add widget to ${pageTitle(pageKey)}")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .showTracked()
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int, count: Int, after: Int
            ) = Unit

            override fun onTextChanged(
                s: CharSequence?, start: Int, before: Int, count: Int
            ) = Unit

            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString()?.trim()?.lowercase()
                    .orEmpty()
                shown = if (query.isEmpty()) {
                    providers
                } else {
                    providers.filter {
                        it.first.lowercase().contains(query) ||
                            it.second.lowercase().contains(query)
                    }
                }
                adapter.clear()
                adapter.addAll(shown.map { rowText(it) })
                adapter.notifyDataSetChanged()
            }
        })
        list.setOnItemClickListener { _, _, position, _ ->
            val info = shown.getOrNull(position)?.third
                ?: return@setOnItemClickListener
            dialog.dismiss()
            startAddWidget(targetKey, info)
        }
    }

    /** Allocate an id and bind it (system permission if needed). */
    private fun startAddWidget(
        pageKey: String,
        info: AppWidgetProviderInfo
    ) {
        // A stale pending add (killed mid-flow) is cleaned first.
        store.pendingWidget?.let { deleteWidgetId(it.appWidgetId) }
        val appWidgetId = try {
            appWidgetHost.allocateAppWidgetId()
        } catch (e: Exception) {
            Toast.makeText(
                this, "Could not add that widget", Toast.LENGTH_LONG
            ).show()
            return
        }
        val placement = HomeWidgets.Placement(
            pageKey = pageKey,
            appWidgetId = appWidgetId,
            provider = info.provider.flattenToString(),
            widthCells = HomeWidgets.dpToCells(info.minWidth),
            heightCells = HomeWidgets.dpToCells(info.minHeight)
        )
        if (!HomeWidgets.fits(store.widgetPlacements(), placement)) {
            deleteWidgetId(appWidgetId)
            Toast.makeText(
                this,
                "No room for that widget on this page — remove " +
                    "or shrink another widget first",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        store.pendingWidget = placement
        val bound = try {
            appWidgetManager.bindAppWidgetIdIfAllowed(
                appWidgetId, info.provider
            )
        } catch (e: Exception) {
            false
        }
        if (bound) {
            afterWidgetBound()
            return
        }
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            .putExtra(
                AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider
            )
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_BIND_WIDGET)
        } catch (e: Exception) {
            cancelPendingWidget("Could not add that widget")
        }
    }

    /** Bound: run the provider's configure screen if it has one. */
    private fun afterWidgetBound() {
        val pending = store.pendingWidget ?: return
        val info = try {
            appWidgetManager.getAppWidgetInfo(pending.appWidgetId)
        } catch (e: Exception) {
            null
        }
        if (info == null) {
            cancelPendingWidget("Could not add that widget")
            return
        }
        val configure = info.configure
        if (configure == null) {
            finishPendingWidget()
            return
        }
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .setComponent(configure)
            .putExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID, pending.appWidgetId
            )
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_CONFIGURE_WIDGET)
        } catch (e: Exception) {
            // Configure screen missing: place it unconfigured
            // rather than losing the widget entirely.
            finishPendingWidget()
        }
    }

    private fun finishPendingWidget() {
        val pending = store.pendingWidget ?: return
        store.pendingWidget = null
        if (!store.addWidgetPlacement(pending)) {
            deleteWidgetId(pending.appWidgetId)
            Toast.makeText(
                this, "No room for that widget on this page",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val lifetimeBefore = store.lifetimeSp
        val label = widgetLabel(pending)
        Toast.makeText(
            this,
            "$label widget added " +
                earnCustomizationOnce("widget-add"),
            Toast.LENGTH_LONG
        ).show()
        announceProgress(lifetimeBefore)
        widgetAreaSignatures.clear()
        setupAppGrid()
        refreshCompanionPanel()
        val index = pageKeys.indexOf(
            if (store.homePagesEnabled) {
                pending.pageKey
            } else {
                HomePages.KEY_LEGACY
            }
        )
        if (index >= 0) pager.post { goToPage(index, smooth = true) }
    }

    private fun cancelPendingWidget(message: String) {
        val pending = store.pendingWidget
        store.pendingWidget = null
        if (pending != null) deleteWidgetId(pending.appWidgetId)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

}
