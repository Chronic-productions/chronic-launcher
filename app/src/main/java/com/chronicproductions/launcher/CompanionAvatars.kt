package com.chronicproductions.launcher

/**
 * One avatar per companion evolution stage (Spark, Glow, Flare, Nova,
 * Quasar, Zenith). Each stage's avatar auto-applies when the stage is
 * reached, and JP can change any unlocked stage's avatar manually —
 * tap the companion avatar in the panel, pick a stage, pick a style
 * and color. Locked stages stay locked until their level.
 */
object CompanionAvatars {

    data class Avatar(val styleId: String, val colorHex: String)

    data class Style(val id: String, val name: String, val symbol: String)

    val STYLES = listOf(
        Style("orb", "Orb", "●"),
        Style("spark", "Spark", "✦"),
        Style("moon", "Shade Moon", "☾"),
        Style("flame", "Flame", "♨\uFE0E"),
        Style("star", "Star", "★"),
        Style("crown", "Crown", "♛"),
        Style("bolt", "Bolt", "⚡\uFE0E"),
        Style("eye", "Eye", "◉")
    )

    val COLORS = listOf(
        "#D4AF37" to "Gold",
        "#9A9A9A" to "Smoke",
        "#7C6CFF" to "Violet",
        "#FF8A5C" to "Ember",
        "#E06A7A" to "Crimson",
        "#6CC4FF" to "Frost",
        "#2ECC40" to "Dev Green",
        "#39FF14" to "Neon Green",
        "#FFD166" to "Zenith Gold",
        "#FFFFFF" to "White"
    )

    /** Default avatar per stage — auto-shown when the stage is reached. */
    private val DEFAULTS = mapOf(
        "Spark" to Avatar("orb", "#9A9A9A"),
        "Glow" to Avatar("spark", "#7C6CFF"),
        "Flare" to Avatar("flame", "#FF8A5C"),
        "Nova" to Avatar("star", "#E06A7A"),
        "Quasar" to Avatar("eye", "#6CC4FF"),
        "Zenith" to Avatar("crown", "#FFD166")
    )

    fun defaultFor(stageName: String): Avatar =
        DEFAULTS[stageName] ?: Avatar("orb", "#D4AF37")

    fun styleFor(styleId: String): Style =
        STYLES.firstOrNull { it.id == styleId } ?: STYLES.first()
}
