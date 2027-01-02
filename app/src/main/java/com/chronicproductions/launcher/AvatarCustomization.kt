package com.chronicproductions.launcher

/**
 * Avatar customization model + catalog (Jan 2027, JP's request:
 * "customize how avatars look if they want, many — and add paid
 * thing later").
 *
 * Every option carries a [Tier]. FREE options equip now. PREMIUM
 * options are defined and shown locked ("Premium — coming soon")
 * so a paid customization pack can unlock them later by flipping
 * one entitlement flag (see CompanionStore.premiumAvatarPackUnlocked)
 * — there is deliberately NO payment code, store, or checkout here
 * ($0 rule); a future billing flow only has to set that flag.
 *
 * A [Customization] is per evolution stage, layered on top of the
 * stage's built-in grandeur (Flare flame hair, Nova star crown,
 * Quasar jets/gem, Zenith halo/orbit stay). Existing saved
 * style+color (CompanionAvatars) migrate in as crest + classic
 * palette color, so nobody's avatar changes until they customize.
 */
object AvatarCustomization {

    enum class Tier { FREE, PREMIUM }

    data class Option(val id: String, val name: String, val tier: Tier = Tier.FREE)

    /** Body/accent color palette. "classic" keeps the saved avatar
     *  color + current look's secondary accent (migration default). */
    data class Palette(
        val id: String,
        val name: String,
        val primaryHex: String,
        val secondaryHex: String,
        val tier: Tier = Tier.FREE
    )

    data class Customization(
        val paletteId: String = "classic",
        /** Body color used by the classic palette (migrated color). */
        val colorHex: String = "#D4AF37",
        val eyeId: String = "round",
        val mouthId: String = "smile",
        val wingId: String = "feather",
        val accessoryId: String = "none",
        val auraId: String = "particles",
        val blush: Boolean = true,
        val crestId: String = "orb",
        val backgroundId: String = "none"
    ) {
        /**
         * Canonical form for save/compare: [colorHex] only renders
         * under the classic palette, so under any other palette it
         * is forced to a fixed default. Otherwise flipping the
         * invisible classic color while a palette is showing would
         * look like a new customization (and farm SP) with no
         * visible change.
         */
        fun normalized(): Customization =
            if (paletteId == "classic") this
            else copy(colorHex = DEFAULT_COLOR_HEX)

        /** Stable pipe encoding for prefs. */
        fun encode(): String = listOf(
            paletteId, colorHex, eyeId, mouthId, wingId,
            accessoryId, auraId, if (blush) "1" else "0",
            crestId, backgroundId
        ).joinToString("|")

        /** True if any chosen option is premium-tier. */
        fun usesPremium(): Boolean =
            paletteFor(paletteId).tier == Tier.PREMIUM ||
                EYES.any { it.id == eyeId && it.tier == Tier.PREMIUM } ||
                MOUTHS.any { it.id == mouthId && it.tier == Tier.PREMIUM } ||
                WINGS.any { it.id == wingId && it.tier == Tier.PREMIUM } ||
                ACCESSORIES.any { it.id == accessoryId && it.tier == Tier.PREMIUM } ||
                AURAS.any { it.id == auraId && it.tier == Tier.PREMIUM } ||
                CRESTS.any { it.id == crestId && it.tier == Tier.PREMIUM } ||
                BACKGROUNDS.any { it.id == backgroundId && it.tier == Tier.PREMIUM }
    }

    /** Fixed [Customization.colorHex] under non-classic palettes. */
    const val DEFAULT_COLOR_HEX = "#D4AF37"

