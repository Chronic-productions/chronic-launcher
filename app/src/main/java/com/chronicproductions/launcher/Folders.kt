package com.chronicproductions.launcher

/**
 * App folders, colored like JP's phone layout: Google (light blue),
 * Dev (bright green), Social (dark red), and friends. Each folder is
 * its own color with mini app icons showing inside the tile.
 *
 * The companion suggests which folder an app belongs in using simple
 * local package/label heuristics — no cloud, and nothing moves until
 * JP confirms (same confirm-before-apply rule as hints/suggestions).
 */
object Folders {

    data class Folder(val id: String, val name: String, val colorHex: String)

    val DEFAULTS = listOf(
        Folder("google", "Google", "#7FB3D5"),
        Folder("dev", "Dev", "#2ECC40"),
        Folder("social", "Social", "#8B1A1A"),
        Folder("meta", "Meta", "#1877F2"),
        Folder("microsoft", "Microsoft", "#00A4EF"),
        Folder("samsung", "Samsung", "#1428A0"),
        Folder("music", "Music", "#F1C40F"),
        Folder("money", "Money", "#1E8449"),
        Folder("health", "Health", "#C2185B"),
        Folder("tools", "Tools", "#5D6D7E"),
        Folder("games", "Games", "#6C3483")
    )

    /** Colors offered when JP creates a new folder (cycles). */
    val NEW_FOLDER_COLORS = listOf(
        "#F39C12", "#16A085", "#2980B9", "#C0392B",
        "#8E44AD", "#27AE60", "#D4AF37", "#2C3E50"
    )

    // Package fragments / label words per folder id. First match wins,
    // in the order listed (Google before Social so YouTube lands in
    // Google like JP's layout, Dev before Tools, etc.).
    private val RULES: List<Pair<String, List<String>>> = listOf(
        "google" to listOf(
            "com.google.", "com.android.chrome", "com.android.vending",
            "gmail", "youtube", "chrome", "play store",
            "google drive", "google photos",
            "google maps", "google calendar", "google chrome", "google play",
            "google docs", "google sheets", "google meet", "google home",
            "google wallet", "google news", "google keep", "google translate"
        ),
        "meta" to listOf(
            // No bare "messenger" needle: Telegram's package segment
            // is "messenger" and it belongs in Social. Facebook
            // Messenger still matches via com.facebook. / the phrase.
            "com.facebook.", "com.instagram.", "com.whatsapp.",
            "facebook", "instagram", "facebook messenger", "whatsapp",
            "threads", "meta ai", "meta quest", "meta horizon"
        ),
        "microsoft" to listOf(
            // No bare word/excel/teams/edge: "Word Search" is a game,
            // not Microsoft. The phrases still catch the real apps.
            "com.microsoft.", "microsoft", "outlook", "onedrive",
            "microsoft teams", "microsoft word", "microsoft excel",
            "microsoft edge", "powerpoint", "onenote",
            "microsoft copilot", "xbox"
        ),
        "samsung" to listOf(
            "com.samsung.", "com.sec.", "samsung", "galaxy store",
            "bixby", "smartthings"
        ),
        "dev" to listOf(
            "github", "gitlab", "termux", "android studio", "vscode",
            "visual studio", "replit", "stack overflow", "codepen",
            "developer", "terminal", "ssh", "git", "python", "kotlin"
        ),
        "social" to listOf(
            "tiktok", "snapchat", "telegram", "pinterest", "twitter",
            "reddit", "discord", "signal", "onlyfans", "chaturbate",
            "twitch", "bluesky", "mastodon", "bereal"
        ),
        "music" to listOf(
            "spotify", "music", "soundcloud", "com.pandora.", "tidal", "deezer",
            "podcast", "podcasts", "pocketcasts", "pocket casts",
            "iheartradio", "radio", "shazam", "bandcamp",
            "audible", "siriusxm"
        ),
        "money" to listOf(
            "bank", "chime", "cash app", "venmo", "paypal", "wallet",
            "coinbase", "robinhood", "finance", "budget", "credit", "zelle",
            // Phrases, not bare "chase": a game with Chase in the
            // name is not a bank. Glued package segments catch
            // the real apps whose labels are just the brand.
            "chase mobile", "chase bank", "wells fargo", "wellsfargo",
            "capital one", "capitalone", "american express",
            "americanexpress", "amex",
            // No bare "snap" ("Snap Camera" is not EBT SNAP).
            "bioLife".lowercase(), "ebt", "ebtedge", "connectebt",
            "connect ebt", "snap ebt", "benefits", "fidelity", "schwab"
        ),
        "health" to listOf(
            "health", "fitness", "myfitnesspal", "mychart", "ambetter", "pharmacy",
            "cvs", "walgreens", "doctor", "medical", "workout", "steps",
            "sleep", "meditation", "calm", "headspace", "fitbit", "strava",
            "goodrx", "zocdoc"
        ),
        "games" to listOf(
            "game", "games", "epic games", "starcraft", "minecraft",
            "roblox", "fortnite",
            "candy crush", "pokemon", "chess", "solitaire", "steam",
            "playstation", "nintendo", "clash", "puzzle",
            "among us", "call of duty"
        ),
        "tools" to listOf(
            "settings", "calculator", "clock", "files", "file manager",
            "weather", "notes", "flashlight", "scanner", "vpn", "nordvpn", "cleaner",
            "battery", "compass", "converter", "editor", "gallery",
            // Everyday utilities with no brand folder of their own
            // (brand variants still match their brand rule first).
            "calendar", "contacts", "phone", "messages", "camera",
            "browser", "downloads", "ipvanish", "dropbox",
            "acrobat", "adobe acrobat", "adobe scan",
            // Glued brand labels the generic words miss:
            // CamScanner is not the word "scanner", AccuWeather
            // is not the word "weather".
            "camscanner", "accuweather"
        )
    )

