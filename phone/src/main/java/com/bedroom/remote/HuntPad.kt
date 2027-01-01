package com.bedroom.remote

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedroom.launcher.HuntWish
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private val HGood = Color(0xFF5FD38D)
private val HWarn = Color(0xFFFFB36B)
private val HGold = Color(0xFFFFD27A)
internal const val OLD_TV = "For natures and IVs, update Bedroom Home on the TV first (2.6.0 or newer)."

/** The TV's shiny hunter, as the gamepad screen sees it. The full screen with counter, log and set-up is ShinyUi.kt. */
internal class PadHunt(private val ctx: Context, private val tv: TvClient, private val scope: CoroutineScope, private val prefs: SharedPreferences) {
    var state by mutableStateOf<JSONObject?>(null)
        private set
    var ready by mutableStateOf<JSONObject?>(null)
        private set
    var open by mutableStateOf(false)
    var confirm by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set
    var note by mutableStateOf("")
        private set
    private var hidden by mutableStateOf(prefs.getLong("endSeen", 0))

    var kind by mutableIntStateOf(prefs.getInt("kind", 0).coerceIn(0, HuntKind.values().size - 1))
    var ball by mutableIntStateOf(prefs.getInt("ball", 0))
    var timed by mutableStateOf(prefs.getBoolean("timed", true))
    var turbo by mutableStateOf(prefs.getBoolean("turbo", false))

    var wish by mutableStateOf(prefs.wish())

    val what get() = HuntKind.values()[kind]
    val running get() = state?.optBoolean("running") == true

    /** The hunter is pressing the buttons: a thumb on the pad would get in its way. */
    val locked get() = running && state?.optString("mode") != "WATCH"

    /** How the last hunt ended, until it's been seen. */
    val end: JSONObject? get() = state?.optJSONObject("end")
        ?.takeIf { !running && it.optString("kind") != "stopped" && it.optLong("at") > hidden }

    fun seen() {
        hidden = state?.optJSONObject("end")?.optLong("at") ?: return
        prefs.edit().putLong("endSeen", hidden).apply()
        HuntService.clearAlarm(ctx)
    }

    suspend fun refresh() { tv.action("shiny")?.takeIf { it.optBoolean("ok") }?.let { state = it } }

    suspend fun check() {
        val r = tv.action("shinycheck")
        ready = when {
            r == null -> JSONObject().put("state", "error").put("text", "Can't reach the TV")
            !r.has("state") -> JSONObject().put("state", "error").put("text", "Update Bedroom Home on the TV first.")
            else -> r
        }
    }

    fun start() {
        confirm = false
        busy = true
        note = ""
        prefs.edit().putInt("kind", kind).putInt("ball", ball).putBoolean("timed", timed).putBoolean("turbo", turbo).apply()
        prefs.keep(wish)
        val k = what
        val w = if (timed && k.mode == "RESET") wish else HuntWish()
        if (!w.any && state?.has("shinyIn") == false) { note = OLD_TV; busy = false; return }
        scope.launch {
            val r = tv.action(
                "shinystart", *w.params(), "mode" to k.mode, "ball" to (if (k == HuntKind.STARTER) ball else 0).toString(),
                "turbo" to (if (turbo && k != HuntKind.WATCH) "1" else "0"), "timed" to (if (timed && k.mode == "RESET") "1" else "0"),
            )
            if (r?.optBoolean("ok") == true) { HuntService.start(ctx); open = false } else note = r?.optString("error") ?: "Can't reach the TV"
            refresh()
            busy = false
        }
    }

    fun stop() {
        busy = true
        scope.launch { tv.action("shinystop"); delay(800); refresh(); busy = false }
    }
}

@Composable
internal fun rememberPadHunt(tv: TvClient): PadHunt {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val h = remember { PadHunt(ctx.applicationContext, tv, scope, ctx.getSharedPreferences("padhunt", Context.MODE_PRIVATE)) }
    LaunchedEffect(Unit) { while (true) { h.refresh(); delay(if (h.running || h.open) 1_500 else 5_000) } }
    LaunchedEffect(h.open, h.running) {
        while (h.open && !h.running) { h.check(); delay(if (h.ready?.optString("state") == "ready") 10_000 else 3_000) }
    }
    return h
}

