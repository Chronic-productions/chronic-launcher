package com.chronicproductions.launcher

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import kotlin.random.Random

/**
 * Collectible drop look series (JP asked Jan 1, 2027: "new series
 * icon looks that randomly drop", max 40).
 *
 * 40 series in four rarity tiers — Common 16, Rare 12, Epic 8,
 * Legendary 4. Each series is a full look: accent + secondary
 * accent, background gradient, icon tile shape, and the companion
 * avatar style/color it pairs with. Equipping one recolors the
 * tiles, labels, background and the avatar's secondary glow.
 *
 * The 8 starter looks in ThemeRotation stay owned by default;
 * these 40 are earned only from drops:
 *  - daily check-in: a roll once a day (20%, +0.2% per level up
 *    to level 50, so 30% max)
 *  - level-up: 35% per level reached
 *  - evolution: guaranteed drop
 * Rarity is rolled by weight (Common 60 / Rare 28 / Epic 9 /
 * Legendary 3), then a series is picked from the ones not owned
 * yet — drops never duplicate. If a rarity tier is fully owned
 * the roll falls to the next tier with unowned series; once all
 * 40 are owned, a successful roll converts to bonus SP instead.
 */
object DropLooks {

    enum class Rarity(val label: String, val weight: Int, val colorHex: String) {
        COMMON("Common", 60, "#9A9A9A"),
        RARE("Rare", 28, "#6CC4FF"),
        EPIC("Epic", 9, "#C77DFF"),
        LEGENDARY("Legendary", 3, "#FFD166")
    }

    enum class Trigger { CHECK_IN, LEVEL_UP, EVOLUTION }

    data class Series(
        val id: String,
        val name: String,
        val rarity: Rarity,
        val description: String,
        val iconStyle: ThemeRotation.IconStyle,
        val accentHex: String,
        val accent2Hex: String,
        val backgroundTopHex: String,
        val backgroundBottomHex: String,
        val avatarStyleId: String,
        val avatarColorHex: String
    ) {
        fun toLookTheme(): ThemeRotation.LookTheme = ThemeRotation.LookTheme(
            id = id,
            name = name,
            description = description,
            iconStyle = iconStyle,
            accentHex = accentHex,
            backgroundTopHex = backgroundTopHex,
            backgroundBottomHex = backgroundBottomHex,
            accent2Hex = accent2Hex,
            rarityLabel = rarity.label,
            isDrop = true
        )
    }

    private fun s(
        id: String, name: String, rarity: Rarity, description: String,
        style: ThemeRotation.IconStyle, accent: String, accent2: String,
        bgTop: String, bgBottom: String, avatarStyle: String, avatarColor: String
    ) = Series(
        id, name, rarity, description, style, accent, accent2,
        bgTop, bgBottom, avatarStyle, avatarColor
    )

    private val ROUND = ThemeRotation.IconStyle.ROUND
    private val SQUARE = ThemeRotation.IconStyle.SQUARE
    private val OUTLINE = ThemeRotation.IconStyle.OUTLINE
    private val FILLED = ThemeRotation.IconStyle.FILLED