    /**
     * Which folder the companion would put this app in, or null if it
     * has no good guess (then it stays loose until JP moves it).
     */
    private val PREFIX_STEMS = setOf("minecraft", "pokemon")

    fun suggestFolderId(packageName: String, label: String): String? {
        val pkg = packageName.lowercase()
        val name = label.lowercase()
        val labelWords = name.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        val pkgSegments = pkg.split(".")
        // Context exceptions before the generic first-match rules:
        // a police scanner is a tool, not music ("radio"), and
        // Doctor Who is a game, not health ("doctor").
        if ("police scanner" in name || "scanner radio" in name ||
            "police radio" in name || "weather radio" in name ||
            "radio scanner" in name || "emergency radio" in name ||
            // A puzzle alarm clock is a clock, a music video
            // maker is an editor — not a game / music app.
            "puzzle alarm" in name || "music video" in name
        ) return "tools"
        if ("doctor who" in name) return "games"
        for ((folderId, needles) in RULES) {
            val hit = needles.any { needle ->
                when {
                    // Package fragments ("com.google.") match as
                    // substrings. Phrases ("google drive") must
                    // match whole consecutive label words: raw
                    // substring claimed "Display Store" for
                    // Google ("play store") and "Meta Question"
                    // for Meta ("meta quest").
                    needle.contains(".") ->
                        pkg.contains(needle) || name.contains(needle)
                    needle.contains(" ") -> {
                        val words = needle.split(" ")
                        labelWords.windowed(words.size).any { it == words }
                    }
                    // Single words must match a whole label word or a
                    // whole package segment, so "word" does not claim
                    // Password Manager and "git" does not claim
                    // Digital. Prefix matching is only for the few
                    // stems whose real packages glue a suffix on
                    // (minecraftpe, pokemongo) — a general prefix rule
                    // claimed TeamSpeak for Microsoft ("teams") and
                    // Chimera for Money ("chime").
                    else -> needle in labelWords || needle in pkgSegments ||
                        (needle in PREFIX_STEMS &&
                            pkgSegments.any { it.startsWith(needle) })
                }
            }
            if (hit) return folderId
        }
        return null
    }
}
