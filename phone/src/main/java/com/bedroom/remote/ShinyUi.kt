package com.bedroom.remote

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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SGood = Color(0xFF5FD38D)
private val SWarn = Color(0xFFFFB36B)
private val SGold = Color(0xFFFFD27A)

private enum class Kind(val label: String, val mode: String, val how: String) {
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
    var kind by remember { mutableStateOf(Kind.LEGEND) }
    var ball by remember { mutableIntStateOf(0) }
    var turbo by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var askSaved by remember { mutableStateOf(false) }
    var checks by remember { mutableIntStateOf(0) }
    val running = j?.optBoolean("running") == true

    LaunchedEffect(Unit) {
        HuntService.clearAlarm(ctx)
        var first = true
        while (true) {
            tv.action("shiny")?.takeIf { it.optBoolean("ok") }?.let {
                j = it
                if (first && it.optBoolean("running")) HuntService.start(ctx) // e.g. the phone was restarted
                first = false
            }
            delay(2000)
        }
    }
    LaunchedEffect(running, checks) {
        if (running) return@LaunchedEffect
        while (true) { // until the game is ready, so "open the game" turns green by itself
            val r = tv.action("shinycheck")
            ready = r ?: JSONObject().put("state", "error").put("text", "Can't reach the TV")
            if (r != null && !r.has("state")) ready = JSONObject().put("state", "error").put("text", "Update Bedroom Home on the TV first (2.4.0 or newer).")
            delay(if (r?.optString("state") == "ready") 15_000 else 4_000)
        }
    }

    fun go() {
        busy = true; note = null
        scope.launch {
            val r = tv.action("shinystart", "mode" to kind.mode, "ball" to (if (kind == Kind.STARTER) ball else 0).toString(), "turbo" to if (turbo && kind.mode == "RESET") "1" else "0")
            if (r?.optBoolean("ok") == true) HuntService.start(ctx) else note = r?.optString("error") ?: "Can't reach the TV"
            tv.action("shiny")?.let { j = it }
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

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Ui.Bg).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Shiny hunter", color = Ui.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("Pokémon Super Emerald", color = Ui.Sub, fontSize = 12.sp)
                }
                TextButton(onClick = onClose) { Text("Close", color = Ui.Accent) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val d = j
                val end = d?.optJSONObject("end")
                if (!running && end != null && end.optString("kind") != "stopped") {
                    val shiny = end.optString("kind") == "shiny"
                    Panel {
                        Text(if (shiny) "✨ ${end.optString("text")}" else "The hunt stopped", color = if (shiny) SGold else SWarn, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (shiny) "It's waiting on the TV. I've let go of the controls. Catch it, then save in the game." else end.optString("text"),
                            color = Ui.Text, fontSize = 14.sp,
                        )
                    }
                }

                // ---- counter
                if (d != null) Panel {
                    Text("%,d checked".format(d.optInt("count")), color = Ui.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                    Text("${span(d.optLong("secs"))} · 1 in %,d each · %.1f%% chance of a shiny by now".format(d.optInt("oneIn"), d.optDouble("chance")), color = Ui.Sub, fontSize = 13.sp)
                    if (running) Text(d.optString("status"), color = SGood, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                    val t = d.optJSONArray("tally")
                    if (t != null && t.length() > 0) Text(
                        (0 until t.length()).joinToString("  ·  ") { i -> t.getJSONObject(i).let { "${it.optString("name")} ${it.optInt("n")}" } },
                        color = Ui.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text("I have the Shiny Charm (Prof. Oak)", color = Ui.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(d.optBoolean("charm"), { on -> scope.launch { tv.action("shinycharm", "on" to if (on) "1" else "0")?.let { j = it } } })
                    }
                    if (!running && d.optInt("count") > 0) TextButton(onClick = { scope.launch { tv.action("shinyreset")?.takeIf { it.optBoolean("ok") }?.let { j = it } } }) {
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

                    // ---- what to hunt
                    Panel {
                        SegmentRow(Kind.values().map { it.label }, kind.ordinal) { kind = Kind.values()[it] }
                        Text(kind.how, color = Ui.Text, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                        if (kind == Kind.STARTER) {
                            Text("Which ball in Birch's bag? For a gift from a person, leave it on Middle.", color = Ui.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                            SegmentRow(listOf("Left", "Middle", "Right"), ball + 1) { ball = it - 1 }
                        }
                        if (kind.mode == "RESET") Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("Fast-forward", color = Ui.Text, fontSize = 14.sp)
                                Text("If the TV can run the game faster than normal", color = Ui.Sub, fontSize = 12.sp)
                            }
                            Switch(turbo, { turbo = it })
                        }
                    }
                    note?.let { Text(it, color = SWarn, fontSize = 13.sp) }
                }

                val found = d?.optJSONArray("found")
                if (found != null && found.length() > 0) Panel {
                    Text("Found", color = Ui.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    val day = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                    for (i in found.length() - 1 downTo 0) found.getJSONObject(i).let {
                        Text("✨ ${it.optString("name")} · after ${it.optInt("count")} · ${day.format(Date(it.optLong("at")))}", color = SGold, fontSize = 13.sp)
                    }
                }
                if (!running && ready?.optString("state") in setOf("ready", "open")) TextButton(onClick = {
                    scope.launch {
                        val r = tv.action("shinysetup", "on" to "0")
                        note = if (r?.optBoolean("ok") == true) "Turned off." else r?.optString("error") ?: "Can't reach the TV"
                        checks++
                    }
                }) { Text("Turn the RetroArch settings off again", color = Ui.Sub, fontSize = 12.sp) }
            }
            Spacer(Modifier.height(8.dp))
            if (running) Big("Stop", !busy, SWarn) { busy = true; scope.launch { tv.action("shinystop"); delay(800); tv.action("shiny")?.let { j = it }; busy = false } }
            else Big(if (busy) "Starting…" else "Start hunting", !busy && ready?.optString("state") == "ready") { if (kind.mode == "RESET") askSaved = true else go() }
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
