package com.bedroom.remote

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedroom.launcher.HuntOdds
import com.bedroom.launcher.HuntWish
import com.bedroom.launcher.Natures
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlin.math.abs

/** The wish, remembered for next time and shared by the Shiny hunter screen and the gamepad. */
fun SharedPreferences.wish() = HuntWish(getInt("nature", HuntWish.ANY), getInt("ivs", 0))
fun SharedPreferences.keep(w: HuntWish) = edit().putInt("nature", w.nature).putInt("ivs", w.perfect).apply()

/** What goes along with "shinystart". */
fun HuntWish.params() = arrayOf("nature" to nature.toString(), "ivs" to perfect.toString())

/** Nature and perfect IVs, and about how long that takes. Only for hunts with RNG timing. */
@Composable
fun WishPicker(wish: HuntWish, legend: Boolean, charm: Boolean, onWish: (HuntWish) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    // Legendaries come with 3 perfect IVs, so 1 to 3 aren't a choice there.
    val amounts = if (legend) listOf(0, 4, 5, 6) else listOf(0, 1, 2, 3, 4, 5, 6)
    val w = if (legend && wish.perfect in 1..3) wish.copy(perfect = 0) else wish
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Nature", color = Ui.Text, fontSize = 13.sp, modifier = Modifier.width(74.dp))
            Box(Modifier.weight(1f)) {
                SegmentRow(
                    listOf("Any", "Best for it", if (w.nature >= 0) Natures.names[w.nature] else "Pick…"),
                    when (w.nature) { HuntWish.ANY -> 0; HuntWish.BEST -> 1; else -> 2 },
                ) { if (it == 2) menu = true else onWish(w.copy(nature = if (it == 0) HuntWish.ANY else HuntWish.BEST)) }
                DropdownMenu(menu, { menu = false }, Modifier.heightIn(max = 300.dp), containerColor = Ui.Card2) {
                    Natures.names.indices.sortedBy { Natures.names[it] }.forEach { n ->
                        DropdownMenuItem(
                            text = { Text("${Natures.names[n]}  (${Natures.effect(n)})", color = Ui.Text, fontSize = 14.sp) },
                            onClick = { menu = false; onWish(w.copy(nature = n)) },
                        )
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Perfect IVs", color = Ui.Text, fontSize = 13.sp, lineHeight = 15.sp, modifier = Modifier.width(74.dp))
            SegmentRow(amounts.map { if (it == 0) "Any" else if (it == 6) "All 6" else "$it+" }, amounts.indexOf(w.perfect), Modifier.weight(1f)) { onWish(w.copy(perfect = amounts[it])) }
        }
        val secs = HuntOdds.estimate(w, legend, charm)
        Text(
            "Shiny${if (w.nature == HuntWish.ANY) "" else if (w.nature == HuntWish.BEST) " + its best nature" else " + ${Natures.names[w.nature]}"}" +
                "${if (w.perfect == 0) "" else " + ${if (w.perfect == 6) "all 6" else "${w.perfect} or more"} perfect IVs"}: usually about ${howLong(secs)}" +
                (if (secs > 6 * 3600) " at normal speed. Ask for less if that's too long." else " at normal speed.") +
                if (legend) " Legendaries already have 3 perfect IVs." else "",
            color = if (secs > 6 * 3600) Color(0xFFFFB36B) else Ui.Sub, fontSize = 12.sp, lineHeight = 16.sp,
        )
    }
}

private fun howLong(s: Double): String = when {
    s < 90 -> "a minute"
    s < 5_400 -> "${(s / 60 + 0.5).toInt()} minutes"
    s < 48 * 3_600 -> "${(s / 3_600 + 0.5).toInt()} hours"
    else -> "${(s / 86_400 + 0.5).toInt()} days"
}

/** Whether [j] (the answer to "shiny") is counting down to the shiny frame. */
fun counting(j: JSONObject?) = j != null && j.optBoolean("running") && j.optLong("shinyIn", -1) >= 0

/** Counts down to the press on the shiny frame. It ticks by itself between two answers from the hunter. */
@Composable
fun HuntCountdown(j: JSONObject, size: TextUnit, modifier: Modifier = Modifier) {
    var due by remember { mutableLongStateOf(0L) }
    var left by remember { mutableLongStateOf(j.optLong("shinyIn").coerceAtLeast(0)) }
    LaunchedEffect(j) {
        val said = SystemClock.elapsedRealtime() + j.optLong("shinyIn").coerceAtLeast(0)
        if (abs(said - due) > 900) due = said // smaller differences are just the network
    }
    LaunchedEffect(Unit) { while (true) { if (due != 0L) left = (due - SystemClock.elapsedRealtime()).coerceAtLeast(0); delay(100) } }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(clock(left), color = Color(0xFFFFD27A), fontSize = size, lineHeight = size, fontWeight = FontWeight.Bold, maxLines = 1)
        Text("until the shiny frame", color = Ui.Sub, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
    }
}

private fun clock(ms: Long): String {
    val s = (ms + 999) / 1000
    return when {
        s == 0L -> "Now!"
        s >= 3600 -> "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
        else -> "%d:%02d".format(s / 60, s % 60)
    }
}
