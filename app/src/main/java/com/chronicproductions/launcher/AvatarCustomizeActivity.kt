package com.chronicproductions.launcher

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * Customize avatar screen: live preview pinned on top, scrollable
 * option sections below (palette, eyes, mouth, wings, accessory,
 * aura, blush, crest, background). Browsing only changes the
 * draft preview — nothing is saved and no SP is paid until Apply.
 * Cancel/back discards the draft.
 *
 * Premium-tier options show locked ("Premium — coming soon") and
 * cannot be equipped until a future paid pack sets the entitlement
 * flag. No purchase flow exists yet, on purpose ($0 rule).
 */
// NOTE: this class has a companion object, which shadows the
// top-level Companion object — references to it below must stay
// fully qualified (com.chronicproductions.launcher.Companion).
class AvatarCustomizeActivity : AppCompatActivity() {

    private lateinit var store: CompanionStore
    private var stageName: String = "Spark"
    // Drafts per stage for this session, so switching stages does
    // not lose unsaved picks.
    private val drafts = mutableMapOf<String, AvatarCustomization.Customization>()

    private val draft: AvatarCustomization.Customization
        get() = drafts.getOrPut(stageName) { store.avatarCustomizationFor(stageName) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_avatar_customize)
        store = CompanionStore(this)

        val requested = intent.getStringExtra(EXTRA_STAGE)
        // Recreation (rotation, process death) restores the stage
        // and every unsaved draft instead of discarding them.
        val restoredStage = savedInstanceState?.getString(STATE_STAGE)
        stageName = com.chronicproductions.launcher.Companion.STAGES.firstOrNull {
            it.name == (restoredStage ?: requested) &&
                store.level() >= it.level
        }?.name ?: store.stage().name
        if (savedInstanceState != null) {
            for (stage in com.chronicproductions.launcher.Companion.STAGES) {
                if (store.level() < stage.level) continue
                val encoded =
                    savedInstanceState.getString(STATE_DRAFT_PREFIX + stage.name)
                        ?: continue
                var restored = AvatarCustomization.decode(
                    encoded, store.avatarCustomizationFor(stage.name)
                )
                if (!store.premiumAvatarPackUnlocked() &&
                    restored.usesPremium()
                ) {
                    restored = AvatarCustomization.withoutPremium(
                        restored,
                        AvatarCustomization.defaultFor(
                            stage.name, store.avatarFor(stage.name)
                        )
                    )
                }
                drafts[stage.name] = restored.normalized()
            }
        }