    val ALL: List<Series> = listOf(
        // --- Common (16) ---
        s("drop-blood-moon", "Blood Moon", Rarity.COMMON,
            "Dark red moon over a black sky.", ROUND,
            "#B3122F", "#FF6B6B", "#0A0205", "#240510", "flame", "#E06A7A"),
        s("drop-emerald-void", "Emerald Void", Rarity.COMMON,
            "Deep green glow in the dark.", OUTLINE,
            "#1FA36B", "#7CFFB2", "#020A06", "#07231A", "eye", "#2ECC40"),
        s("drop-solar-gold", "Solar Gold", Rarity.COMMON,
            "Warm gold like late sunlight.", ROUND,
            "#E8B33D", "#FFF3C4", "#0A0700", "#241A03", "crown", "#FFD166"),
        s("drop-violet-nebula", "Violet Nebula", Rarity.COMMON,
            "Purple star cloud, soft and deep.", FILLED,
            "#7C6CFF", "#C4B5FD", "#05030F", "#1B1736", "spark", "#7C6CFF"),
        s("drop-smoke-shade", "Smoke Shade", Rarity.COMMON,
            "Black and white smoke.", OUTLINE,
            "#9A9A9A", "#E8E8E8", "#050505", "#161616", "moon", "#9A9A9A"),
        s("drop-crimson-cosmos", "Crimson Cosmos", Rarity.COMMON,
            "Red nebula with ember stars.", ROUND,
            "#C1272D", "#FF8A5C", "#050208", "#1A0510", "flame", "#E06A7A"),
        s("drop-midnight-tide", "Midnight Tide", Rarity.COMMON,
            "Deep blue water at night.", FILLED,
            "#2E6FDB", "#6CC4FF", "#030612", "#0B1E33", "orb", "#6CC4FF"),
        s("drop-forest-spirit", "Forest Spirit", Rarity.COMMON,
            "Quiet green forest light.", OUTLINE,
            "#4CAF7D", "#B9FBC0", "#040B06", "#0E2417", "spark", "#2ECC40"),
        s("drop-ember-ash", "Ember Ash", Rarity.COMMON,
            "Orange embers in gray ash.", ROUND,
            "#FF7A45", "#FFC46B", "#0D0603", "#261207", "flame", "#FF8A5C"),
        s("drop-frostbite", "Frostbite", Rarity.COMMON,
            "Ice blue, sharp and cold.", SQUARE,
            "#6CC4FF", "#D6F4FF", "#04090E", "#0E2233", "star", "#6CC4FF"),
        s("drop-rose-quartz", "Rose Quartz", Rarity.COMMON,
            "Soft pink crystal glow.", ROUND,
            "#E06A9A", "#FFC2D4", "#0E050A", "#2A1220", "orb", "#E06A7A"),
        s("drop-toxic-slime", "Toxic Slime", Rarity.COMMON,
            "Neon green, loud on black.", FILLED,
            "#39FF14", "#B6FF6B", "#030A02", "#0E2406", "bolt", "#39FF14"),
        s("drop-desert-mirage", "Desert Mirage", Rarity.COMMON,
            "Sand gold under a dark sky.", SQUARE,
            "#D9A05B", "#FFE3B3", "#0C0803", "#2A1D0B", "star", "#D4AF37"),
        s("drop-deep-ocean", "Deep Ocean", Rarity.COMMON,
            "Teal depths, bioluminescent edge.", FILLED,
            "#1B7F9E", "#5EEAD4", "#02080C", "#06222E", "eye", "#6CC4FF"),
        s("drop-lavender-haze", "Lavender Haze", Rarity.COMMON,
            "Pale purple dream light.", ROUND,
            "#B388FF", "#E6D6FF", "#090512", "#1E1433", "moon", "#7C6CFF"),
        s("drop-copper-wire", "Copper Wire", Rarity.COMMON,
            "Warm copper on dark metal.", SQUARE,
            "#C87533", "#FFB27A", "#0B0502", "#241207", "bolt", "#FF8A5C"),

        // --- Rare (12) ---
        s("drop-neon-district", "Neon District", Rarity.RARE,
            "Pink and cyan city neon.", FILLED,
            "#FF2E9A", "#00E5FF", "#0A0210", "#1E0530", "bolt", "#E06A7A"),
        s("drop-arctic-aurora", "Arctic Aurora", Rarity.RARE,
            "Northern lights over ice.", OUTLINE,
            "#3DFFC8", "#7C6CFF", "#020C0A", "#072A24", "spark", "#39FF14"),
        s("drop-obsidian-gold", "Obsidian Gold", Rarity.RARE,
            "Black glass veined with gold.", SQUARE,
            "#D4AF37", "#8A6D1F", "#000000", "#171003", "crown", "#D4AF37"),
        s("drop-ultraviolet", "Ultraviolet", Rarity.RARE,
            "Blacklight purple and pink.", FILLED,
            "#8A2BE2", "#FF2E9A", "#070214", "#1C0740", "eye", "#7C6CFF"),
        s("drop-dragon-scale", "Dragon Scale", Rarity.RARE,
            "Green scales with gold trim.", SQUARE,
            "#0FA36B", "#FFD166", "#02100A", "#07301E", "flame", "#2ECC40"),
        s("drop-cherry-blossom", "Cherry Blossom", Rarity.RARE,
            "Pink petals on a night branch.", ROUND,
            "#FF8FAB", "#FFF0F3", "#10050A", "#2E1220", "orb", "#E06A7A"),
        s("drop-cyber-lime", "Cyber Lime", Rarity.RARE,
            "Acid lime and circuit cyan.", SQUARE,
            "#A6FF00", "#00E5FF", "#060A02", "#16240A", "bolt", "#39FF14"),
        s("drop-royal-amethyst", "Royal Amethyst", Rarity.RARE,
            "Purple gem, pink fire inside.", ROUND,
            "#9B5DE5", "#F15BB5", "#0B0418", "#241040", "crown", "#7C6CFF"),
        s("drop-magma-core", "Magma Core", Rarity.RARE,
            "Molten orange heart of the earth.", FILLED,
            "#FF4D00", "#FFD166", "#0E0300", "#2E0D02", "flame", "#FF8A5C"),
        s("drop-glacier-glass", "Glacier Glass", Rarity.RARE,
            "Pale ice blue, clear and bright.", OUTLINE,
            "#A5F3FC", "#38BDF8", "#031014", "#0A2A33", "star", "#6CC4FF"),
        s("drop-velvet-noir", "Velvet Noir", Rarity.RARE,
            "Dark wine velvet, rose edge.", ROUND,
            "#8E244D", "#E06A7A", "#0A0207", "#200A16", "moon", "#E06A7A"),
        s("drop-solar-flare", "Solar Flare", Rarity.RARE,
            "Orange flare with a pink tail.", ROUND,
            "#FF9500", "#FF2E63", "#0D0500", "#2A1200", "spark", "#FFD166"),

        // --- Epic (8) ---
        s("drop-event-horizon", "Event Horizon", Rarity.EPIC,
            "Violet ring around a black hole.", FILLED,
            "#7C6CFF", "#FF2E63", "#020108", "#12042E", "eye", "#7C6CFF"),
        s("drop-phoenix-rebirth", "Phoenix Rebirth", Rarity.EPIC,
            "Fire bird rising in gold.", ROUND,
            "#FF6B35", "#FFD700", "#0E0400", "#331102", "flame", "#FF8A5C"),
        s("drop-abyssal-pearl", "Abyssal Pearl", Rarity.EPIC,
            "White pearl glow in deep blue.", OUTLINE,
            "#E8E8FF", "#6CC4FF", "#04060F", "#101A33", "moon", "#FFFFFF"),
        s("drop-venom-orchid", "Venom Orchid", Rarity.EPIC,
            "Purple flower, toxic green heart.", FILLED,
            "#C026D3", "#39FF14", "#0D0214", "#26073A", "spark", "#E06A7A"),
        s("drop-chrono-gold", "Chrono Gold", Rarity.EPIC,
            "Ancient gold, time-worn shine.", SQUARE,
            "#FFD166", "#B8860B", "#080600", "#241A00", "crown", "#FFD166"),
        s("drop-nebula-heart", "Nebula Heart", Rarity.EPIC,
            "Pink and violet star heart.", ROUND,
            "#FF5C8A", "#7C6CFF", "#0F0312", "#2A0A33", "orb", "#E06A7A"),
        s("drop-storm-herald", "Storm Herald", Rarity.EPIC,
            "Lightning blue with gold strikes.", SQUARE,
            "#38BDF8", "#FACC15", "#030A14", "#0B2138", "bolt", "#6CC4FF"),
        s("drop-void-blossom", "Void Blossom", Rarity.EPIC,
            "Violet bloom in empty space.", OUTLINE,
            "#A78BFA", "#34D399", "#050310", "#170B33", "spark", "#7C6CFF"),

        // --- Legendary (4) ---
        s("drop-zenith-prime", "Zenith Prime", Rarity.LEGENDARY,
            "Pure gold and white, final form.", ROUND,
            "#FFD700", "#FFFFFF", "#000000", "#1F1600", "crown", "#FFD166"),
        s("drop-cosmic-dragon", "Cosmic Dragon", Rarity.LEGENDARY,
            "Pink dragon fire with gold scales.", FILLED,
            "#FF2E63", "#FFD700", "#0A0108", "#2E0520", "flame", "#E06A7A"),
        s("drop-infinity-shade", "Infinity Shade", Rarity.LEGENDARY,
            "Silver shade with a violet eye.", OUTLINE,
            "#E8E8E8", "#7C6CFF", "#000000", "#111122", "eye", "#FFFFFF"),
        s("drop-supernova", "Supernova", Rarity.LEGENDARY,
            "A star exploding in gold and orange.", ROUND,
            "#FFF3C4", "#FF6B35", "#0D0700", "#331A02", "star", "#FFD166")
    )

