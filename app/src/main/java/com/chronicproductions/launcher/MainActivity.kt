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
import android.widget.Toast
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
            if (currentSuggestion != null) applyCurrentSuggestion() else applyCurrentHint()
        }
        dismissHintButton.setOnClickListener {
            // Dismissing a suggestion records it, so the companion
            // doesn't nag with the same one again.
            currentSuggestion?.let { store.markSuggestionShown(it.id) }
            store.markHintShown()
            showHint()
        }
        findViewById<Button>(R.id.settingsButton).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        setupAppGrid()
        setupDock()
        refreshCompanionPanel()
    }

    override fun onResume() {
        super.onResume()
        // Re-applies the current look (in case rotation settings or the
        // "Change my look now" button were used in Settings).
        setupAppGrid()
        setupDock()
        refreshCompanionPanel()
    }

    private fun loadLaunchableApps(): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
    }

    private fun setupAppGrid() {
        val apps = loadLaunchableApps()
        val grid = findViewById<RecyclerView>(R.id.appGrid)
        grid.layoutManager = GridLayoutManager(this, 4)
        grid.adapter = AppAdapter(this, apps, store.currentLook()) { app -> launchApp(app) }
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
        val rest = allApps.filter { it.activityInfo.packageName !in pinnedPackages }
        val dockApps = (pinned + rest).take(4)
        val dock = findViewById<RecyclerView>(R.id.dockGrid)
        dock.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        dock.adapter = AppAdapter(this, dockApps, store.currentLook()) { app -> launchApp(app) }
    }

    private fun launchApp(app: ResolveInfo) {
        // Record the launch locally: the companion learns which apps get
        // opened and when, so its weekly suggestions match real use.
        store.recordAppLaunch(
            app.activityInfo.packageName,
            app.loadLabel(packageManager).toString()
        )
        val intent = packageManager.getLaunchIntentForPackage(app.activityInfo.packageName)
        if (intent != null) startActivity(intent)
    }

    /**
     * After earning SP: announce a level-up, and pay the one-time
     * bonus + announce it when an evolution stage is reached
     * (Glow at 20, Flare 40, Nova 60, Quasar 80, Zenith 99).
     */
    private fun announceProgress(lifetimeBefore: Int) {
        val levelBefore = Companion.levelFor(lifetimeBefore)
        val stageBefore = Companion.stageFor(lifetimeBefore)
        val stageAfter = store.stage()
        if (stageAfter.level > stageBefore.level) {
            val bonus = store.awardEvolutionBonus(stageAfter.level)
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
            "${store.balanceSp} SP · ${store.lifetimeSp} lifetime"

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

        // The companion's look changes with evolution: monochrome dot
        // at Spark, then a new accent color and a slightly larger
        // shape at each evolution, gold at Zenith.
        val icon = findViewById<ImageView>(R.id.companionIcon)
        val stageIndex = Companion.STAGES.indexOf(stage)
        val tintHex = when (stage.name) {
            "Glow" -> "#7C6CFF"
            "Flare" -> "#FF8A5C"
            "Nova" -> "#E06A7A"
            "Quasar" -> "#6CC4FF"
            "Zenith" -> "#FFD166"
            else -> "#9A9A9A" // Spark
        }
        icon.setColorFilter(Color.parseColor(tintHex))
        val scale = 1.0f + stageIndex * 0.08f
        icon.scaleX = scale
        icon.scaleY = scale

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
        val background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.parseColor(look.backgroundTopHex),
                Color.parseColor(look.backgroundBottomHex)
            )
        )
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

    /**
     * Today's hint, in the companion panel. First the weekly suggestion
     * (usage-based, stage-matched, only on due days), then today's hint
     * from the starter-pack pool, rotated by day of year so it is
     * different each day. Max one hint per day — never nagging.
     */
    private fun showHint() {
        val level = store.level()
        if (!store.canShowHint()) {
            hintText.text = "No more hints today — your companion already shared " +
                "${store.hintsShownToday()}."
            applyHintButton.visibility = View.GONE
            dismissHintButton.visibility = View.GONE
            currentHint = null
            currentSuggestion = null
            return
        }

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
        val earned = store.earn(Companion.applyHintSp(store.level()))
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
        Toast.makeText(this, "Suggestion applied +$earned SP", Toast.LENGTH_SHORT).show()
        announceProgress(lifetimeBefore)
        refreshCompanionPanel()
    }

    private fun applyCurrentHint() {
        val hint = currentHint ?: return
        // Applying a hint earns SP and records the suggested item as in use.
        val lifetimeBefore = store.lifetimeSp
        val earned = store.earn(Companion.applyHintSp(store.level()))
        when (hint.kind) {
            "font" -> store.currentFont = hint.about
            "icon" -> store.currentIcon = hint.about
            "combo" -> {
                store.currentFont = "Condensed"
                store.currentIcon = "Outline Icons"
            }
        }
        store.markHintShown()
        Toast.makeText(this, "Hint applied +$earned SP", Toast.LENGTH_SHORT).show()
        announceProgress(lifetimeBefore)
        refreshCompanionPanel()
    }
}
