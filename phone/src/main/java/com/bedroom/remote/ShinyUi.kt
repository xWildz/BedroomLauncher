package com.bedroom.remote

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedroom.launcher.HuntWish
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SGood = Color(0xFF5FD38D)
private val SWarn = Color(0xFFFFB36B)
private val SGold = Color(0xFFFFD27A)

internal enum class HuntKind(val label: String, val mode: String, val how: String) {
    STARTER("Starter", "RESET", "Save in the game right in front of the bag or the person giving it, facing it. It restarts the game and takes the Pokémon again until it's shiny."),
    LEGEND("Legendary", "RESET", "Save in the game right in front of it, facing it. It restarts the game and meets it again until it's shiny."),
    WILD("Wild", "WILD", "Stand in the middle of grass, away from trainers, with Infinite Repel off and a healthy, fast Pokémon in front. It walks back and forth and runs from everything that isn't shiny."),
    WATCH("I play", "WATCH", "You play; it checks every Pokémon you meet or receive and sounds the alarm at a shiny. Good for DexNav chains."),
}

private fun span(secs: Long): String = when {
    secs < 60 -> "$secs s"
    secs < 3600 -> "${secs / 60} min"
    else -> "${secs / 3600} h ${secs % 3600 / 60} min"
}

/** Shiny hunting in Pokémon Super Emerald on the TV (see the TV app's ShinyHunter). */
@Composable
fun ShinyDialog(tv: TvClient, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var j by remember { mutableStateOf<JSONObject?>(null) }
    var ready by remember { mutableStateOf<JSONObject?>(null) }
    var kind by remember { mutableStateOf(HuntKind.LEGEND) }
    var ball by remember { mutableIntStateOf(0) }
    var turbo by remember { mutableStateOf(false) }
    var timed by remember { mutableStateOf(true) }
    val picks = remember { ctx.getSharedPreferences("padhunt", android.content.Context.MODE_PRIVATE) }
    var wish by remember { mutableStateOf(picks.wish()) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var askSaved by remember { mutableStateOf(false) }
    var logText by remember { mutableStateOf<String?>(null) }
    var checks by remember { mutableIntStateOf(0) }
    val saved = remember { ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE) }
    var local by remember { mutableStateOf(LocalHunt.running || saved.getBoolean("shinyHere", false)) }
    val running = j?.optBoolean("running") == true

    /** The TV's hunter or this phone's, whichever is picked at the top. */
    suspend fun ask(name: String, vararg params: Pair<String, String>): JSONObject? =
        if (local) LocalHunt.action(ctx, name, params.toMap()) else tv.action(name, *params)

    LaunchedEffect(local) {
        HuntService.clearAlarm(ctx)
        var first = !local
        while (true) {
            ask("shiny")?.takeIf { it.optBoolean("ok") }?.let {
                j = it
                if (first && it.optBoolean("running")) HuntService.start(ctx) // e.g. the phone was restarted
                first = false
            }
            delay(2000)
        }
    }
    LaunchedEffect(running, checks, local) {
        if (running) return@LaunchedEffect
        while (true) { // until the game is ready, so "open the game" turns green by itself
            val r = ask("shinycheck")
            ready = r ?: JSONObject().put("state", "error").put("text", "Can't reach the TV")
            if (r != null && !r.has("state")) ready = JSONObject().put("state", "error").put("text", "Update Bedroom Home on the TV first (2.4.0 or newer).")
            delay(if (r?.optString("state") == "ready") 15_000 else 4_000)
        }
    }

    fun go() {
        busy = true; note = null
        val w = if (timed && kind.mode == "RESET") wish else HuntWish()
        if (!w.any && j?.has("shinyIn") == false) { note = OLD_TV; busy = false; return }
        scope.launch {
            val r = ask("shinystart", *w.params(), "mode" to kind.mode, "ball" to (if (kind == HuntKind.STARTER) ball else 0).toString(), "turbo" to (if (turbo && kind != HuntKind.WATCH) "1" else "0"), "timed" to if (timed && kind.mode == "RESET") "1" else "0")
            if (r?.optBoolean("ok") == true) HuntService.start(ctx, local) else note = r?.optString("error") ?: "Can't reach the TV"
            ask("shiny")?.let { j = it }
            busy = false
        }
    }

    if (askSaved) AlertDialog(
        onDismissRequest = { askSaved = false },
        title = { Text("Did you save in the game?") },
        text = { Text("The hunt restarts the game over and over, so anything since your last in-game save is lost. Save right in front of it, facing it (Start menu, SAVE). A RetroArch save state doesn't count.") },
        confirmButton = { TextButton(onClick = { askSaved = false; go() }) { Text("Yes, start") } },
        dismissButton = { TextButton(onClick = { askSaved = false }) { Text("Not yet") } },
    )

    logText?.let { text ->
        AlertDialog(
            onDismissRequest = { logText = null },
            title = { Text(if (local) "Hunt log: this phone" else "Hunt log: TV") },
            text = {
                // Newest at the bottom, so start there.
                val scroll = rememberScrollState(Int.MAX_VALUE)
                Text(text, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.heightIn(max = 420.dp).verticalScroll(scroll))
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share the hunt log"))
                    }
                }) { Text("Share") }
            },
            dismissButton = { TextButton(onClick = { logText = null }) { Text("Close") } },
        )
    }

    FullScreenPanel(onClose) {
        Column(Modifier.fillMaxSize().background(Ui.Bg).panelPadding().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Shiny hunter", color = Ui.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("Pokémon Super Emerald", color = Ui.Sub, fontSize = 12.sp)
                }
                TextButton(onClick = onClose) { Text("Close", color = Ui.Accent) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!running) SegmentRow(listOf("On the TV", "On this phone"), if (local) 1 else 0) {
                    if (local != (it == 1)) { local = it == 1; j = null; ready = null; note = null; saved.edit().putBoolean("shinyHere", local).apply() }
                }
                val d = j
                val end = d?.optJSONObject("end")
                if (!running && end != null && end.optString("kind") != "stopped") {
                    val shiny = end.optString("kind") == "shiny"
                    Panel {
                        Text(if (shiny) "✨ ${end.optString("text")}" else "The hunt stopped", color = if (shiny) SGold else SWarn, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        if (shiny && end.has("quality")) Text("${end.optString("quality")}\n(HP/Atk/Def/Sp. Atk/Sp. Def/Speed)", color = Ui.Text, fontSize = 14.sp)
                        Text(
                            if (shiny) "It's waiting ${if (local) "in RetroArch" else "on the TV"}. I've let go of the controls. Catch it, then save in the game." else end.optString("text"),
                            color = Ui.Text, fontSize = 14.sp,
                        )
                    }
                }

                // ---- counter
                if (d != null) Panel {
                    Text("%,d checked".format(d.optInt("count")), color = Ui.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                    Text("${span(d.optLong("secs"))} · 1 in %,d each · %.1f%% chance of a shiny by now".format(d.optInt("oneIn"), d.optDouble("chance")), color = Ui.Sub, fontSize = 13.sp)
                    if (counting(d)) HuntCountdown(d, 52.sp, Modifier.fillMaxWidth().padding(vertical = 10.dp))
                    if (running && d.optString("note").isNotBlank()) Text(d.optString("note"), color = Ui.Text, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    if (running) Text(d.optString("status"), color = SGood, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                    if (running && local) Text("Go back to RetroArch now. The hunt only runs while the game is on screen, and waits when you leave it. Stop is also in the notification.", color = SGold, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                    val t = d.optJSONArray("tally")
                    if (t != null && t.length() > 0) Text(
                        (0 until t.length()).joinToString("  ·  ") { i -> t.getJSONObject(i).let { "${it.optString("name")} ${it.optInt("n")}" } },
                        color = Ui.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text("I have the Shiny Charm (Prof. Oak)", color = Ui.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(d.optBoolean("charm"), { on -> scope.launch { ask("shinycharm", "on" to if (on) "1" else "0")?.let { j = it } } })
                    }
                    if (!running && d.optInt("count") > 0) TextButton(onClick = { scope.launch { ask("shinyreset")?.takeIf { it.optBoolean("ok") }?.let { j = it } } }) {
                        Text("Start counting from 0", color = Ui.Accent)
                    }
                }

                if (!running) {
                    // ---- is the TV ready
                    val state = ready?.optString("state")
                    Panel {
                        Text(ready?.optString("text") ?: "Checking RetroArch…", color = if (state == "ready") SGood else Ui.Text, fontSize = 14.sp)
                        if (state == "setup") {
                            Text(
                                "Turns on two RetroArch settings: network commands (to read the game) and the network gamepad (to press buttons). While RetroArch is open, other devices on your Wi-Fi could use them too.",
                                color = Ui.Sub, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp),
                            )
                            Big("Set it up", !busy) {
                                busy = true; note = null
                                scope.launch {
                                    val r = tv.action("shinysetup", "on" to "1")
                                    note = if (r?.optBoolean("ok") == true) null else r?.optString("error") ?: "Can't reach the TV"
                                    busy = false; checks++
                                }
                            }
                        }
                    }

                    if (local) Panel {
                        Text("One-time set-up in RetroArch", color = Ui.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "1. Settings → User Interface → Show Advanced Settings: on\n" +
                                "2. Settings → Network → Network Commands: on\n" +
                                "3. Same page → Network RetroPad: on\n" +
                                "4. Same page → User 1 Network RetroPad: on\n" +
                                "5. Main Menu → Quit, then open RetroArch again",
                            color = Ui.Text, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp),
                        )
                        Text("Use the mGBA core. While RetroArch is open, other devices on the same Wi-Fi could use these settings too, so switch them off on public Wi-Fi.", color = Ui.Sub, fontSize = 12.sp)
                    }

                    // ---- what to hunt
                    Panel {
                        SegmentRow(HuntKind.values().map { it.label }, kind.ordinal) { kind = HuntKind.values()[it] }
                        Text(kind.how, color = Ui.Text, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                        if (kind == HuntKind.STARTER) {
                            Text("Which ball in Birch's bag? For a gift from a person, leave it on Middle.", color = Ui.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                            SegmentRow(listOf("Left", "Middle", "Right"), ball + 1) { ball = it - 1 }
                        }
                        if (kind.mode == "RESET") Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("RNG timing", color = Ui.Text, fontSize = 14.sp)
                                Text(
                                    "Looks ahead in the game's random numbers and presses A on a frame that gives a shiny. Minutes instead of days." +
                                        if (kind == HuntKind.LEGEND) " Don't have a Pokémon with Synchronize or Cute Charm in front." else "",
                                    color = Ui.Sub, fontSize = 12.sp,
                                )
                            }
                            Switch(timed, { timed = it })
                        }
                        if (timed && kind.mode == "RESET") Box(Modifier.padding(top = 10.dp)) {
                            WishPicker(wish, kind == HuntKind.LEGEND, d?.optBoolean("charm") == true) { wish = it; picks.keep(it) }
                        }
                        if (kind != HuntKind.WATCH) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("Fast-forward", color = Ui.Text, fontSize = 14.sp)
                                Text(if (local) "Hunts faster, uses more battery" else "If the TV can run the game faster than normal", color = Ui.Sub, fontSize = 12.sp)
                            }
                            Switch(turbo, { turbo = it })
                        }
                    }
                }

                val found = d?.optJSONArray("found")
                if (found != null && found.length() > 0) Panel {
                    Text("Found", color = Ui.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    val day = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                    for (i in found.length() - 1 downTo 0) found.getJSONObject(i).let {
                        Text("✨ ${it.optString("name")} · after ${it.optInt("count")} · ${day.format(Date(it.optLong("at")))}", color = SGold, fontSize = 13.sp)
                        if (it.has("quality")) Text(it.optString("quality"), color = Ui.Sub, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
                    }
                }
                if (!local && !running && ready?.optString("state") in setOf("ready", "open")) TextButton(onClick = {
                    scope.launch {
                        val r = tv.action("shinysetup", "on" to "0")
                        note = if (r?.optBoolean("ok") == true) "Turned off." else r?.optString("error") ?: "Can't reach the TV"
                        checks++
                    }
                }) { Text("Turn the RetroArch settings off again", color = Ui.Sub, fontSize = 12.sp) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(note.orEmpty(), color = SWarn, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    scope.launch {
                        val r = ask("shinylog")
                        logText = when {
                            r == null -> "Can't reach the TV."
                            !r.has("text") -> "Update Bedroom Home on the TV first (2.4.3 or newer)."
                            else -> r.optString("text").ifBlank { "Nothing yet. It fills up once you start a hunt." }
                        }
                    }
                }) { Text("Hunt log", color = Ui.Accent, fontSize = 13.sp) }
            }
            if (running) Big("Stop", !busy, SWarn) { busy = true; scope.launch { ask("shinystop"); delay(800); ask("shiny")?.let { j = it }; busy = false } }
            else Big(if (busy) "Starting…" else "Start hunting", !busy) {
                // Always tappable, so it can say what's missing instead of just being gray.
                if (ready?.optString("state") != "ready") note = "Not yet: " + (ready?.optString("text") ?: "still checking RetroArch, try again in a moment.")
                else if (kind.mode == "RESET") askSaved = true else go()
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ui.Card).padding(14.dp), content = content)

@Composable
private fun Big(text: String, on: Boolean, color: Color = SGood, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(if (on) color else Ui.Card2).clickable(enabled = on, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Text(text, color = if (on) Ui.Bg else Ui.Sub, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