    val PALETTES = listOf(
        Palette("classic", "Classic (your color)", "#D4AF37", "#D4AF37"),
        Palette("gold-black", "Gold on Black", "#D4AF37", "#FFF3C4"),
        Palette("violet-nebula", "Violet Nebula", "#7C6CFF", "#FF6EC7"),
        Palette("ember", "Ember", "#FF8A5C", "#FFD166"),
        Palette("frost", "Frost", "#6CC4FF", "#E6F7FF"),
        Palette("neon", "Neon Green", "#39FF14", "#B6FF9E"),
        Palette("crimson", "Crimson", "#E06A7A", "#FFB3C1"),
        Palette("rose", "Rose Quartz", "#F7A8B8", "#FFF0F3"),
        Palette("ocean", "Deep Ocean", "#2E7CD6", "#6CE5FF"),
        Palette("forest", "Forest Spirit", "#2ECC40", "#C6FFB3"),
        Palette("smoke", "Smoke Shade", "#9A9A9A", "#E8E8E8"),
        Palette("blood-moon", "Blood Moon", "#B3122F", "#FF7A59"),
        Palette("solar", "Solar Gold", "#FFB300", "#FFF176"),
        Palette("lavender", "Lavender Haze", "#B39DDB", "#F3E5F5"),
        Palette("copper", "Copper Wire", "#C87533", "#FFCC99"),
        Palette("toxic", "Toxic Slime", "#76FF03", "#EEFF41"),
        // Premium palettes — locked until a paid pack unlocks them.
        Palette("cosmic-dragon", "Cosmic Dragon", "#00E5FF", "#FF4081", Tier.PREMIUM),
        Palette("infinity-shade", "Infinity Shade", "#212121", "#B388FF", Tier.PREMIUM),
        Palette("supernova", "Supernova", "#FF6D00", "#FFFF00", Tier.PREMIUM),
        Palette("zenith-prime", "Zenith Prime", "#FFD700", "#FFFFFF", Tier.PREMIUM)
    )

    val EYES = listOf(
        Option("round", "Round"),
        Option("happy", "Happy ^ ^"),
        Option("sleepy", "Sleepy"),
        Option("star", "Star"),
        Option("heart", "Heart"),
        Option("wink", "Wink"),
        Option("fierce", "Fierce"),
        Option("galaxy", "Galaxy", Tier.PREMIUM),
        Option("spiral", "Spiral", Tier.PREMIUM)
    )

    val MOUTHS = listOf(
        Option("smile", "Smile"),
        Option("grin", "Grin"),
        Option("cat", "Cat ω"),
        Option("o", "Small o"),
        Option("smirk", "Smirk"),
        Option("fang", "Fang grin", Tier.PREMIUM)
    )

    val WINGS = listOf(
        Option("none", "No wings"),
        Option("feather", "Feather"),
        Option("flame", "Flame"),
        Option("crystal", "Crystal"),
        Option("dragon", "Dragon", Tier.PREMIUM),
        Option("aurora", "Aurora", Tier.PREMIUM)
    )

    val ACCESSORIES = listOf(
        Option("none", "None"),
        Option("halo", "Halo"),
        Option("crown", "Crown"),
        Option("antenna", "Star antenna"),
        Option("horns", "Horns"),
        Option("bow", "Bow"),
        Option("headphones", "Headphones"),
        Option("galaxy-headphones", "Galaxy headphones", Tier.PREMIUM),
        Option("dragon-horns", "Dragon horns", Tier.PREMIUM),
        Option("cosmic-crown", "Cosmic crown", Tier.PREMIUM)
    )

    val AURAS = listOf(
        Option("none", "No aura"),
        Option("glow", "Glow"),
        Option("particles", "Glow + particles"),
        Option("rings", "Rings"),
        Option("flames", "Flames"),
        Option("supernova", "Supernova rays", Tier.PREMIUM),
        Option("rainbow-rings", "Rainbow rings", Tier.PREMIUM)
    )

    /** Crest/emblem: the existing avatar styles, plus premium. */
    val CRESTS: List<Option> =
        CompanionAvatars.STYLES.map { Option(it.id, it.name) } + listOf(
            Option("infinity", "Infinity", Tier.PREMIUM),
            Option("dragon-crest", "Dragon crest", Tier.PREMIUM)
        )

    val BACKGROUNDS = listOf(
        Option("none", "None"),
        Option("ring", "Ring"),
        Option("disc", "Gradient disc"),
        Option("starfield", "Starfield"),
        Option("nebula", "Nebula disc", Tier.PREMIUM)
    )

    fun paletteFor(id: String): Palette =
        PALETTES.firstOrNull { it.id == id } ?: PALETTES.first()

