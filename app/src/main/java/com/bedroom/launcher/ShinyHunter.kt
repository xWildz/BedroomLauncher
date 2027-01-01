package com.bedroom.launcher

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.PowerManager
import android.util.Log
import org.json.JSONObject
import kotlin.concurrent.thread

/**
 * The shiny hunter's TV side: RetroArch set-up, start/stop, the counter, and the alarm. The hunt itself is in
 * ShinyCore.kt. The phone shows and controls all of this (Games tab, "Shiny hunter").
 */
object ShinyHunter {
    private const val PREFS = "shiny"
    private const val CMD_PORT = 55355
    private const val PAD_PORT = 55400

    @Volatile private var hunt: ShinyHunt? = null
    @Volatile private var plan: HuntPlan? = null
    @Volatile private var status = ""
    private var screenOn: PowerManager.WakeLock? = null
    @Volatile private var lastCheck = ""

    private fun log(ctx: Context) = HuntLog(ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE))
    private fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"
    private fun err(msg: String) = JSONObject().put("ok", false).put("error", msg).toString()

    private fun trace(ctx: Context) = HuntTrace(java.io.File(ctx.applicationContext.filesDir, "shiny-log.txt"))

    fun logText(ctx: Context): String = JSONObject().put("ok", true).put("text", trace(ctx).text()).toString()

    // ---- what the phone shows

    fun json(ctx: Context): String = hunt.let { log(ctx).json(it != null, plan?.mode, status, it) }.toString()

    // ---- RetroArch's settings

    private val SWITCHES = listOf("network_cmd_enable", "network_remote_enable", "network_remote_enable_user_p1")

    /** The installed RetroArch that has a settings file: package to file. */
    private fun config(ctx: Context): Pair<String, String>? {
        val files = RETROARCH.packages.map { it to "/sdcard/Android/data/$it/files/retroarch.cfg" }
        val out = TvShell.run(ctx, files.joinToString("; ") { (_, f) -> "[ -f ${q(f)} ] && echo ${q(f)}" })
        return files.firstOrNull { (_, f) -> out.lines().any { it.trim() == f } }
    }

    private fun isRunning(ctx: Context, pkg: String) = TvShell.run(ctx, "pidof $pkg").trim().isNotEmpty()

    /** state = ready, open (start the game), setup, core (wrong emulator) or error. */
    fun check(ctx: Context): String {
        fun say(state: String, text: String): String {
            if (hunt == null && text != lastCheck) { lastCheck = text; trace(ctx).add("Check: $state. $text") }
            return JSONObject().put("ok", true).put("state", state).put("text", text).toString()
        }
        RetroLink(CMD_PORT).use { link ->
            val v = link.version()
            if (v != null) {
                if (link.read(Gba.EWRAM, 4) != null) return say("ready", "RetroArch $v is ready.")
                val why = link.refusal.orEmpty()
                return when {
                    ("memory map" in why || "descriptor" in why) && link.gameOpen() == true ->
                        say("core", "The open game runs on an emulator core that doesn't share its memory. Open Super Emerald with the mGBA core instead.")
                    else -> say("open", "RetroArch is open. Start Super Emerald and load your save.")
                }
            }
        }
        return try {
            val (pkg, cfg) = config(ctx) ?: return say("error", "I can't find RetroArch's settings file on the TV. Open RetroArch once first.")
            val on = TvShell.run(ctx, "grep -E '^(${SWITCHES.joinToString("|")}) ' ${q(cfg)}").lines().count { it.contains("\"true\"") }
            val running = isRunning(ctx, pkg)
            when {
                on < SWITCHES.size -> say("setup", if (running) "One-time set-up needed. Save in the game, then quit RetroArch first." else "One-time set-up needed.")
                running -> say("open", "RetroArch isn't answering. If its menu is open, close it. If you just did the set-up, quit RetroArch and open it again.")
                else -> say("open", "Open Super Emerald in RetroArch and load your save.")
            }
        } catch (e: Throwable) {
            Log.w(TAG, "shiny check failed", e)
            say("error", "Can't look at RetroArch's settings. Is \"Allow full remote\" on?")
        }
    }

    /**
     * Turns RetroArch's network commands and network gamepad (player 1) on or off. Only while it's closed, because it
     * writes its own copy of the settings when it quits. Keeps a copy of the old file.
     */
    fun setup(ctx: Context, on: Boolean): String = try {
        val found = config(ctx)
        if (found == null) err("I can't find RetroArch's settings file. Open RetroArch once first.")
        else {
            val (pkg, cfg) = found
            if (isRunning(ctx, pkg)) err("Quit RetroArch first (Quit in its menu). Save in the game before you do.")
            else {
                val want = SWITCHES.associateWith { on.toString() } +
                    if (on) mapOf("network_cmd_port" to "$CMD_PORT", "network_remote_base_port" to "$PAD_PORT") else emptyMap()
                val cmd = buildString {
                    append("[ -f ${q("$cfg.bedroom-backup")} ] || cp ${q(cfg)} ${q("$cfg.bedroom-backup")}; ")
                    for ((k, v) in want) append("if grep -q '^$k ' ${q(cfg)}; then sed -i 's/^$k = .*/$k = \"$v\"/' ${q(cfg)}; else echo '$k = \"$v\"' >> ${q(cfg)}; fi; ")
                    append("grep -cE '^(${SWITCHES.joinToString("|")}) = \"$on\"' ${q(cfg)}")
                }
                if (TvShell.run(ctx, cmd).trim().lines().last().trim() == "${SWITCHES.size}") """{"ok":true}"""
                else err("RetroArch's settings didn't change. Nothing was broken; try again.")
            }
        }
    } catch (e: Throwable) {
        Log.w(TAG, "shiny setup failed", e)
        err("Couldn't change RetroArch's settings (${e.javaClass.simpleName})")
    }

    // ---- start and stop

    @Synchronized
    fun start(ctx: Context, mode: String?, ball: Int, turbo: Boolean, timed: Boolean, wish: HuntWish): String {
        if (hunt != null) return err("A hunt is already running")
        val m = HuntMode.values().firstOrNull { it.name == mode } ?: return err("Unknown kind of hunt")
        val app = ctx.applicationContext
        val todo = HuntPlan(m, ball.coerceIn(-1, 1), turbo, timed || !wish.any, log(app).rolls, wish)
        val link = RetroLink(CMD_PORT)
        val pad = NetPad(PAD_PORT)
        var tick = System.nanoTime()
        fun clock(): Long = System.nanoTime().let { now -> ((now - tick) / 1_000_000).also { tick = now } }
        val h = ShinyHunt(link, listOf(pad), todo, { status = it }, { mon -> log(app).checked(mon, clock()) }, onLog = { trace(app).add(it) })
        hunt = h
        plan = todo
        status = "Starting…"
        log(app).started(m)
        stayAwake(app, m != HuntMode.WATCH)
        thread(name = "shiny-hunt") {
            trace(app).add("---- TV, Bedroom Home ${runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()}, RetroArch ${link.version()}: ${link.status()}")
            val end = try {
                h.run()
            } catch (e: Throwable) {
                Log.w(TAG, "Shiny hunt crashed", e)
                HuntEnd.Problem("The hunter hit an error (${e.javaClass.simpleName}). Your game is fine.")
            }
            finish(app, link, end, clock())
            pad.close()
            link.close()
            hunt = null
        }
        return """{"ok":true}"""
    }

    fun stop(ctx: Context): String {
        hunt?.stop() ?: stayAwake(ctx, false)
        return """{"ok":true}"""
    }

    /** Back to zero for a new hunt. The list of shinies found stays. */
    fun reset(ctx: Context): String {
        if (hunt != null) return err("Stop the hunt first")
        log(ctx).reset()
        status = ""
        return json(ctx)
    }

    fun charm(ctx: Context, on: Boolean): String {
        log(ctx).charm(on)
        return json(ctx)
    }

    private fun finish(ctx: Context, link: RetroLink, end: HuntEnd, ms: Long) {
        val log = log(ctx)
        val out = log.ended(end, ms)
        if (end is HuntEnd.Shiny) {
            status = "Found one!"
            link.command("SHOW_MSG SHINY ${end.mon.name.filter { it.code in 32..126 }}! It's yours to catch.")
            Health.event(ctx, "Shiny ${end.mon.name} after ${log.count} checked")
            thread { ring() }
        } else {
            status = "Stopped"
            stayAwake(ctx, false) // a shiny waits in its battle: then the TV stays awake
        }
        Log.i(TAG, "Shiny hunt ended: $out")
    }

    /** Ten seconds of beeps, over the game's own sound. */
    private fun ring() {
        try {
            val t = ToneGenerator(AudioManager.STREAM_MUSIC, 90)
            repeat(10) {
                t.startTone(ToneGenerator.TONE_PROP_BEEP2, 400)
                Thread.sleep(1000)
            }
            t.release()
        } catch (e: Throwable) {
            Log.w(TAG, "Shiny alarm sound failed", e)
        }
    }

    /** The hunt's button presses don't count as someone using the TV, so without this the screensaver would start. */
    @Synchronized
    private fun stayAwake(ctx: Context, on: Boolean) {
        try {
            screenOn?.let { if (it.isHeld) it.release() }
            screenOn = null
            if (!on) return
            @Suppress("DEPRECATION")
            screenOn = ctx.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "BedroomHome:shiny")
                .apply { setReferenceCounted(false); acquire(48 * 3_600_000L) }
        } catch (e: Throwable) {
            Log.w(TAG, "Couldn't keep the screen on for the hunt", e)
        }
    }
}
