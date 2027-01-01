package com.chronicproductions.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.concurrent.Executors

/**
 * In-app update check against GitHub Releases (pre-releases included).
 * One anonymous GET to the public GitHub API, at most once a day on
 * launch (Settings can force a check). No tracking, nothing sent
 * about the user or the phone. If a newer release with an APK asset
 * exists, the caller shows a prompt; Download opens the APK asset
 * URL in the browser, where Android handles the install.
 */
object UpdateChecker {

    data class Update(val tag: String, val apkUrl: String, val releaseUrl: String)

    private const val RELEASES_API =
        "https://api.github.com/repos/Chronic-productions/chronic-launcher/releases?per_page=5"
    private const val PREFS = "updates"
    private const val KEY_LAST_CHECK = "last_check_date"

    /** Current app version, e.g. "0.1.1" (matches the release tag). */
    fun currentVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    } catch (e: Exception) {
        "0.0.0"
    }

    /** "v0.1.1-beta" / "0.1.1" -> [0, 1, 1]; unparseable parts count as 0. */
    fun parseVersion(raw: String): List<Int> =
        raw.trim().removePrefix("v").substringBefore("-").split(".")
            .map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }

    fun isNewer(candidate: String, current: String): Boolean {
        val a = parseVersion(candidate)
        val b = parseVersion(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /**
     * Check for an update on a background thread; [onResult] runs on
     * the main thread with the newer [Update], or null when up to
     * date / offline / throttled. Unless [force], runs at most once
     * per calendar day.
     */
    fun check(context: Context, force: Boolean, onResult: (Update?) -> Unit) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = LocalDate.now().toString()
        if (!force && prefs.getString(KEY_LAST_CHECK, null) == today) {
            onResult(null)
            return
        }
        val current = currentVersion(context)
        Executors.newSingleThreadExecutor().execute {
            // Only a successful check counts for the once-a-day
            // throttle; offline failures retry next launch.
            val result = runCatching { fetchLatest(current) }
            if (result.isSuccess) {
                prefs.edit().putString(KEY_LAST_CHECK, today).apply()
            }
            val update = result.getOrNull()
            Handler(Looper.getMainLooper()).post { onResult(update) }
        }
    }

    private fun fetchLatest(current: String): Update? {
        val connection = URL(RELEASES_API).openConnection() as HttpURLConnection
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "chronic-launcher")
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        if (connection.responseCode != 200) {
            throw IllegalStateException("GitHub API ${connection.responseCode}")
        }
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        val releases = JSONArray(body)
        var best: Update? = null
        for (i in 0 until releases.length()) {
            val release = releases.getJSONObject(i)
            if (release.optBoolean("draft")) continue
            val tag = release.optString("tag_name")
            if (tag.isEmpty() || !isNewer(tag, current)) continue
            if (best != null && !isNewer(tag, best.tag)) continue
            val assets = release.optJSONArray("assets") ?: continue
            for (j in 0 until assets.length()) {
                val asset = assets.getJSONObject(j)
                if (asset.optString("name").endsWith(".apk")) {
                    best = Update(
                        tag = tag,
                        apkUrl = asset.optString("browser_download_url"),
                        releaseUrl = release.optString("html_url")
                    )
                    break
                }
            }
        }
        return best
    }

    /** Open the APK download in the browser (Android installs from there). */
    fun openDownload(context: Context, update: Update) {
        val url = update.apkUrl.ifEmpty { update.releaseUrl }
        if (url.isEmpty()) return
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            // No browser available; nothing safe to fall back to.
        }
    }
}
