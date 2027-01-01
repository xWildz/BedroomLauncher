package com.bedroom.launcher

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow

/** The shiny hunt's counter and history, kept in [p]. Used by the TV app and, for hunts on the phone, by TV Remote. */
class HuntLog(private val p: SharedPreferences) {

    val count get() = p.getInt("count", 0)

    /** How often the game rolls for shiny per Pokémon. */
    val rolls get() = if (p.getBoolean("charm", false)) 3 else 1

    private fun tally() = runCatching { JSONObject(p.getString("tally", "{}")!!) }.getOrDefault(JSONObject())

    /** What the phone's "Shiny hunter" screen shows. */
    fun json(running: Boolean, mode: HuntMode?, status: String, hunt: ShinyHunt? = null): JSONObject {
        val n = count
        val each = 1 - (1 - MonData.SHINY_ODDS / 65536.0).pow(rolls)
        val tally = tally()
        val top = tally.keys().asSequence().map { it to tally.optInt(it) }.sortedByDescending { it.second }.take(8)
        return JSONObject().put("ok", true)
            .put("running", running)
            .put("mode", mode?.name ?: p.getString("mode", "WATCH"))
            .put("status", status)
            .put("note", hunt?.note ?: "")
            .put("shinyIn", hunt?.countdown() ?: -1) // milliseconds until A is pressed on the shiny frame
            .put("count", n)
            .put("secs", p.getLong("ms", 0) / 1000)
            .put("charm", rolls > 1)
            .put("oneIn", Math.round(1 / each))
            .put("chance", Math.round((1 - (1 - each).pow(n)) * 1000) / 10.0)
            .put("last", p.getString("last", "") ?: "")
            .put("tally", JSONArray().apply { top.forEach { put(JSONObject().put("name", it.first).put("n", it.second)) } })
            .put("end", p.getString("end", null)?.let { JSONObject(it) } ?: JSONObject.NULL)
            .put("found", JSONArray(p.getString("found", "[]")))
    }

    fun started(mode: HuntMode) = p.edit().remove("end").putString("mode", mode.name).apply()

    fun checked(mon: Mon, ms: Long) {
        val tally = tally()
        tally.put(mon.name, tally.optInt(mon.name) + 1)
        p.edit().putInt("count", count + 1).putLong("ms", p.getLong("ms", 0) + ms)
            .putString("last", "${mon.name} Lv. ${mon.level}").putString("tally", tally.toString()).apply()
    }

    /** Notes how it ended: kind (shiny, problem, stopped) and the text for the user. */
    fun ended(end: HuntEnd, ms: Long): JSONObject {
        val e = p.edit().putLong("ms", p.getLong("ms", 0) + ms)
        val out = JSONObject().put("at", System.currentTimeMillis())
        when (end) {
            is HuntEnd.Shiny -> {
                val name = end.mon.name
                out.put("kind", "shiny").put("text", "SHINY $name (Lv. ${end.mon.level})!").put("name", name).put("quality", end.mon.quality)
                val found = JSONArray(p.getString("found", "[]"))
                    .put(JSONObject().put("name", name).put("at", System.currentTimeMillis()).put("count", count).put("quality", end.mon.quality))
                while (found.length() > 50) found.remove(0)
                e.putString("found", found.toString())
            }
            is HuntEnd.Problem -> out.put("kind", "problem").put("text", end.why)
            HuntEnd.Stopped -> out.put("kind", "stopped").put("text", "Stopped.")
        }
        e.putString("end", out.toString()).commit()
        return out
    }

    /** Back to zero for a new hunt. The list of shinies found stays. */
    fun reset() = p.edit().remove("count").remove("ms").remove("tally").remove("last").remove("end").apply()

    fun charm(on: Boolean) = p.edit().putBoolean("charm", on).apply()
}

/** What the shiny hunter did, step by step, kept across hunts so a failed one can be looked into afterwards. */
class HuntTrace(private val file: File) {
    @Synchronized
    fun add(line: String) {
        try {
            file.appendText(SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date()) + "  " + line + "\n")
            if (file.length() > 60_000) file.writeText(file.readText().takeLast(40_000).substringAfter('\n'))
        } catch (e: java.io.IOException) {
            // A full disk mustn't stop a hunt.
        }
    }

    @Synchronized
    fun text(): String = try { file.readText().takeLast(30_000) } catch (e: java.io.IOException) { "" }
}
