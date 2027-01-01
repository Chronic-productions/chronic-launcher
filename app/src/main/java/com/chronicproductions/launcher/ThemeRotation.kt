package com.chronicproductions.launcher

/**
 * Automatic look rotation: the AI companion changes the launcher's
 * icons and background theme FOR you, on its own, every few days.
 *
 * This is the one thing the companion changes without asking first —
 * Justin asked for it. Rotation is free (never costs skill points),
 * and it can be turned off in Settings.
 *
 * A "look" is one icon style + one background theme, all dark minimal.
 * The companion cycles through them in order and announces each change
 * in the companion panel ("new look today" style).
 */
object ThemeRotation {

    /** How the app icons are styled for a look. */
    enum class IconStyle { OUTLINE, FILLED, ROUND, SQUARE }

    /** One look: an icon style + a background theme. */
    data class LookTheme(
        val id: String,
        val name: String,
        val description: String,
        val iconStyle: IconStyle,
        val accentHex: String,
        val backgroundTopHex: String,
        val backgroundBottomHex: String
    )

    val LOOKS = listOf(
        LookTheme(
            id = "gold", name = "Gold on Black",
            description = "Gold app icons on a black gradient — the default look.",
            iconStyle = IconStyle.ROUND,
            accentHex = "#D4AF37",
            backgroundTopHex = "#000000",
            backgroundBottomHex = "#141003"
        ),
        LookTheme(
            id = "smoke", name = "Smoke",
            description = "Monochrome outline icons on a soft black gradient.",
            iconStyle = IconStyle.OUTLINE,
            accentHex = "#9A9A9A",
            backgroundTopHex = "#0A0A0A",
            backgroundBottomHex = "#161616"
        ),
        LookTheme(
            id = "violet", name = "Violet Night",
            description = "Filled icons with a violet accent on a deep night gradient.",
            iconStyle = IconStyle.FILLED,
            accentHex = "#7C6CFF",
            backgroundTopHex = "#0A0A12",
            backgroundBottomHex = "#1B1736"
        ),
        LookTheme(
            id = "ember", name = "Ember",
            description = "Round icons with a warm ember accent on a dark warm gradient.",
            iconStyle = IconStyle.ROUND,
            accentHex = "#FF8A5C",
            backgroundTopHex = "#0D0A09",
            backgroundBottomHex = "#261712"
        ),
        LookTheme(
            id = "frost", name = "Frost",
            description = "Square icons with a cool frost accent on a dark blue gradient.",
            iconStyle = IconStyle.SQUARE,
            accentHex = "#6CC4FF",
            backgroundTopHex = "#080B0E",
            backgroundBottomHex = "#12222E"
        ),
        LookTheme(
            id = "midnight", name = "Midnight",
            description = "Filled icons with a deep blue accent on a dark navy gradient.",
            iconStyle = IconStyle.FILLED,
            accentHex = "#5B8DEF",
            backgroundTopHex = "#070A14",
            backgroundBottomHex = "#101B33"
        ),
        LookTheme(
            id = "forest", name = "Forest",
            description = "Outline icons with a forest green accent on a dark green gradient.",
            iconStyle = IconStyle.OUTLINE,
            accentHex = "#7DBA8A",
            backgroundTopHex = "#070B08",
            backgroundBottomHex = "#12211A"
        ),
        LookTheme(
            id = "crimson", name = "Crimson",
            description = "Round icons with a dark rose accent on a dark crimson gradient.",
            iconStyle = IconStyle.ROUND,
            accentHex = "#E06A7A",
            backgroundTopHex = "#0E080A",
            backgroundBottomHex = "#2A1218"
        )
    )

    /** Interval choices offered in Settings (days). */
    val INTERVAL_OPTIONS_DAYS = listOf(2, 3, 5, 7)

    const val DEFAULT_INTERVAL_DAYS = 3
    const val DEFAULT_LOOK_ID = "gold"

    fun lookFor(id: String?): LookTheme =
        LOOKS.firstOrNull { it.id == id } ?: LOOKS.first()

    /** Next look in the cycle (wraps around to the first). */
    fun nextLook(currentId: String?): LookTheme {
        val index = LOOKS.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        return LOOKS[(index + 1) % LOOKS.size]
    }

    /** What the companion says in the panel when it rotates the look. */
    fun announcement(look: LookTheme): String =
        "New look today — your companion switched things up: ${look.name}. ${look.description}"
}
