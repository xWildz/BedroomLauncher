package com.bedroom.remote

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket

class PadTest {
    companion object {
        @JvmStatic @BeforeClass fun turn() {
            InstrumentationRegistry.getInstrumentation().uiAutomation.setRotation(if (InstrumentationRegistry.getArguments().getString("scr") == "small") android.app.UiAutomation.ROTATION_FREEZE_0 else android.app.UiAutomation.ROTATION_FREEZE_90)
            Thread.sleep(3000)
        }
    }
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val scr = InstrumentationRegistry.getArguments().getString("scr") ?: "big"
    private fun log(s: String) = android.util.Log.i("PANEL", "SHOT $s")
    private fun run(ms: Long) { repeat((ms / 100).toInt()) { rule.mainClock.advanceTimeBy(100); Thread.sleep(40) } }
    private fun shot(n: String) {
        run(600); InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /data/local/tmp/$scr-$n.png").close(); Thread.sleep(2500)
    }
    private val names = listOf("✕ Exit", "⌂ Home", "☰ Menu", "Continue", "RetroArch", "L", "L2", "R", "R2", "X", "Y", "A", "B", "Select", "Start", "Hold to reset", "▲", "▶", "◀", "▼")
    private fun clock() = rule.onAllNodes(SemanticsMatcher("clock") { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.any { Regex("\\d+:\\d\\d").matches(it.text) } == true }).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.first()?.text
    private fun overlaps(extra: List<String>): String {
        val all = names + extra
        val b = all.associateWith { rule.onAllNodesWithText(it)[0].fetchSemanticsNode().boundsInRoot }
        var bad = ""
        for (i in all.indices) for (k in i + 1 until all.size) if (b[all[i]]!!.overlaps(b[all[k]]!!)) bad += " ${all[i]}x${all[k]}"
        return bad
    }

    @Test fun pad() {
        val got = java.util.Collections.synchronizedList(ArrayList<String>())
        val sock = DatagramSocket(8766)
        Thread { runCatching { val b = ByteArray(300); while (true) { val p = DatagramPacket(b, 300); sock.receive(p); got += String(b, 0, p.length).split(" ").let { it[it.size - 3] + ":" + it[it.size - 2] } } } }.start()
        var due = 0L; var running = false; var end: JSONObject? = null; val asked = ArrayList<String>()
        TvClient.fake = { a, p ->
            when (a) {
                "shiny" -> JSONObject().put("ok", true).put("running", running).put("mode", "RESET").put("count", 312).put("status", "Shiny frame found. Pressing A in about 84 s…").put("end", end ?: JSONObject.NULL).put("note", "Best for Torchic: Adamant or Jolly").put("shinyIn", if (running) (due - System.currentTimeMillis()).coerceAtLeast(0) else -1)
                "shinycheck" -> JSONObject().put("ok", true).put("state", "ready").put("text", "RetroArch 1.22.2 is ready.")
                "shinystart" -> { asked += p.toString(); running = true; due = System.currentTimeMillis() + 754_000; JSONObject().put("ok", true) }
                "shinystop" -> { asked += "stop"; running = false; JSONObject().put("ok", true) }
                else -> null
            }
        }
        rule.activity.getSharedPreferences("padhunt", 0).edit().clear().commit()
        val tv = TvClient(rule.activity)
        for ((m, v) in listOf("setHost" to "127.0.0.1", "setKey" to "0123456789abcdef0123456789abcdef")) TvClient::class.java.declaredMethods.first { it.name.startsWith(m) && it.parameterTypes.size == 1 }.apply { isAccessible = true }.invoke(tv, v)
        rule.mainClock.autoAdvance = false
        rule.setContent { GamepadScreen(tv) {} }
        run(1500)
        val o1 = overlaps(listOf("✨ Shiny hunt")); shot("1idle")
        rule.onNodeWithText("✨ Shiny hunt").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); run(1500); rule.onNodeWithText("Best for it").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); run(400); rule.onNodeWithText("1+").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); run(300); shot("2panel")
        rule.onNodeWithText("Right ball").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); rule.onNodeWithText("Fast-forward").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); run(300)
        rule.onAllNodesWithText("Start").let { it[it.fetchSemanticsNodes().size - 1] }.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); run(500); shot("3confirm")
        rule.onNodeWithText("Yes, start").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); run(3000); shot("4running")
        val o2 = overlaps(listOf("until the shiny frame", "Stop hunting")); val c1 = clock(); run(4000); val c2 = clock()
        got.clear()
        rule.onNodeWithText("A").performTouchInput { down(center) }; run(300); rule.onNodeWithText("A").performTouchInput { up() }
        rule.onNodeWithText("▶").performTouchInput { down(center) }; run(300); rule.onNodeWithText("▶").performTouchInput { up() }
        rule.onNodeWithText("Hold to reset").performTouchInput { down(center) }; run(1300); rule.onNodeWithText("Hold to reset").performTouchInput { up() }; run(500)
        val whileLocked = got.toSet()
        running = false
        end = JSONObject().put("kind", "shiny").put("text", "SHINY Torchic (Lv. 5)!").put("quality", "Jolly · 1 perfect IV · 12/31/5/20/8/27").put("at", System.currentTimeMillis())
        run(3000); shot("5shiny")
        val o3 = overlaps(listOf("✨ SHINY Torchic (Lv. 5)!", "OK"))
        got.clear()
        rule.onNodeWithText("A").performTouchInput { down(center) }; run(300); rule.onNodeWithText("A").performTouchInput { up() }; run(300)
        val after = got.toSet()
        rule.onNodeWithText("OK").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); run(500)
        val back = rule.onAllNodesWithText("✨ Shiny hunt").fetchSemanticsNodes().size
        log("$scr clock $c1 -> $c2 overlaps idle[$o1] running[$o2] shiny[$o3] locked=$whileLocked after=$after asked=$asked backToIdle=$back")
        sock.close()
        assertTrue("x", o1.isEmpty() && o2.isEmpty() && o3.isEmpty() && whileLocked.all { it == "0000:8" } && "0001:8" in after && back == 1)
    }
}
