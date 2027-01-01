package com.bedroom.remote

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Keeps TV Remote up to date from this project's GitHub releases.
 *
 * Looks when the app is opened (every few hours at most), downloads a newer version, and installs it once the app
 * has been in the background for a minute, so it never restarts while you're using it. Android may still want a
 * tap the first time; then the app shows "Install" instead.
 *
 * Only an APK of this same app, signed with the same key as the one installed, with a higher version is accepted.
 * (Android checks that again itself.) Nothing about the TV or the pairing is sent: it's a plain public download.
 */
object Updater {
    private const val LATEST = "https://api.github.com/repos/xWildz/BedroomLauncher/releases/latest"
    private const val DOWNLOADS = "https://github.com/xWildz/BedroomLauncher/releases/download/"
    private const val APK = "TV-Remote.apk"
    private const val PREFS = "updates"
    private const val EVERY_MS = 4 * 3_600_000L
    private const val MAX_BYTES = 100L * 1024 * 1024
    private const val IDLE_MS = 60_000L

    /** What to show: nothing going on, or something the person can see or tap. */
    sealed class State {
        data object Idle : State()
        data object Checking : State()
        data object UpToDate : State()
        data class Downloading(val version: String, val percent: Int) : State()
        data class Ready(val version: String) : State()
        data class Installing(val version: String) : State()
        data class Failed(val why: String) : State()
    }

    var state by mutableStateOf<State>(State.Idle)
        private set

    /** Android wants a tap for this update (first time, or an older Android). */
    var needsTap by mutableStateOf(false)
        private set

    /** Files being sent to the TV right now: never update in the middle of that. */
    val busy = AtomicInteger(0)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private val working = AtomicBoolean(false)
    @Volatile private var onScreen = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun auto(ctx: Context) = prefs(ctx).getBoolean("auto", true)
    fun setAuto(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("auto", on).apply()
    }

    fun installedVersion(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()

    private fun file(ctx: Context) = File(ctx.cacheDir, "update.apk")

    // ---- when to do things ----

    fun appOpened(ctx: Context) {
        val app = ctx.applicationContext
        onScreen = true
        main.removeCallbacksAndMessages(null)
        if (!auto(app)) return
        val last = prefs(app).getLong("checked", 0)
        val now = System.currentTimeMillis()
        if (state is State.Ready || (now - last in 0 until EVERY_MS)) {
            if (state is State.Idle) restore(app)
            return
        }
        check(app, asked = false)
    }

    fun appClosed(ctx: Context) {
        val app = ctx.applicationContext
        onScreen = false
        main.removeCallbacksAndMessages(null)
        if (auto(app) && Build.VERSION.SDK_INT >= 31) main.postDelayed({ installQuietly(app) }, IDLE_MS)
    }

    private fun installQuietly(app: Context) {
        if (onScreen || needsTap || state !is State.Ready) return
        if (busy.get() > 0) {
            main.postDelayed({ installQuietly(app) }, IDLE_MS)
            return
        }
        install(app)
    }

    /** A download from earlier that hasn't been installed yet. */
    private fun restore(app: Context) {
        if (!working.compareAndSet(false, true)) return
        scope.launch {
            try {
                val f = file(app)
                if (f.exists()) {
                    val v = checkApk(app, f)
                    if (v != null) state = State.Ready(v) else f.delete()
                }
            } finally {
                working.set(false)
            }
        }
    }

    // ---- look and download ----

    /** [asked]: the person tapped "Check now", so say how it went either way. */
    fun check(ctx: Context, asked: Boolean) {
        val app = ctx.applicationContext
        if (!working.compareAndSet(false, true)) return
        scope.launch {
            try {
                if (asked) state = State.Checking
                val rel = latest()
                prefs(app).edit().putLong("checked", System.currentTimeMillis()).apply()
                val newer = rel != null && isNewer(rel.version, installedVersion(app))
                if (rel == null || !newer) {
                    file(app).delete()
                    state = if (asked) State.UpToDate else State.Idle
                    return@launch
                }
                val f = file(app)
                if (!f.exists() || checkApk(app, f) != rel.version) download(rel, f)
                val v = checkApk(app, f)
                if (v == null) {
                    f.delete()
                    state = State.Failed("The download isn't signed with this app's key, so it wasn't used.")
                    return@launch
                }
                state = State.Ready(v)
                if (!onScreen) main.post { appClosed(app) }
            } catch (e: Exception) {
                state = if (asked) State.Failed("Couldn't get the update from GitHub. Check the phone's internet and try again.") else State.Idle
            } finally {
                working.set(false)
            }
        }
    }

    class Release(val version: String, val url: String, val size: Long, val sha256: String?)

    /** The newest release, or null if there isn't one with a phone app in it. */
    private fun latest(): Release? {
        val conn = open(LATEST)
        try {
            if (conn.responseCode == 404) return null // no releases yet
            if (conn.responseCode != 200) throw java.io.IOException("HTTP ${conn.responseCode}")
            return parse(conn.inputStream.use { String(it.readBytes(), Charsets.UTF_8) })
        } finally {
            conn.disconnect()
        }
    }

    fun parse(json: String): Release? {
        val j = JSONObject(json)
        val version = versionFromTag(j.optString("tag_name")) ?: return null
        val assets = j.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name") != APK) continue
            val url = a.optString("browser_download_url")
            val size = a.optLong("size")
            if (!url.startsWith(DOWNLOADS) || size !in 1..MAX_BYTES) return null
            return Release(version, url, size, a.optString("digest").removePrefix("sha256:").takeIf { it.length == 64 })
        }
        return null
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 30_000
        setRequestProperty("Accept", if (url == LATEST) "application/vnd.github+json" else "application/octet-stream")
        setRequestProperty("User-Agent", "TV-Remote")
    }

