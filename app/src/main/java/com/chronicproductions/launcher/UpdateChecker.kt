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

    /**
     * Check outcome. [failed] separates "couldn't check" (offline /
     * API error) from a real "up to date", so a manual check never
     * lies. [update] is null in both of those cases.
     */
    data class Result(
        val update: Update?,
        val failed: Boolean,
        // A newer release exists but its APK has not attached yet
        // (the publish flow creates this window every release).
        // Without this, a manual check in that window lied and
        // said "up to date".
        val pending: Boolean = false
    )

    private const val RELEASES_API =
        "https://api.github.com/repos/Chronic-productions/chronic-launcher/releases?per_page=5"
    private const val PREFS = "updates"
    private const val KEY_LAST_CHECK = "last_check_date"
    private const val KEY_PROMPTED_DATE = "prompted_date"
    private const val KEY_LAST_ATTEMPT = "last_attempt_ms"
    // Non-definitive results (offline, APK still attaching) retry,
    // but not on every home resume: this is the resident launcher,
    // so returning home would otherwise fire a GitHub API call
    // every time and burn the unauthenticated quota.
    private const val RETRY_AFTER_MS = 30 * 60 * 1000L

    /**
     * True if an update prompt already showed today (any screen).
     * A future stored date (clock set forward, then back) also
     * counts, matching check()'s guard, instead of re-prompting
     * every launch until the real date catches up.
     */
    fun promptedToday(context: Context, tag: String? = null): Boolean {
        val prompted = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PROMPTED_DATE, null) ?: return false
        // Stored as "date|tag" (older builds stored the date only).
        // Snoozing is per release: prompting the older release
        // while a newer one's APK was still attaching used to
        // snooze the newer one for the whole day too.
        val parts = prompted.split("|", limit = 2)
        if (parts[0] < LocalDate.now().toString()) return false
        if (tag == null || parts.size < 2) return true
        return !isNewer(tag, parts[1])
    }

    /**
     * Record that an update prompt showed today, so tapping
     * "Later" in Settings does not re-prompt seconds later on
     * the home screen (and vice versa).
     */
    fun markPrompted(context: Context, tag: String? = null) {
        val value = LocalDate.now().toString() +
            if (tag != null) "|$tag" else ""
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PROMPTED_DATE, value)
            .apply()
    }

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
     * the main thread. Unless [force], runs at most once per
     * calendar day.
     */
    fun check(context: Context, force: Boolean, onResult: (Result) -> Unit) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = LocalDate.now().toString()
        val lastCheck = prefs.getString(KEY_LAST_CHECK, null)
        if (!force && lastCheck != null && lastCheck >= today) {
            onResult(Result(null, failed = false))
            return
        }
        if (!force) {
            val lastAttempt = prefs.getLong(KEY_LAST_ATTEMPT, 0L)
            val now = System.currentTimeMillis()
            if (lastAttempt in 1..now && now - lastAttempt < RETRY_AFTER_MS) {
                onResult(Result(null, failed = false))
                return
            }
        }
        val current = currentVersion(context)
        val executor = Executors.newSingleThreadExecutor()
        executor.execute {
            val fetched = runCatching { fetchLatest(current) }
            // Stamp the once-a-day throttle only on a definitive
            // "up to date". A failed check retries next launch, a
            // newer release whose APK has not attached yet retries
            // (the publish flow creates that window every time),
            // and a found update retries too — otherwise the
            // prompt is lost for the day if the activity is
            // recreated before JP sees it. MainActivity guards
            // against re-prompting the same day in one process.
            val definitive = fetched.getOrNull()
                ?.let { it.first == null && !it.second } ?: false
            if (definitive) {
                prefs.edit().putString(KEY_LAST_CHECK, today).apply()
            } else {
                prefs.edit()
                    .putLong(KEY_LAST_ATTEMPT, System.currentTimeMillis())
                    .apply()
            }
            val result = Result(
                update = fetched.getOrNull()?.first,
                failed = fetched.isFailure,
                pending = fetched.getOrNull()?.second ?: false
            )
            Handler(Looper.getMainLooper()).post { onResult(result) }
        }
        executor.shutdown()
    }

    /**
     * Newest newer release with an APK, plus whether an even newer
     * release exists without an APK yet (asset still attaching).
     */
    private fun fetchLatest(current: String): Pair<Update?, Boolean> {
        val connection = URL(RELEASES_API).openConnection() as HttpURLConnection
        try {
            return fetchLatest(connection, current)
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchLatest(
        connection: HttpURLConnection,
        current: String
    ): Pair<Update?, Boolean> {
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "chronic-launcher")
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        if (connection.responseCode != 200) {
            connection.errorStream?.close()
            throw IllegalStateException("GitHub API ${connection.responseCode}")
        }
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        val releases = JSONArray(body)
        var best: Update? = null
        var maxNoApkTag: String? = null
        for (i in 0 until releases.length()) {
            val release = releases.getJSONObject(i)
            if (release.optBoolean("draft")) continue
            val tag = release.optString("tag_name")
            if (tag.isEmpty() || !isNewer(tag, current)) continue
            var apkUrl: String? = null
            val assets = release.optJSONArray("assets")
            if (assets != null) {
                for (j in 0 until assets.length()) {
                    val asset = assets.getJSONObject(j)
                    if (asset.optString("name").endsWith(".apk")) {
                        apkUrl = asset.optString("browser_download_url")
                        break
                    }
                }
            }
            if (apkUrl == null) {
                // Track the newest no-APK tag and compare at the
                // end: flagging inline made an older no-APK
                // release seen before a newer APK release report
                // a spurious pending update.
                if (maxNoApkTag == null || isNewer(tag, maxNoApkTag)) {
                    maxNoApkTag = tag
                }
                continue
            }
            if (best == null || isNewer(tag, best.tag)) {
                best = Update(
                    tag = tag,
                    apkUrl = apkUrl,
                    releaseUrl = release.optString("html_url")
                )
            }
        }
        val found = best
        val pending = maxNoApkTag?.let {
            found == null || isNewer(it, found.tag)
        } ?: false
        return best to pending
    }

    /**
     * Open the APK download in the browser (Android installs
     * from there). False when nothing could open it, so the
     * caller can say so instead of Download doing nothing.
     */
    fun openDownload(context: Context, update: Update): Boolean {
        val url = update.apkUrl.ifEmpty { update.releaseUrl }
        if (url.isEmpty()) return false
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            true
        } catch (e: Exception) {
            // No browser available; nothing safe to fall back to.
            false
        }
    }
}
