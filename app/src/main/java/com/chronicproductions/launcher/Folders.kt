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
            "com.google.", "gmail", "youtube", "google drive", "google photos",
            "google maps", "google calendar", "google chrome", "google play",
            "google docs", "google sheets", "google meet", "google home",
            "google wallet", "google news", "google keep", "google translate"
        ),
        "meta" to listOf(
            "com.facebook.", "com.instagram.", "com.whatsapp",
            "facebook", "instagram", "messenger", "whatsapp", "threads",
            "meta ai", "meta quest", "horizon"
        ),
        "microsoft" to listOf(
            "com.microsoft.", "microsoft", "outlook", "onedrive",
            "teams", "word", "excel", "powerpoint", "onenote",
            "copilot", "edge", "xbox"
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
            "reddit", "discord", "signal", "onlyfans", "chaturbate", "twitch"
        ),
        "music" to listOf(
            "spotify", "music", "soundcloud", "pandora", "tidal", "deezer",
            "audio", "podcast", "radio", "shazam", "bandcamp"
        ),
        "money" to listOf(
            "bank", "chime", "cash app", "venmo", "paypal", "wallet",
            "coinbase", "robinhood", "finance", "budget", "credit", "zelle",
            "bioLife".lowercase(), "ebt", "snap", "benefits"
        ),
        "health" to listOf(
            "health", "fitness", "mychart", "ambetter", "pharmacy",
            "cvs", "walgreens", "doctor", "medical", "workout", "steps",
            "sleep", "meditation", "calm", "headspace"
        ),
        "games" to listOf(
            "game", "starcraft", "minecraft", "roblox", "fortnite",
            "candy crush", "pokemon", "chess", "solitaire", "steam",
            "playstation", "nintendo", "clash", "puzzle"
        ),
        "tools" to listOf(
            "settings", "calculator", "clock", "files", "file manager",
            "weather", "notes", "flashlight", "scanner", "vpn", "cleaner",
            "battery", "compass", "converter", "editor", "gallery"
        )
    )

    /**
     * Which folder the companion would put this app in, or null if it
     * has no good guess (then it stays loose until JP moves it).
     */
    fun suggestFolderId(packageName: String, label: String): String? {
        val pkg = packageName.lowercase()
        val name = label.lowercase()
        val labelWords = name.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        val pkgSegments = pkg.split(".")
        for ((folderId, needles) in RULES) {
            val hit = needles.any { needle ->
                when {
                    // Package fragments ("com.google.") and phrases
                    // ("google drive") match as substrings.
                    needle.contains(".") || needle.contains(" ") ->
                        pkg.contains(needle) || name.contains(needle)
                    // Single words must match a whole label word or a
                    // whole package segment, so "word" does not claim
                    // Password Manager, "git" does not claim Digital,
                    // and "snap" does not claim Snapseed.
                    else -> needle in labelWords || needle in pkgSegments ||
                        pkgSegments.any { it.startsWith(needle) && needle.length >= 5 }
                }
            }
            if (hit) return folderId
        }
        return null
    }
}