    private fun download(rel: Release, to: File) {
        state = State.Downloading(rel.version, 0)
        val part = File(to.path + ".part")
        val conn = open(rel.url)
        try {
            if (conn.responseCode != 200) throw java.io.IOException("HTTP ${conn.responseCode}")
            val sha = MessageDigest.getInstance("SHA-256")
            var got = 0L
            conn.inputStream.use { ins ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        got += n
                        if (got > rel.size) throw java.io.IOException("too long")
                        sha.update(buf, 0, n)
                        out.write(buf, 0, n)
                        val pct = (got * 100 / rel.size).toInt()
                        if ((state as? State.Downloading)?.percent != pct) state = State.Downloading(rel.version, pct)
                    }
                }
            }
            if (got != rel.size) throw java.io.IOException("cut short")
            if (rel.sha256 != null && !rel.sha256.equals(Signer.hex(sha.digest()), ignoreCase = true)) throw java.io.IOException("damaged")
            to.delete()
            if (!part.renameTo(to)) throw java.io.IOException("can't save")
        } finally {
            conn.disconnect()
            part.delete()
        }
    }

    // ---- checks ----

    /** "tv-2.3.2-phone-3.8.4" -> "3.8.4" */
    fun versionFromTag(tag: String): String? = Regex("phone-(\\d+(?:\\.\\d+){1,3})$").find(tag)?.groupValues?.get(1)

    /** Compares the numbers only: "3.10.0" is newer than "3.9.2 Fireside Ferret". */
    fun isNewer(a: String, b: String): Boolean {
        fun nums(v: String) = v.trim().substringBefore(' ').split('.').map { it.toIntOrNull() ?: 0 }
        val x = nums(a)
        val y = nums(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrNull(i) ?: 0) - (y.getOrNull(i) ?: 0)
            if (d != 0) return d > 0
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun signers(p: PackageInfo?): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) p?.signingInfo?.apkContentsSigners else p?.signatures
        return sigs.orEmpty().map { Signer.hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
    }

    /** The file's version number if it's a newer version of this app with the same signature, else null. */
    @Suppress("DEPRECATION")
    private fun checkApk(app: Context, f: File): String? = runCatching {
        val flag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val pm = app.packageManager
        val apk = pm.getPackageArchiveInfo(f.path, flag) ?: return@runCatching null
        val me = pm.getPackageInfo(app.packageName, flag)
        fun code(p: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()
        val mine = signers(me)
        if (apk.packageName == app.packageName && mine.isNotEmpty() && signers(apk) == mine && code(apk) > code(me)) {
            apk.versionName.orEmpty().substringBefore(' ')
        } else null
    }.getOrNull()

    // ---- install ----

    /** True if Android lets this app install its own updates (a one-time switch in Settings). */
    fun allowed(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    fun askAllowed(ctx: Context) {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val version = (state as? State.Ready)?.version ?: return
        if (!working.compareAndSet(false, true)) return
        state = State.Installing(version)
        scope.launch {
            val inst = app.packageManager.packageInstaller
            var id = -1
            try {
                val f = file(app)
                if (checkApk(app, f) == null) throw java.io.IOException("not usable")
                inst.mySessions.forEach { runCatching { inst.abandonSession(it.sessionId) } } // leftovers
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(app.packageName)
                    setSize(f.length())
                    if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                id = inst.createSession(params)
                inst.openSession(id).use { s ->
                    s.openWrite("update", 0, f.length()).use { out ->
                        f.inputStream().use { it.copyTo(out) }
                        s.fsync(out)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    val done = PendingIntent.getBroadcast(app, 77, Intent(app, UpdateReceiver::class.java), flags)
                    s.commit(done.intentSender)
                }
            } catch (e: Exception) {
                if (id >= 0) runCatching { inst.abandonSession(id) }
                state = State.Failed("The update couldn't be installed. Try \"Check now\" again.")
            } finally {
                working.set(false)
            }
        }
    }

    /** Android's answer. (When it works, the app has already been replaced and nothing here runs.) */
    fun result(ctx: Context, intent: Intent) {
        val version = (state as? State.Installing)?.version ?: "update"
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                needsTap = true
                state = State.Ready(version)
                // Only on screen: a prompt must never pop up over something else.
                if (onScreen && confirm != null) {
                    runCatching { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> state = State.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> state = State.Ready(version) // "Cancel" on Android's question
            PackageInstaller.STATUS_FAILURE_STORAGE -> state = State.Failed("Not enough free space on the phone for the update.")
            PackageInstaller.STATUS_FAILURE_BLOCKED ->
                state = State.Failed("The phone blocked the update. On a Samsung, check Settings > Security and privacy > Auto Blocker.")
            else -> state = State.Failed("The update couldn't be installed. Try \"Check now\" again.")
        }
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.result(context.applicationContext, intent)
}