    fun seriesFor(id: String?): Series? = ALL.firstOrNull { it.id == id }

    fun lookThemes(): List<ThemeRotation.LookTheme> = ALL.map { it.toLookTheme() }

    /** Chance a trigger produces a drop at all. */
    fun dropChance(trigger: Trigger, level: Int): Double = when (trigger) {
        // 20% daily, +0.2% per level up to 50 (30% max).
        Trigger.CHECK_IN -> 0.20 + minOf(level, 50) * 0.002
        Trigger.LEVEL_UP -> 0.35
        Trigger.EVOLUTION -> 1.0
    }

    /**
     * Pick the series a successful roll drops, or null when all 40
     * are owned (the caller converts that to bonus SP). Pure and
     * deterministic given the two rolls, so it can be logic-tested:
     * [rarityRoll] in [0,1) chooses the tier by weight, [pickRoll]
     * in [0,1) chooses within the tier's unowned series. A tier
     * with nothing unowned falls through to the next tier that has
     * something (wrapping), so a drop is never a duplicate.
     */
    fun pickDrop(owned: Set<String>, rarityRoll: Double, pickRoll: Double): Series? {
        val unownedByRarity = Rarity.values().associateWith { rarity ->
            ALL.filter { it.rarity == rarity && it.id !in owned }
        }
        if (unownedByRarity.values.all { it.isEmpty() }) return null
        val totalWeight = Rarity.values().sumOf { it.weight }
        var cursor = rarityRoll.coerceIn(0.0, 0.999999) * totalWeight
        var startIndex = Rarity.values().lastIndex
        for ((index, rarity) in Rarity.values().withIndex()) {
            if (cursor < rarity.weight) {
                startIndex = index
                break
            }
            cursor -= rarity.weight
        }
        for (offset in Rarity.values().indices) {
            val rarity = Rarity.values()[(startIndex + offset) % Rarity.values().size]
            val pool = unownedByRarity.getValue(rarity)
            if (pool.isNotEmpty()) {
                val pick = (pickRoll.coerceIn(0.0, 0.999999) * pool.size).toInt()
                return pool[pick.coerceIn(0, pool.size - 1)]
            }
        }
        return null
    }

    /** Random convenience wrapper around [pickDrop]. */
    fun rollDrop(owned: Set<String>, random: Random = Random.Default): Series? =
        pickDrop(owned, random.nextDouble(), random.nextDouble())

    /**
     * Preview tile for a series (drop dialog / collection): dark
     * gradient in the series colors, accent glow stroke, top shine.
     */
    fun previewDrawable(series: Series, cornerRadiusPx: Float): LayerDrawable {
        val accent = Color.parseColor(series.accentHex)
        val accent2 = Color.parseColor(series.accent2Hex)
        val base = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor(series.backgroundBottomHex),
                Color.BLACK
            )
        ).apply {
            cornerRadius = cornerRadiusPx
            setStroke(3, accent)
        }
        val glow = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(110, Color.red(accent2), Color.green(accent2), Color.blue(accent2)),
                Color.TRANSPARENT,
                Color.argb(120, 0, 0, 0)
            )
        ).apply { cornerRadius = cornerRadiusPx }
        return LayerDrawable(arrayOf(base, glow))
    }
}