    /**
     * Stage default customization, seeded from the saved (or
     * default) style+color so an un-customized avatar renders
     * exactly as it did before customization existed.
     */
    fun defaultFor(stageName: String, saved: CompanionAvatars.Avatar): Customization {
        val wings = when (stageName) {
            "Spark", "Glow", "Zenith" -> "feather"
            "Flare" -> "flame"
            else -> "none" // Nova/Quasar grandeur is orbit/jets
        }
        val accessory = when (stageName) {
            "Spark" -> "antenna"
            "Glow" -> "halo"
            "Zenith" -> "crown"
            else -> "none"
        }
        // Legacy saved style ids are only trusted if they are a
        // known free crest (CRESTS' free ids mirror
        // CompanionAvatars.STYLES); anything else (corrupt prefs,
        // a premium crest id, an id from another version) falls
        // back to the stage's default crest instead of rendering
        // an unknown/premium emblem.
        val crest = saved.styleId.takeIf { id ->
            CRESTS.any { it.id == id && it.tier == Tier.FREE }
        } ?: CompanionAvatars.defaultFor(stageName).styleId
        return Customization(
            paletteId = "classic",
            colorHex = saved.colorHex,
            wingId = wings,
            accessoryId = accessory,
            crestId = crest
        )
    }

    /** Pure stage default (Reset button) — ignores saved choices. */
    fun stageDefault(stageName: String): Customization =
        defaultFor(stageName, CompanionAvatars.defaultFor(stageName))

    /**
     * Decode a stored customization. Unknown/corrupt fields fall
     * back to [fallback] field-by-field, so a bad pref can never
     * crash or blank the avatar. Premium choices are kept as-is;
     * the store decides whether they may render (entitlement).
     */
    fun decode(encoded: String?, fallback: Customization): Customization {
        if (encoded.isNullOrBlank()) return fallback
        val p = encoded.split("|")
        fun field(index: Int, valid: List<String>, default: String): String =
            p.getOrNull(index)?.takeIf { it in valid } ?: default
        val color = p.getOrNull(1)
            ?.takeIf { it.matches(Regex("#[0-9A-Fa-f]{6}")) }
            ?: fallback.colorHex
        return Customization(
            paletteId = field(0, PALETTES.map { it.id }, fallback.paletteId),
            colorHex = color,
            eyeId = field(2, EYES.map { it.id }, fallback.eyeId),
            mouthId = field(3, MOUTHS.map { it.id }, fallback.mouthId),
            wingId = field(4, WINGS.map { it.id }, fallback.wingId),
            accessoryId = field(5, ACCESSORIES.map { it.id }, fallback.accessoryId),
            auraId = field(6, AURAS.map { it.id }, fallback.auraId),
            blush = when (p.getOrNull(7)) {
                "1" -> true
                "0" -> false
                else -> fallback.blush
            },
            crestId = field(8, CRESTS.map { it.id }, fallback.crestId),
            backgroundId = field(9, BACKGROUNDS.map { it.id }, fallback.backgroundId)
        )
    }

    /**
     * Replace any premium choice with its free fallback. Used when
     * rendering/applying without the premium entitlement, so a
     * locked option can never slip in via old/corrupt prefs.
     */
    fun withoutPremium(custom: Customization, fallback: Customization): Customization {
        fun free(id: String, options: List<Option>, default: String): String =
            if (options.any { it.id == id && it.tier == Tier.PREMIUM }) default else id
        return custom.copy(
            paletteId = if (paletteFor(custom.paletteId).tier == Tier.PREMIUM) {
                fallback.paletteId
            } else {
                custom.paletteId
            },
            eyeId = free(custom.eyeId, EYES, fallback.eyeId),
            mouthId = free(custom.mouthId, MOUTHS, fallback.mouthId),
            wingId = free(custom.wingId, WINGS, fallback.wingId),
            accessoryId = free(custom.accessoryId, ACCESSORIES, fallback.accessoryId),
            auraId = free(custom.auraId, AURAS, fallback.auraId),
            crestId = free(custom.crestId, CRESTS, fallback.crestId),
            backgroundId = free(custom.backgroundId, BACKGROUNDS, fallback.backgroundId)
        )
    }
}