        findViewById<Button>(R.id.customizeCancelButton).setOnClickListener { finish() }
        findViewById<Button>(R.id.customizeResetButton).setOnClickListener {
            drafts[stageName] = AvatarCustomization.stageDefault(stageName)
            refresh()
            Toast.makeText(
                this,
                "Reset to $stageName default — tap Apply to keep it",
                Toast.LENGTH_SHORT
            ).show()
        }
        findViewById<Button>(R.id.customizeApplyButton).setOnClickListener { apply() }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (!::store.isInitialized) return
        // Returning from Home: a check-in may have unlocked a
        // stage and auto-rotation may have changed the look
        // accent. Refresh preview + stage row only, so scroll
        // and unsaved drafts are untouched.
        findViewById<CompanionAvatarView>(R.id.customizePreview)
            .setAvatar(stageName, draft, store.currentLook().accent2Hex)
        buildStageRow()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // singleTop: a rapid second stage tap in Settings lands
        // here; without this it opened the first stage tapped.
        val requested = intent.getStringExtra(EXTRA_STAGE)
        val stage = com.chronicproductions.launcher.Companion.STAGES
            .firstOrNull { it.name == requested && store.level() >= it.level }
        if (stage != null && stage.name != stageName) {
            stageName = stage.name
            refresh()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_STAGE, stageName)
        for ((stage, draft) in drafts) {
            outState.putString(STATE_DRAFT_PREFIX + stage, draft.encode())
        }
    }

    private fun refresh() {
        val preview = findViewById<CompanionAvatarView>(R.id.customizePreview)
        preview.setAvatar(stageName, draft, store.currentLook().accent2Hex)
        val stage = com.chronicproductions.launcher.Companion.STAGES.first { it.name == stageName }
        findViewById<TextView>(R.id.customizeStageLabel).text =
            "$stageName · Level ${stage.level} avatar"
        buildStageRow()
        buildSections()
    }

    private fun buildStageRow() {
        val row = findViewById<LinearLayout>(R.id.customizeStageRow)
        row.removeAllViews()
        val level = store.level()
        for (stage in com.chronicproductions.launcher.Companion.STAGES) {
            val unlocked = level >= stage.level
            val button = Button(this).apply {
                text = if (stage.name == stageName) "✓ ${stage.name}" else stage.name
                textSize = 12f
                isEnabled = unlocked
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
                setOnClickListener {
                    stageName = stage.name
                    refresh()
                }
            }
            row.addView(button)
        }
    }

    private fun buildSections() {
        val container = findViewById<LinearLayout>(R.id.customizeSections)
        container.removeAllViews()
        val current = draft

        addPaletteSection(container, current)
        addOptionSection(container, "Eyes", AvatarCustomization.EYES, current.eyeId) {
            drafts[stageName] = draft.copy(eyeId = it)
        }
        addOptionSection(container, "Mouth", AvatarCustomization.MOUTHS, current.mouthId) {
            drafts[stageName] = draft.copy(mouthId = it)
        }
        addOptionSection(container, "Wings", AvatarCustomization.WINGS, current.wingId) {
            drafts[stageName] = draft.copy(wingId = it)
        }
        addOptionSection(
            container, "Accessory", AvatarCustomization.ACCESSORIES, current.accessoryId
        ) {
            drafts[stageName] = draft.copy(accessoryId = it)
        }
        addOptionSection(container, "Aura", AvatarCustomization.AURAS, current.auraId) {
            drafts[stageName] = draft.copy(auraId = it)
        }
        addOptionSection(
            container, "Blush",
            listOf(
                AvatarCustomization.Option("on", "Blush on"),
                AvatarCustomization.Option("off", "Blush off")
            ),
            if (current.blush) "on" else "off"
        ) {
            drafts[stageName] = draft.copy(blush = it == "on")
        }
        addOptionSection(container, "Crest", AvatarCustomization.CRESTS, current.crestId) {
            drafts[stageName] = draft.copy(crestId = it)
        }
        addOptionSection(
            container, "Background circle",
            AvatarCustomization.BACKGROUNDS, current.backgroundId
        ) {
            drafts[stageName] = draft.copy(backgroundId = it)
        }

        val note = TextView(this).apply {
            text = "🔒 Premium options unlock with a paid pack later — " +
                "everything else is free. Applying a new look earns " +
                "customization SP (once per stage per day)."
            setTextColor(getColor(R.color.text_secondary))
            textSize = 13f
            setPadding(0, 16, 0, 24)
        }
        container.addView(note)
    }

    private fun addSectionTitle(container: LinearLayout, title: String) {
        container.addView(TextView(this).apply {
            text = title
            setTextColor(getColor(R.color.text_primary))
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 18, 0, 6)
        })
    }

    /** Two big tap targets per row. */
    private fun addButtonGrid(
        container: LinearLayout,
        buttons: List<Button>
    ) {
        var row: LinearLayout? = null
        buttons.forEachIndexed { index, button ->
            if (index % 2 == 0) {
                row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                container.addView(row)
            }
            button.layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply { setMargins(4, 4, 4, 4) }
            button.minimumHeight = (52 * resources.displayMetrics.density).toInt()
            button.gravity = Gravity.CENTER
            row?.addView(button)
        }
    }

    private fun optionButton(
        label: String,
        selected: Boolean,
        locked: Boolean,
        onPick: () -> Unit
    ): Button = Button(this).apply {
        text = when {
            locked -> "🔒 $label"
            selected -> "✓ $label"
            else -> label
        }
        if (selected && !locked) {
            setTextColor(getColor(R.color.gold))
        }
        setOnClickListener {
            if (locked) {
                AlertDialog.Builder(this@AvatarCustomizeActivity)
                    .setTitle("Premium — coming soon")
                    .setMessage(
                        "\"$label\" is part of a premium customization " +
                            "pack that isn't out yet. Everything without " +
                            "a lock is free to use now."
                    )
                    .setPositiveButton("OK", null)
                    .show()
            } else {
                onPick()
                refresh()
            }
        }
    }

    private fun addPaletteSection(
        container: LinearLayout,
        current: AvatarCustomization.Customization
    ) {
        addSectionTitle(container, "Colors")
        val premiumUnlocked = store.premiumAvatarPackUnlocked()
        val buttons = AvatarCustomization.PALETTES.map { palette ->
            val locked = palette.tier == AvatarCustomization.Tier.PREMIUM &&
                !premiumUnlocked
            val selected = current.paletteId == palette.id
            optionButton(palette.name, selected, locked) {
                drafts[stageName] = draft.copy(paletteId = palette.id)
            }.apply {
                // Color dot in the palette's primary color.
                val label = text.toString()
                val dotColor = if (palette.id == "classic") {
                    current.colorHex
                } else {
                    palette.primaryHex
                }
                text = SpannableString("● $label").apply {
                    setSpan(
                        ForegroundColorSpan(
                            runCatching { Color.parseColor(dotColor) }
                                .getOrDefault(Color.WHITE)
                        ),
                        0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
        }
        addButtonGrid(container, buttons)
        // Classic palette body color: the existing color choices.
        addSectionTitle(container, "Classic body color")
        val colorButtons = CompanionAvatars.COLORS.map { (hex, name) ->
            val selected = current.paletteId == "classic" &&
                current.colorHex.equals(hex, ignoreCase = true)
            optionButton(name, selected, locked = false) {
                drafts[stageName] = draft.copy(paletteId = "classic", colorHex = hex)
            }.apply {
                val label = text.toString()
                text = SpannableString("● $label").apply {
                    setSpan(
                        ForegroundColorSpan(Color.parseColor(hex)),
                        0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
        }
        addButtonGrid(container, colorButtons)
    }

    private fun addOptionSection(
        container: LinearLayout,
        title: String,
        options: List<AvatarCustomization.Option>,
        selectedId: String,
        onPick: (String) -> Unit
    ) {
        addSectionTitle(container, title)
        val premiumUnlocked = store.premiumAvatarPackUnlocked()
        val buttons = options.map { option ->
            val locked = option.tier == AvatarCustomization.Tier.PREMIUM &&
                !premiumUnlocked
            optionButton(option.name, option.id == selectedId, locked) {
                onPick(option.id)
            }
        }
        addButtonGrid(container, buttons)
    }

    private fun apply() {
        // Apply every stage draft that changed, not just the one
        // on screen: switching stages to tweak another avatar
        // used to silently discard those picks on Apply.
        val changedStages = mutableListOf<String>()
        for (stage in com.chronicproductions.launcher.Companion.STAGES) {
            if (store.level() < stage.level) continue
            var toSave = drafts[stage.name] ?: continue
            // Belt and braces: locked premium can never be applied,
            // even if a draft somehow contains it.
            if (!store.premiumAvatarPackUnlocked() && toSave.usesPremium()) {
                toSave = AvatarCustomization.withoutPremium(
                    toSave,
                    AvatarCustomization.defaultFor(
                        stage.name, store.avatarFor(stage.name)
                    )
                )
            }
            // Normalized compare: the classic color does not count
            // as a change while a palette is showing.
            toSave = toSave.normalized()
            val stored = store.avatarCustomizationFor(stage.name)
            // A crest the renderer suppresses for this stage /
            // accessory (flame on Flare, star on Nova, crown crest
            // under a crown accessory) is invisible: changing only
            // it must not count as a customization or earn SP.
            // Keep the new crest saved for if the accessory later
            // changes; compare with the stored crest substituted.
            fun crestHidden(crestId: String, accessoryId: String) =
                (stage.name == "Flare" && crestId == "flame") ||
                    (stage.name == "Nova" && crestId == "star") ||
                    (crestId == "crown" &&
                        (accessoryId == "crown" ||
                            accessoryId == "cosmic-crown"))
            // Only when BOTH crests render as nothing is the swap
            // invisible; hidden -> visible is a real change.
            val crestSuppressed =
                crestHidden(toSave.crestId, toSave.accessoryId) &&
                    crestHidden(stored.crestId, stored.accessoryId)
            val comparable = if (crestSuppressed) {
                toSave.copy(crestId = stored.crestId)
            } else {
                toSave
            }
            if (comparable != stored) {
                store.saveAvatarCustomization(stage.name, toSave)
                changedStages.add(stage.name)
            }
        }
        if (changedStages.isEmpty()) {
            Toast.makeText(this, "No changes to apply", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        Toast.makeText(
            this,
            changedStages.joinToString("; ") { stage ->
                "$stage avatar updated " + earnCustomization(stage)
            },
            Toast.LENGTH_LONG
        ).show()
        finish()
    }

    /**
     * Customization SP for applying one stage, once per stage
     * per day (anti-farm: keyed by stage, not by the exact
     * look, so touring looks cannot pay repeatedly), daily cap
     * respected, evolution bonus + drop rolls reconciled like
     * every other customization earn.
     */
    private fun earnCustomization(stage: String): String {
        val levelBefore = store.level()
        val requested = com.chronicproductions.launcher.Companion.customizationSp(levelBefore)
        val earned = store.earnOnceToday("avatar-custom:$stage", requested)
        val feedback = if (earned == null) {
            "+0 SP — already earned for that today"
        } else {
            store.awardFeedback(requested, earned)
        }
        val progress = store.reconcileProgress(levelBefore)
        val bonus = progress.bonusSp
        val dropText = progress.drops.joinToString("") { drop ->
            val droppedSeries = drop.series
            if (droppedSeries != null) {
                " ✦ New look dropped: ${droppedSeries.name} " +
                    "(${droppedSeries.rarity.label})! Equip it in Settings."
            } else {
                " Drop roll hit — collection complete, +${drop.bonusSp} SP instead."
            }
        }
        return when {
            bonus > 0 ->
                "$feedback Evolved into ${store.stage().name}! (+$bonus SP bonus)$dropText"
            store.level() > levelBefore ->
                "$feedback Level up! Level ${store.level()}.$dropText"
            else -> feedback + dropText
        }
    }

    companion object {
        private const val EXTRA_STAGE = "stage_name"
        private const val STATE_STAGE = "state_stage"
        private const val STATE_DRAFT_PREFIX = "state_draft_"

        fun intent(context: Context, stageName: String): Intent =
            Intent(context, AvatarCustomizeActivity::class.java)
                .putExtra(EXTRA_STAGE, stageName)
    }
}
