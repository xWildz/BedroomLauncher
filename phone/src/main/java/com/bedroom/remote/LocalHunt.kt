package com.bedroom.remote

import android.content.Context
import android.util.Log
import com.bedroom.launcher.HuntEnd
import com.bedroom.launcher.HuntLog
import com.bedroom.launcher.HuntMode
import com.bedroom.launcher.HuntPlace
import com.bedroom.launcher.HuntPlan
import com.bedroom.launcher.HuntWish
import com.bedroom.launcher.HuntTrace
import com.bedroom.launcher.NetPad
import com.bedroom.launcher.RetroLink
import com.bedroom.launcher.ShinyHunt
import org.json.JSONObject

/**
 * Shiny hunting in RetroArch on this phone: the same hunter as on the TV (ShinyCore.kt), talking to the RetroArch
 * next to it instead of the TV's. [HuntService] keeps it alive while RetroArch is on screen. Android doesn't let an
 * app change RetroArch's settings, so those are switched on by hand once.
 */
object LocalHunt {
    private val PACKAGES = listOf("com.retroarch.aarch64", "com.retroarch", "com.retroarch.ra32")
    private val PLACE = HuntPlace(
        30 * 60_000L,
        "In RetroArch, check that Network Commands, Network RetroPad and User 1 Network RetroPad are on, then quit RetroArch and open it again. The game has to run on the mGBA core.",
    )

    @Volatile private var hunt: ShinyHunt? = null
    @Volatile private var plan: HuntPlan? = null
    @Volatile private var status = ""

    val running get() = hunt != null

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("shiny_phone", Context.MODE_PRIVATE)
    private fun log(ctx: Context) = HuntLog(prefs(ctx))
    private fun trace(ctx: Context) = HuntTrace(java.io.File(ctx.applicationContext.filesDir, "shiny-log.txt"))

    /** Same requests and answers as the TV's shiny hunter, so one screen works for both. */
    fun action(ctx: Context, name: String, params: Map<String, String>): JSONObject = when (name) {
        "shiny" -> json(ctx)
        "shinycheck" -> JSONObject().put("ok", true).apply {
            if (PACKAGES.any { p -> runCatching { ctx.packageManager.getPackageInfo(p, 0) }.isSuccess }) {
                put("state", "ready").put("text", "Open Super Emerald in RetroArch and load your save, then come back here and tap Start.")
            } else put("state", "error").put("text", "RetroArch isn't installed on this phone.")
        }
        "shinylog" -> JSONObject().put("ok", true).put("text", trace(ctx).text())
        "shinystart" -> start(ctx, params)
        "shinystop" -> { hunt?.stop(); JSONObject().put("ok", true) }
        "shinyreset" -> if (running) err("Stop the hunt first") else { log(ctx).reset(); json(ctx) }
        "shinycharm" -> { log(ctx).charm(params["on"] == "1"); json(ctx) }
        else -> err("Unknown request")
    }

    private fun err(s: String) = JSONObject().put("ok", false).put("error", s)

    fun json(ctx: Context): JSONObject = hunt.let { log(ctx).json(it != null, plan?.mode, status, it) }

    @Synchronized
    private fun start(ctx: Context, params: Map<String, String>): JSONObject {
        if (running) return err("A hunt is already running")
        val mode = HuntMode.values().firstOrNull { it.name == params["mode"] } ?: return err("Unknown kind of hunt")
        val wish = HuntWish.of(params["nature"], params["ivs"])
        plan = HuntPlan(
            mode, params["ball"]?.toIntOrNull()?.coerceIn(-1, 1) ?: 0, params["turbo"] == "1", params["timed"] == "1" || !wish.any, log(ctx).rolls, wish,
        )
        return JSONObject().put("ok", true) // HuntService calls run()
    }

    /** The whole hunt. Called on [HuntService]'s own thread. Returns how it ended, as in [HuntLog.ended]. */
    fun run(ctx: Context): JSONObject? {
        val todo = plan ?: return null
        val link = RetroLink()
        val pad = NetPad()
        val log = log(ctx)
        val trace = trace(ctx)
        var tick = System.nanoTime()
        fun clock(): Long = System.nanoTime().let { now -> ((now - tick) / 1_000_000).also { tick = now } }
        val h = ShinyHunt(link, listOf(pad), todo, { status = it }, { log.checked(it, clock()) }, PLACE, onLog = { trace.add(it) })
        synchronized(this) {
            if (running) return null
            hunt = h
        }
        status = "Starting…"
        log.started(todo.mode)
        return try {
            trace.add(
                "---- Phone ${android.os.Build.MODEL} Android ${android.os.Build.VERSION.RELEASE}, TV Remote " +
                    "${runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull()}, RetroArch ${link.version()}: ${link.status()}",
            )
            val end = try {
                h.run()
            } catch (e: Throwable) {
                Log.w("LocalHunt", "Shiny hunt crashed", e)
                HuntEnd.Problem("The hunter hit an error (${e.javaClass.simpleName}). Your game is fine.")
            }
            if (end is HuntEnd.Shiny) link.command("SHOW_MSG SHINY ${end.mon.name.filter { it.code in 32..126 }}! It's yours to catch.")
            log.ended(end, clock())
        } finally {
            status = ""
            hunt = null
            pad.close()
            link.close()
        }
    }
}
