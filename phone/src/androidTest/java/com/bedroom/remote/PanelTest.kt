package com.bedroom.remote
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
class PanelTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val scr = InstrumentationRegistry.getArguments().getString("scr") ?: "big"
    private fun run(ms: Long) { repeat((ms / 100).toInt()) { rule.mainClock.advanceTimeBy(100); Thread.sleep(40) } }
    private fun shot(n: String) { run(600); InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /data/local/tmp/$scr-$n.png").close(); Thread.sleep(2500) }
    @Test fun tab() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); Thread.sleep(3000)
        var running = false
        TvClient.fake = { a, _ -> when (a) {
            "shiny" -> JSONObject().put("ok", true).put("running", running).put("mode", "RESET").put("count", 7).put("secs", 300).put("oneIn", 8192).put("chance", 0.1).put("status", "Shiny frame found. Pressing A in about 13 min…").put("note", "Best for Torchic: Adamant or Jolly").put("shinyIn", if (running) 754_000 else -1).put("end", JSONObject.NULL)
            "shinycheck" -> JSONObject().put("ok", true).put("state", "ready").put("text", "RetroArch 1.22.2 is ready.")
            else -> null } }
        rule.activity.getSharedPreferences("padhunt", 0).edit().clear().commit()
        rule.mainClock.autoAdvance = false
        val tv = TvClient(rule.activity)
        rule.setContent { ShinyDialog(tv) {} }
        run(1500)
        rule.onNodeWithText("Starter").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); run(300)
        rule.onNodeWithText("Pick…").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); run(800); shot("6pick")
        rule.onNodeWithText("Adamant  (+Atk, −Sp. Atk)").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); run(500)
        rule.onNodeWithText("2+").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); run(300); rule.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.performTouchInput { swipeUp(durationMillis = 300) }; run(500); shot("7tab")
        running = true; run(5000); shot("8count")
    }
}
