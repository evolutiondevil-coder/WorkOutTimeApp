package bg.evolution.ritam.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import bg.evolution.ritam.BuildConfig
import bg.evolution.ritam.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A version published on the GitHub Releases page. */
data class ReleaseInfo(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val apkSize: Long,
    val pageUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Downloading(val release: ReleaseInfo, val progress: Float) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo, val file: File) : UpdateState
    data class Installing(val release: ReleaseInfo) : UpdateState
    data class Failed(val reason: Reason, val release: ReleaseInfo? = null) : UpdateState

    enum class Reason { NETWORK, NOT_FOUND, SIGNATURE, INSTALL, PERMISSION }
}

/**
 * Checks the GitHub Releases page for a newer version when the app starts, downloads the
 * APK by itself and installs it when the user taps "Install" (Android always asks the user
 * to confirm installing apps that don't come from an app store).
 *
 * Safety: only APKs with this app's package name and the same signing certificate are
 * installed, so a tampered download is rejected.
 */
class UpdateManager(
    private val context: Context,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var job: Job? = null

    /** The last fully downloaded and verified update, kept for retries. */
    private var ready: UpdateState.ReadyToInstall? = null

    private fun setReady(release: ReleaseInfo, file: File) {
        val r = UpdateState.ReadyToInstall(release, file)
        ready = r
        _state.value = r
    }
    private val dir get() = File(context.cacheDir, "updates").apply { mkdirs() }

    /** Updates only make sense for the signed release build. */
    val supported: Boolean get() = !BuildConfig.DEBUG && BuildConfig.UPDATE_REPO.isNotBlank()

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /** True while something must not be interrupted (a workout): no update is installed then. */
    var busy: () -> Boolean = { false }

    private val _lastChecked = MutableStateFlow<Long?>(null)

    /** When GitHub last answered (wall-clock time), for Settings. */
    val lastChecked: StateFlow<Long?> = _lastChecked.asStateFlow()

    private var lastAttempt = 0L

    /**
     * Called every time the app comes to the screen: checks GitHub when the app is opened and
     * again when it returns after a while, and downloads anything new in the background.
     */
    fun checkIfDue() {
        if (!supported || !settings.current.autoUpdate) return
        val now = SystemClock.elapsedRealtime()
        if (lastAttempt != 0L && now - lastAttempt < CHECK_EVERY_MS) return
        lastAttempt = now
        check(userInitiated = false)
    }

    /** "Check for updates" button. */
    fun checkNow() {
        if (!supported) return
        lastAttempt = SystemClock.elapsedRealtime()
        check(userInitiated = true)
    }

    /**
     * Back in the app after allowing it to install updates: carry on with the install the user
     * already asked for.
     */
    fun resumeAfterPermission() {
        val s = _state.value
        if (s is UpdateState.Failed && s.reason == UpdateState.Reason.PERMISSION && canInstall() && ready?.file?.exists() == true) install()
    }

    private fun check(userInitiated: Boolean) {
        val s = _state.value
        if (s is UpdateState.Checking || s is UpdateState.Downloading || s is UpdateState.Installing) return
        if (s is UpdateState.ReadyToInstall && s.file.exists()) return
        if (s is UpdateState.Failed && s.reason == UpdateState.Reason.PERMISSION && ready?.file?.exists() == true) return
        job = scope.launch(Dispatchers.IO) {
            _state.value = UpdateState.Checking
            val release = try {
                fetchLatest()
            } catch (e: Exception) {
                Log.w(TAG, "Update check failed: ${e.message}")
                _state.value = if (userInitiated) UpdateState.Failed(UpdateState.Reason.NETWORK) else UpdateState.Idle
                return@launch
            }
            _lastChecked.value = System.currentTimeMillis()
            if (release == null) {
                _state.value = if (userInitiated) UpdateState.Failed(UpdateState.Reason.NOT_FOUND) else UpdateState.Idle
                return@launch
            }
            if (!isNewer(release.version, currentVersion)) {
                cleanup(keep = null)
                _state.value = UpdateState.UpToDate
                return@launch
            }
            download(release)
        }
    }

    /**
     * The newest release. GitHub lets a phone ask its API only 60 times an hour per network
     * address, and on mobile networks many phones share one; when the API refuses, the public
     * "latest release" page says the same thing without the limit.
     */
    private fun fetchLatest(): ReleaseInfo? = try {
        fetchFromApi()
    } catch (e: ApiRefused) {
        Log.i(TAG, "GitHub API refused (${e.message}), using the release page")
        fetchFromPage()
    }

    private class ApiRefused(code: Int) : IOException("HTTP $code")

    private fun fetchFromPage(): ReleaseInfo? {
        val repo = BuildConfig.UPDATE_REPO
        val conn = (URL("https://github.com/$repo/releases/latest").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "Ritam-Android")
        }
        try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (code !in 300..399) throw IOException("HTTP $code")
            return releaseFromLatestPage(conn.getHeaderField("Location") ?: return null, repo, BuildConfig.UPDATE_TAG_PREFIX)
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchFromApi(): ReleaseInfo? {
        val url = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases?per_page=20")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Ritam-Android")
        }
        try {
            when (conn.responseCode) {
                HttpURLConnection.HTTP_OK -> Unit
                HttpURLConnection.HTTP_NOT_FOUND -> return null // no release yet, or the repository is private
                HttpURLConnection.HTTP_FORBIDDEN, 429 -> throw ApiRefused(conn.responseCode)
                else -> throw IOException("HTTP ${conn.responseCode}")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            return newest(body, BuildConfig.UPDATE_TAG_PREFIX)
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun download(release: ReleaseInfo) {
        val target = File(dir, "update-${release.version}.apk")
        if (target.exists() && target.length() == release.apkSize && verify(target)) {
            setReady(release, target)
            return
        }
        cleanup(keep = null)
        _state.value = UpdateState.Downloading(release, 0f)
        val partial = File(dir, "update-${release.version}.part")
        try {
            val conn = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Ritam-Android")
                setRequestProperty("Accept", "application/octet-stream")
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
                conn.inputStream.use { input ->
                    partial.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastReported = 0f
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val p = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                            if (p - lastReported >= 0.01f) {
                                lastReported = p
                                _state.value = UpdateState.Downloading(release, p)
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (release.apkSize > 0 && partial.length() != release.apkSize) throw IOException("Incomplete download")
            if (!partial.renameTo(target)) throw IOException("Rename failed")
        } catch (e: Exception) {
            Log.w(TAG, "Update download failed: ${e.message}")
            partial.delete()
            _state.value = UpdateState.Failed(UpdateState.Reason.NETWORK, release)
            return
        }
        if (!verify(target)) {
            target.delete()
            _state.value = UpdateState.Failed(UpdateState.Reason.SIGNATURE, release)
            return
        }
        setReady(release, target)
    }

    /** The APK must be this app, a newer build, and signed with the same key. */
    private fun verify(apk: File): Boolean {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apk.path, flags) ?: return false
        if (archive.packageName != context.packageName) return false
        val installed = runCatching { pm.getPackageInfo(context.packageName, flags) }.getOrNull() ?: return false
        if (versionCode(archive) <= versionCode(installed)) return false
        val theirs = signatures(archive)
        val ours = signatures(installed)
        // Some Android versions don't report certificates for archives; the installer
        // still refuses a different signer in that case.
        return theirs.isEmpty() || theirs == ours
    }

    private fun versionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()

    private fun signatures(info: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.let { si -> if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory }
        } else {
            @Suppress("DEPRECATION") info.signatures
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.map { s -> md.digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opens the system screen where the user allows this app to install updates. */
    fun installPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Hands the downloaded APK to the system installer. */
    fun install() {
        val pending = ready?.takeIf { it.file.exists() } ?: return
        // Installing closes the app, and with it a running workout.
        if (busy()) return
        if (!canInstall()) {
            // The user first has to allow this app to install updates; they tap "Install" again afterwards.
            _state.value = UpdateState.Failed(UpdateState.Reason.PERMISSION, pending.release)
            runCatching { context.startActivity(installPermissionIntent()) }
            return
        }
        _state.value = UpdateState.Installing(pending.release)
        scope.launch(Dispatchers.IO) {
            try {
                val installer = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    setSize(pending.file.length())
                    if (Build.VERSION.SDK_INT >= 31) {
                        // Lets Android 12+ update without an extra prompt once this app installed itself before.
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                }
                val sessionId = installer.createSession(params)
                installer.openSession(sessionId).use { session ->
                    session.openWrite("base.apk", 0, pending.file.length()).use { out ->
                        pending.file.inputStream().use { it.copyTo(out, 64 * 1024) }
                        session.fsync(out)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    val status = PendingIntent.getBroadcast(
                        context, sessionId, Intent(context, InstallStatusReceiver::class.java), flags,
                    )
                    session.commit(status.intentSender)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Install failed", e)
                withContext(Dispatchers.Main) { onInstallFailed() }
            }
        }
    }

    /** Called by [InstallStatusReceiver] when the installer reports an error or the user cancels. */
    fun onInstallFailed(cancelled: Boolean = false) {
        val r = ready
        _state.value = when {
            cancelled && r != null && r.file.exists() -> r
            else -> UpdateState.Failed(UpdateState.Reason.INSTALL, r?.release)
        }
    }

    /** An APK this app downloaded and hasn't deleted yet. */
    fun downloadedUpdate(): File? = dir.listFiles()?.firstOrNull { it.name.endsWith(".apk") }

    /** Deletes downloaded APKs (after a successful update or when they're outdated). */
    fun cleanup(keep: File?) {
        dir.listFiles()?.filter { it != keep }?.forEach { it.delete() }
    }

    companion object {
        private const val TAG = "Updates"

        /** How often to look again while the app stays open in the background. */
        const val CHECK_EVERY_MS = 30 * 60_000L

        /**
         * The release that ".../releases/latest" redirects to, e.g. ".../releases/tag/v1.4.0".
         * The APK's address follows from the tag, because every release names it Ritam-<version>.apk.
         * Its size isn't known here; the signature check still guards the download.
         */
        fun releaseFromLatestPage(location: String, repo: String, prefix: String): ReleaseInfo? {
            val tag = location.substringAfter("/releases/tag/", "").substringBefore('?').substringBefore('#').trimEnd('/')
            if (tag.isBlank() || !tag.startsWith(prefix)) return null
            val version = tag.removePrefix(prefix).removePrefix("v")
            if (version.isBlank() || !version.first().isDigit()) return null
            return ReleaseInfo(
                version = version,
                notes = "",
                apkUrl = "https://github.com/$repo/releases/download/$tag/Ritam-$version.apk",
                apkSize = 0,
                pageUrl = "https://github.com/$repo/releases/tag/$tag",
            )
        }

        /**
         * The main points of a release's notes for the update screen: the bullet list before the
         * installation part, each as (title, first sentence). "- **Four voices:** Maria and…"
         * becomes ("Four voices", "Maria and…").
         */
        fun highlights(notes: String, max: Int = 4): List<Pair<String?, String>> {
            val out = mutableListOf<Pair<String?, String>>()
            for (raw in notes.lines()) {
                val line = raw.trim()
                // The bullets end where the installation steps begin.
                if (out.isNotEmpty() && line.startsWith("**") && !line.startsWith("**Ритъм")) break
                if (!line.startsWith("- ") && !line.startsWith("* ")) continue
                val item = line.drop(2).trim()
                val m = Regex("""^\*\*(.+?)\*\*:?\s*(.*)$""").find(item)
                val (title, text) = if (m != null) {
                    m.groupValues[1].trim().trimEnd(':').trim() to m.groupValues[2]
                } else null to item
                val clean = text.replace("**", "").replace("`", "").trim()
                val sentence = Regex("""^(.+?[.!?])(\s|$)""").find(clean)?.groupValues?.get(1) ?: clean
                if (title == null && sentence.isBlank()) continue
                // Under its own title the sentence stands alone, so it starts with a capital.
                out += title to sentence.replaceFirstChar { it.uppercase() }
                if (out.size == max) break
            }
            return out
        }

        /** The newest published release whose tag starts with [prefix] and that has an APK. */
        fun newest(json: String, prefix: String): ReleaseInfo? {
            val arr = JSONArray(json)
            var best: ReleaseInfo? = null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("tag_name").startsWith(prefix)) continue
                val r = parseRelease(o, prefix) ?: continue
                if (best == null || isNewer(r.version, best.version)) best = r
            }
            return best
        }

        /** Parses one GitHub release. Returns null if it is a draft, a pre-release or has no APK. */
        fun parseRelease(o: JSONObject, prefix: String): ReleaseInfo? {
            if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
            val tag = o.optString("tag_name").takeIf { it.isNotBlank() } ?: return null
            val assets = o.optJSONArray("assets") ?: return null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.optString("name")
                val url = a.optString("browser_download_url")
                // The Wear OS app is attached to the same release; the phone wants its own APK.
                val watchApp = name.contains("wear", ignoreCase = true)
                if (name.endsWith(".apk", ignoreCase = true) && !watchApp && url.startsWith("https://github.com/")) {
                    return ReleaseInfo(
                        version = tag.removePrefix(prefix).removePrefix("v"),
                        notes = o.optString("body"),
                        apkUrl = url,
                        apkSize = a.optLong("size"),
                        pageUrl = o.optString("html_url"),
                    )
                }
            }
            return null
        }

        /** "1.10.0" is newer than "1.9.2"; suffixes such as "-debug" are ignored. */
        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}
