import com.bedroom.launcher.*

// Runs the real hunter against a running RetroArch. args: <mode> <ball> <turbo 0/1> <shinies wanted> <max seconds> [address of truth, hex]
fun main(a: Array<String>) {
    val link = RetroLink(); val net = NetPad()
    val truthAt = a[5].toInt(16)
    println("RetroArch ${link.version()}")
    fun truth() = link.read(truthAt, 60)!!.let { b -> (2..14).map { MonData.u32(b, it * 4) } }
    val names = listOf("met", "shinyMet", "moves", "items", "boots", "left", "mid", "right", "x", "y", "lastShiny", "ran", "lost")
    val t0 = System.currentTimeMillis()
    var total = 0
    repeat(a[3].toInt()) {
        val said = HashMap<String, Int>(); var n = 0; var wrong = 0
        val deaf = object : GameButtons { override val name = "deaf"; override fun hold(mask: Int) {} }
        // WITHOUT=RESET or WITHOUT=FRAMEADVANCE: a RetroArch that won't do that, to test what the hunter does instead.
        val mem = if (System.getenv("WITHOUT") == null) link else object : GameMemory by link { override fun command(cmd: String) { if (cmd != System.getenv("WITHOUT")) link.command(cmd) } }
        val h = ShinyHunt(mem, listOf(deaf, net), HuntPlan(HuntMode.valueOf(a[0]), a[1].toInt(), a[2] == "1", timed = System.getenv("TIMED") != null, rolls = System.getenv("TIMED")?.toInt() ?: 1,
            wish = HuntWish.of(System.getenv("NATURE"), System.getenv("IVS"))), { s -> if (said.merge(s, 1, Int::plus) == 1) println("   · $s") }, { m ->
            n++; total++
            val real = link.read(truthAt, 60)!!.let { b -> MonData.u32(b, 48) } == 1
            if (real != m.shiny) { wrong++; println("   !! said ${m.shiny}, truth $real: $m") }
            if (n <= 2 || m.shiny || a[1] != "0") println("   #$n ${m.name} Lv${m.level} No.${m.species} shiny=${m.shiny}")
        }, onLog = { println("   | $it") })
        val killer = Thread { try { Thread.sleep(a[4].toLong() * 1000); h.stop() } catch (_: InterruptedException) {} }.apply { isDaemon = true; start() }
        // The countdown: when it first shows, when it says A is pressed, and when the Pokemon is really there.
        var due = 0L; var first = 0L
        val watch = Thread { try { while (true) { Thread.sleep(100); h.countdown()?.let { ms -> val t = System.currentTimeMillis(); if (first == 0L) { first = t; due = t + ms; println("   countdown starts at ${ms / 1000.0}s") }
            if (ms / 1000 % 20 == 0L && ms % 1000 < 100) println("   countdown ${ms / 1000}s, drift ${(t + ms - due) / 1000.0}s") } ?: run { if (first != 0L) { println("   countdown ended ${(System.currentTimeMillis() - due) / 1000.0}s after the time it first gave"); first = 0 } } } } catch (_: InterruptedException) {} }.apply { isDaemon = true; start() }
        val end = h.run(); killer.interrupt(); watch.interrupt()
        if (h.note.isNotEmpty()) println("   note: ${h.note}")
        if (end is HuntEnd.Shiny) println("   ${end.mon.quality} ${end.mon.name}")
        println("=> $end after $n, wrong answers $wrong, ${(System.currentTimeMillis() - t0) / 1000}s")
        println("   truth " + names.zip(truth()).joinToString(" ") { "${it.first}=${it.second}" })
        if (end !is HuntEnd.Shiny) return
        if (a[0] == "WILD") { // leave the shiny so the next round starts on the grass
            Thread.sleep(6000)
            repeat(40) { for (k in listOf(Gba.B, Gba.B, Gba.RIGHT, Gba.DOWN, Gba.A)) { net.hold(k); Thread.sleep(80); net.hold(0); Thread.sleep(80) }
                if (link.read(truthAt, 60)!!.let { MonData.u32(it, 52) } >= truth()[0]) { Thread.sleep(1500); return@repeat } }
        } else {
            link.command("RESET"); Thread.sleep(300); link.command("RESET"); Thread.sleep(1500)
            val g = GameView(link); g.findMain()
            val map = a[6].toInt(16) or 1
            while (g.moment()?.screen != map) { net.hold(Gba.A); Thread.sleep(60); net.hold(0); Thread.sleep(60) }
        }
    }
    println("done, $total checked")
}
