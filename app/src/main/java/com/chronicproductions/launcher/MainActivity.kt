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

/**
 * Home screen: app grid, dock, and the AI companion panel.
 * Set this activity as the default Home app to use Chronic Launcher.
 *
 * On launch the companion also runs its automatic look rotation
 * (see ThemeRotation): if a new look is due, it applies it on its own
 * and announces it in the companion panel.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var store: CompanionStore
    private lateinit var hintText: TextView
    private lateinit var applyHintButton: Button
    private lateinit var dismissHintButton: Button
    private var currentHint: Companion.Hint? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = CompanionStore(this)

        // Daily check-in (+5 SP, streak bonus at 7 days) and level-up bonus.
        val stageBefore = Companion.stageFor(store.lifetimeSp)
        val checkIn = store.dailyCheckIn()
        if (checkIn > 0) {
            Toast.makeText(this, "Daily check-in +$checkIn SP", Toast.LENGTH_SHORT).show()
        }
        val stageAfter = Companion.stageFor(store.lifetimeSp)
        if (stageAfter.level > stageBefore.level) {
            store.awardLevelUpBonus(stageAfter.level)
            Toast.makeText(
                this,
                "Level up! Your companion evolved into ${stageAfter.name} (+${Companion.SP_LEVEL_UP_BONUS} SP)",
                Toast.LENGTH_LONG
            ).show()
        }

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

        applyHintButton.setOnClickListener { applyCurrentHint() }
        dismissHintButton.setOnClickListener {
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
        // Dock: the first four apps, in alphabetical order for v1.
        val dockApps = loadLaunchableApps().take(4)
        val dock = findViewById<RecyclerView>(R.id.dockGrid)
        dock.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        dock.adapter = AppAdapter(this, dockApps, store.currentLook()) { app -> launchApp(app) }
    }

    private fun launchApp(app: ResolveInfo) {
        val intent = packageManager.getLaunchIntentForPackage(app.activityInfo.packageName)
        if (intent != null) startActivity(intent)
    }

    /** Companion panel: skill points, level, evolution stage, progress, today's hint. */
    private fun refreshCompanionPanel() {
        val stage = Companion.stageFor(store.lifetimeSp)
        val next = Companion.nextStage(store.lifetimeSp)

        findViewById<TextView>(R.id.stageName).text =
            "${stage.name} · Level ${stage.level}"
        findViewById<TextView>(R.id.stageLook).text = stage.look
        findViewById<TextView>(R.id.stagePersonality).text =
            "Personality: ${stage.personality}"

        // Current look drives the background, accent and icon styles.
        applyLook(store.currentLook())

        findViewById<TextView>(R.id.spBalance).text =
            "${store.balanceSp} SP · ${store.lifetimeSp} lifetime"

        val progress = findViewById<ProgressBar>(R.id.stageProgress)
        val progressText = findViewById<TextView>(R.id.stageProgressText)
        if (next != null) {
            val into = store.lifetimeSp - stage.minLifetimeSp
            val span = next.minLifetimeSp - stage.minLifetimeSp
            progress.max = span
            progress.progress = into
            progressText.text = "${Companion.spToNextStage(store.lifetimeSp)} SP to ${next.name}"
        } else {
            progress.max = 1
            progress.progress = 1
            progressText.text = "Max evolution reached"
        }

        // The companion's look changes with evolution: monochrome dot at Spark,
        // accent color from Glow on, slightly larger as it evolves.
        val icon = findViewById<ImageView>(R.id.companionIcon)
        val tint = if (stage.level >= 5) {
            Color.parseColor("#7C6CFF")
        } else {
            Color.parseColor("#9A9A9A")
        }
        icon.setColorFilter(tint)
        val scale = 1.0f + (stage.level - 1) * 0.02f
        icon.scaleX = scale
        icon.scaleY = scale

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

    private fun showHint() {
        val stage = Companion.stageFor(store.lifetimeSp)
        if (!store.canShowHint()) {
            hintText.text = "No hint today — your companion already shared one."
            applyHintButton.visibility = View.GONE
            dismissHintButton.visibility = View.GONE
            currentHint = null
            return
        }
        val hints = Companion.hintsFor(stage.level, store.currentFont, store.currentIcon)
        currentHint = hints.firstOrNull()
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

    private fun applyCurrentHint() {
        val hint = currentHint ?: return
        // Applying a hint earns +15 SP and records the suggested item as in use.
        store.earn(Companion.SP_APPLY_HINT)
        when (hint.kind) {
            "font" -> store.currentFont = hint.about
            "icon" -> store.currentIcon = hint.about
            "combo" -> {
                store.currentFont = "Condensed"
                store.currentIcon = "Outline Icons"
            }
        }
        store.markHintShown()
        Toast.makeText(this, "Hint applied +${Companion.SP_APPLY_HINT} SP", Toast.LENGTH_SHORT).show()
        refreshCompanionPanel()
    }
}