/** In the middle of the gamepad: a button to start, the count and Stop while it hunts, and how it ended. */
@Composable
internal fun HuntStrip(h: PadHunt, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
        val s = h.state
        val end = h.end
        when {
            h.running && s != null -> {
                if (counting(s)) HuntCountdown(s, 38.sp)
                else Text("%,d checked".format(s.optInt("count")), color = Ui.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (!counting(s)) Text(s.optString("status"), color = HGood, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (s.optString("note").isNotBlank()) Text(s.optString("note"), color = Ui.Text, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (h.locked) Text("The pad is locked while it hunts", color = Ui.Sub, fontSize = 11.sp, maxLines = 1)
                Pill("Stop hunting", HWarn, !h.busy) { h.stop() }
            }
            end != null -> {
                val shiny = end.optString("kind") == "shiny"
                Text(
                    if (shiny) "✨ ${end.optString("text")}" else end.optString("text"), color = if (shiny) HGold else HWarn,
                    fontSize = if (shiny) 17.sp else 12.sp, lineHeight = if (shiny) 21.sp else 15.sp, fontWeight = if (shiny) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis,
                )
                if (shiny && end.has("quality")) Text(end.optString("quality"), color = Ui.Text, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center, maxLines = 2)
                if (shiny) Text("The pad is yours again. Save in the game when you have it.", color = Ui.Sub, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2)
                Pill("OK", Ui.Accent) { h.seen() }
            }
            else -> Pill("✨ Shiny hunt", HGold) { h.confirm = false; h.open = true }
        }
    }
}

/** Over the whole gamepad: what to hunt, and how. */
@Composable
internal fun HuntPanel(h: PadHunt) {
    if (!h.open || h.running) return
    val quiet = remember { MutableInteractionSource() }
    Box(
        Modifier.fillMaxSize().background(Color(0xCC05070D)).clickable(quiet, null) { h.open = false },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ui.Card).clickable(quiet, null) {}
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            val k = h.what
            val isReady = h.ready?.optString("state") == "ready"
            if (h.confirm) {
                Text("Did you save in the game?", color = Ui.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "The hunt restarts the game, so anything since your last in-game save is lost. Save right in front of it, facing it. A RetroArch save state doesn't count.",
                    color = Ui.Text, fontSize = 13.sp, lineHeight = 18.sp,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                    Pill("Not yet", Ui.Sub) { h.open = false }
                    Pill("Yes, start", HGood, !h.busy) { h.start() }
                }
                return@Column
            }
            SegmentRow(HuntKind.values().map { it.label }, h.kind) { h.kind = it }
            // Scrolls on a small phone; the buttons below always stay in reach.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                if (k == HuntKind.STARTER) SegmentRow(listOf("Left ball", "Middle", "Right ball"), h.ball + 1) { h.ball = it - 1 }
                if (h.timed && k.mode == "RESET") WishPicker(h.wish, k == HuntKind.LEGEND, h.state?.optBoolean("charm") == true) { h.wish = it }
                Text(k.how, color = Ui.Sub, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (k.mode == "RESET") Pill(if (h.timed) "✓ RNG timing" else "RNG timing", if (h.timed) HGood else Ui.Sub) { h.timed = !h.timed }
                if (k != HuntKind.WATCH) Pill(if (h.turbo) "✓ Fast-forward" else "Fast-forward", if (h.turbo) HGood else Ui.Sub) { h.turbo = !h.turbo }
                Spacer(Modifier.weight(1f))
                Pill("Close", Ui.Sub) { h.open = false }
                Pill(if (h.busy) "Starting…" else "Start", HGood, !h.busy && isReady) { if (k.mode == "RESET") h.confirm = true else h.start() }
            }
            Text(
                h.note.ifEmpty { h.ready?.optString("text") ?: "Checking RetroArch…" } +
                    if (h.ready?.optString("state") == "setup") " Do it once in Games → Shiny hunter." else "",
                color = if (h.note.isNotEmpty()) HWarn else if (isReady) HGood else Ui.Sub, fontSize = 12.sp, lineHeight = 16.sp,
            )
        }
    }
}

@Composable
private fun Pill(text: String, color: Color, on: Boolean = true, onClick: () -> Unit) {
    val c = if (on) color else Ui.Sub.copy(alpha = 0.5f)
    Box(
        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(c.copy(alpha = 0.14f)).border(1.dp, c.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .clickable(enabled = on, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = c, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}
