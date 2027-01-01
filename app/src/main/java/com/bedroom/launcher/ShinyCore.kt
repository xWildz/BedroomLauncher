package com.bedroom.launcher

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.random.Random

/*
 * Shiny hunting for Pokémon Super Emerald (and other hacks built on pokeemerald-expansion) in RetroArch.
 *
 * Nothing in this file needs Android, so tools/shiny-test runs it against a real RetroArch on a PC.
 *
 * It reads the game's memory through RetroArch's network commands and never writes to it, so it can't make a
 * Pokémon shiny or damage a save. Addresses move with every release of the hack, so none are written down here:
 * the game is recognised by what its data looks like (see [GameView]).
 */

/** The Game Boy Advance's buttons, as the game itself stores them. */
object Gba {
    const val A = 0x001
    const val B = 0x002
    const val SELECT = 0x004
    const val START = 0x008
    const val RIGHT = 0x010
    const val LEFT = 0x020
    const val UP = 0x040
    const val DOWN = 0x080

    const val IWRAM = 0x03000000
    const val IWRAM_SIZE = 0x8000
    const val EWRAM = 0x02000000
    const val EWRAM_SIZE = 0x40000
}

interface GameMemory {
    /** [n] bytes at [addr], or null (the emulator is closed, paused in its menu, or can't show its memory). */
    fun read(addr: Int, n: Int): ByteArray?

    /** A RetroArch command that has no answer (RESET, FAST_FORWARD...). */
    fun command(cmd: String)

    /** Why [read] gives nothing: a [Silence], or null if it does work. */
    fun silence(): Silence?
}

/** What can be wrong between the hunter and the game, each with what the user can do about it. */
enum class Silence(val text: String) {
    NO_ANSWER("RetroArch isn't answering"),
    NO_GAME("RetroArch is open, but no game is running"),
    WRONG_CORE("The game isn't running on the mGBA core"),
}

interface GameButtons {
    val name: String

    /** Hold exactly these [Gba] buttons (0 = let go of everything). */
    fun hold(mask: Int)
}

// ---------------------------------------------------------------- RetroArch over the network (this TV only)

/** RetroArch's "network commands" on this device. */
class RetroLink(commandPort: Int = 55355) : GameMemory, AutoCloseable {
    private val sock = DatagramSocket().apply { connect(InetAddress.getByName("127.0.0.1"), commandPort) }
    private val buf = ByteArray(65_000)

    /** Why the last read failed, in RetroArch's words ("no memory map defined"...), or null if it didn't answer. */
    @Volatile var refusal: String? = null
        private set

    private fun send(s: String) {
        val b = s.toByteArray(Charsets.US_ASCII)
        // A closed RetroArch makes Android report "connection refused" on the next send: not worth failing for.
        runCatching { sock.send(DatagramPacket(b, b.size)) }
    }

    private fun receive(ms: Int): String? = try {
        sock.soTimeout = ms.coerceAtLeast(1)
        val p = DatagramPacket(buf, buf.size)
        sock.receive(p)
        String(buf, 0, p.length, Charsets.US_ASCII).trim()
    } catch (e: SocketTimeoutException) {
        null
    } catch (e: java.io.IOException) {
        Thread.sleep(ms.coerceAtMost(50).toLong())
        null
    }

    @Synchronized
    override fun command(cmd: String) = send(cmd)

    /** RetroArch's version, or null when its network commands are off (or it isn't running). */
    @Synchronized
    fun version(): String? {
        repeat(3) {
            send("VERSION")
            val until = System.nanoTime() + 400_000_000L
            while (System.nanoTime() < until) {
                val r = receive(((until - System.nanoTime()) / 1_000_000).toInt()) ?: break
                if (r.firstOrNull()?.isDigit() == true) return r
            }
        }
        return null
    }

    /** RetroArch's own words on what it's doing ("PLAYING <core>,<game>,..." or "CONTENTLESS"). Null if it didn't answer. */
    @Synchronized
    fun status(): String? {
        repeat(3) {
            send("GET_STATUS")
            val until = System.nanoTime() + 400_000_000L
            while (System.nanoTime() < until) {
                val r = receive(((until - System.nanoTime()) / 1_000_000).toInt()) ?: break
                if (r.startsWith("GET_STATUS ")) return r.removePrefix("GET_STATUS ").trim()
            }
        }
        return null
    }

    /** False when RetroArch is open without a game. Then it also says it has "no memory map". Null if it didn't answer. */
    fun gameOpen(): Boolean? = status()?.let { "CONTENTLESS" !in it }

    override fun silence(): Silence? = when {
        read(Gba.EWRAM, 4) != null -> null
        version() == null -> Silence.NO_ANSWER
        gameOpen() != true -> Silence.NO_GAME
        else -> Silence.WRONG_CORE
    }

    @Synchronized
    override fun read(addr: Int, n: Int): ByteArray? {
        val out = ByteArray(n)
        var at = 0
        while (at < n) {
            val len = minOf(CHUNK, n - at)
            val part = readChunk(addr + at, len) ?: return null
            part.copyInto(out, at)
            at += len
        }
        return out
    }

    private fun readChunk(addr: Int, n: Int): ByteArray? {
        val head = "READ_CORE_MEMORY ${Integer.toHexString(addr)} "
        repeat(4) {
            send("$head$n")
            val until = System.nanoTime() + 350_000_000L
            while (System.nanoTime() < until) {
                val r = receive(((until - System.nanoTime()) / 1_000_000).toInt()) ?: break
                if (!r.startsWith(head)) continue // a late answer to something older
                val body = r.substring(head.length)
                if (body.startsWith("-1")) {
                    refusal = body.removePrefix("-1").trim().ifEmpty { "unknown" }
                    return null
                }
                val bytes = parseHex(body, n) ?: continue // another size: an older question about the same place
                refusal = null
                return bytes
            }
        }
        refusal = null
        return null
    }

    override fun close() = sock.close()

    companion object {
        private const val CHUNK = 4096

        fun parseHex(s: String, n: Int): ByteArray? {
            if (s.length != n * 3 - 1) return null
            val out = ByteArray(n)
            for (i in 0 until n) {
                val h = Character.digit(s[i * 3], 16)
                val l = Character.digit(s[i * 3 + 1], 16)
                if (h < 0 || l < 0) return null
                out[i] = (h * 16 + l).toByte()
            }
            return out
        }
    }
}

/**
 * RetroArch's own "network gamepad", player 1. It works whatever controller is connected, and it only reaches
 * RetroArch, so it can never press anything in the TV's menus or another app.
 */
class NetPad(private val padPort: Int = 55400) : GameButtons, AutoCloseable {
    override val name = "network gamepad"
    private val sock = DatagramSocket()
    private val to = InetAddress.getByName("127.0.0.1")
    private var held = 0

    @Synchronized
    override fun hold(mask: Int) {
        for ((bit, id) in IDS) {
            val now = mask and bit != 0
            if (now == (held and bit != 0)) continue
            // struct remote_message { int port, device, index, id; uint16_t state; }, padded to 20 bytes.
            val m = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0).putInt(1).putInt(0).putInt(id).putShort(if (now) 1 else 0).array()
            runCatching { sock.send(DatagramPacket(m, m.size, to, padPort)) }
        }
        held = mask
    }

    override fun close() = sock.close()

    private companion object {
        /** GBA button -> RetroArch's RetroPad number. */
        val IDS = mapOf(
            Gba.B to 0, Gba.SELECT to 2, Gba.START to 3, Gba.UP to 4, Gba.DOWN to 5,
            Gba.LEFT to 6, Gba.RIGHT to 7, Gba.A to 8,
        )
    }
}

// ---------------------------------------------------------------- what's in the game's memory

data class Mon(
    val pid: Int, val otId: Int, val shiny: Boolean, val species: Int, val name: String,
    val level: Int, val hp: Int, val maxHp: Int, val egg: Boolean,
)

object MonData {
    const val SIZE = 100

    /**
     * The Pokémon stored at [o], or null if there isn't one. Each one carries a checksum of its own (encrypted)
     * data, which is how real ones are told apart from anything else in memory.
     */
    fun parse(b: ByteArray, o: Int = 0): Mon? {
        if (o < 0 || o + SIZE > b.size) return null
        val flags = b[o + 19].toInt()
        if (flags and 2 == 0 || flags and 1 != 0) return null // not a Pokémon / a broken one ("Bad Egg")
        val pid = u32(b, o)
        val ot = u32(b, o + 4)
        val key = pid xor ot
        var sum = 0
        val w = IntArray(12)
        for (i in 0 until 12) {
            w[i] = u32(b, o + 32 + i * 4) xor key
            sum += w[i] + (w[i] ushr 16)
        }
        if (sum and 0xFFFF != u16(b, o + 28)) return null
        val level = b[o + 84].toInt() and 0xFF
        val hp = u16(b, o + 86)
        val maxHp = u16(b, o + 88)
        if (level !in 1..100 || maxHp !in 1..2000 || hp > maxHp) return null // in a PC box, not in a party
        // The four data blocks are shuffled by the personality number; the species is in the first one.
        val s = GROWTH_AT[Integer.remainderUnsigned(pid, 24)] * 3
        val species = w[s] and 0x7FF
        if (species == 0) return null
        val name = StringBuilder()
        val raw = ByteArray(12)
        b.copyInto(raw, 0, o + 8, o + 18)
        raw[10] = (w[s + 1] ushr 21).toByte()
        raw[11] = (w[s + 2] ushr 22).toByte()
        for (c in raw) name.append(letter(c.toInt() and 0xFF) ?: break)
        return Mon(
            pid, ot, isShiny(pid, ot, b[o + 31].toInt() and 0x40 != 0), species,
            name.toString().trim().ifEmpty { "No. $species" }, level, hp, maxHp, flags and 4 != 0,
        )
    }

    /** The game's own rule, including the "modifier" bit it sets when the Shiny Charm's extra rolls hit. */
    fun isShiny(pid: Int, otId: Int, modifier: Boolean): Boolean {
        val v = (otId ushr 16) xor (otId and 0xFFFF) xor (pid ushr 16) xor (pid and 0xFFFF)
        return (v < SHINY_ODDS) != modifier
    }

    const val SHINY_ODDS = 8 // out of 65536 = 1 in 8192

    private val GROWTH_AT = intArrayOf(0, 0, 0, 0, 0, 0, 1, 1, 2, 3, 2, 3, 1, 1, 2, 3, 2, 3, 1, 1, 2, 3, 2, 3)

    private fun letter(c: Int): Char? = when (c) {
        0xFF -> null
        0x00 -> ' '
        in 0xA1..0xAA -> '0' + (c - 0xA1)
        in 0xBB..0xD4 -> 'A' + (c - 0xBB)
        in 0xD5..0xEE -> 'a' + (c - 0xD5)
        0x1B -> 'é'
        0xAB -> '!'
        0xAC -> '?'
        0xAD -> '.'
        0xAE -> '-'
        0xB4 -> '\''
        0xB5 -> '♂'
        0xB6 -> '♀'
        0xF0 -> ':'
        else -> '?'
    }

    fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    fun u32(b: ByteArray, o: Int) = u16(b, o) or (u16(b, o + 2) shl 16)
}

/**
 * The game's random number generator (SFC32, src/random.c). It moves on once per frame, and once for every number the game
 * uses. [ctr] goes up by one each time, so it also tells how far along it is.
 */
class GameRandom(private var a: Int, private var b: Int, private var c: Int, ctr: Int) {
    var ctr = ctr
        private set

    fun next(): Int {
        val out = a + b + ctr
        ctr++
        a = b xor (b ushr 9)
        b = c * 9
        c = out + Integer.rotateLeft(c, 21)
        return out
    }

    fun copy() = GameRandom(a, b, c, ctr)
    fun same(o: GameRandom) = a == o.a && b == o.b && c == o.c && ctr == o.ctr

    companion object {
        fun at(m: ByteArray, o: Int) = GameRandom(MonData.u32(m, o), MonData.u32(m, o + 4), MonData.u32(m, o + 8), MonData.u32(m, o + 12))
    }
}

data class Spot(val x: Int, val y: Int, val map: Int)

/**
 * [screen] says which screen the game is on (it's the address of that screen's code). [walking]: the map's own
 * button handling is running, so this is the map and not a menu, the title screen or a battle.
 */
data class Moment(val screen: Int, val frames: Int, val keys: Int, val walking: Boolean)

/** Finds and reads the interesting parts of the running game. */
class GameView(private val mem: GameMemory) {
    private var main = 0

    /** For the log: what the last [findMain] saw. */
    var found = ""
        private set

    /** Nothing in memory changed during the last [findMain]: RetroArch is paused or its menu is open. */
    var standing = false
        private set

    fun describe() = "party ${if (knowsParty) "known" else "not known yet"} at ${parties.joinToString { Integer.toHexString(it) }.ifEmpty { "-" }}, " +
        "position ${if (savePointers.isEmpty()) "unknown" else "known"}"
    private var parties = listOf<Int>() // where the player's party may be
    private var savePointers = listOf<Int>()

    /** True once it's certain which one is the party: it matches the save, met an opponent, or just got its first Pokémon. */
    var knowsParty = false
        private set

    /**
     * The game's main control block: two pointers to the code of the current screen, then five more that are
     * empty or also pointers, and a counter that goes up once per frame.
     */
    fun findMain(): Boolean {
        val a = mem.read(Gba.IWRAM, Gba.IWRAM_SIZE) ?: return false
        Thread.sleep(150)
        val b = mem.read(Gba.IWRAM, Gba.IWRAM_SIZE) ?: return false
        val hits = (0..Gba.IWRAM_SIZE - 0x43C step 4).filter { o ->
            val cb1 = MonData.u32(b, o)
            (cb1 == 0 || code(cb1)) && code(MonData.u32(b, o + 4)) &&
                (2..6).all { MonData.u32(b, o + it * 4).let { p -> p == 0 || code(p) || p ushr 24 == 3 } } &&
                MonData.u32(b, o + 12).let { code(it) || it ushr 24 == 3 } &&
                (MonData.u32(b, o + 0x24) - MonData.u32(a, o + 0x24)) in 1..600 &&
                MonData.u16(b, o + 0x28) and 0xFC00 == 0 && MonData.u16(b, o + 0x2C) and 0xFC00 == 0
        }
        // One word earlier can look right too (the counter before this one also counts frames): the later one is real.
        val real = hits.filter { it + 4 !in hits }
        main = if (real.size == 1) Gba.IWRAM + real[0] else 0
        found = "${hits.size} match(es)" + (if (main != 0) ", using ${Integer.toHexString(main)}" else "") +
            if (a.contentEquals(b)) ", the game stands still" else ""
        standing = a.contentEquals(b)
        return main != 0
    }

    private fun code(p: Int) = p and 0xFE000001.toInt() == 0x08000001

    fun moment(): Moment? {
        if (main == 0) return null
        val b = mem.read(main, 0x2A) ?: return null
        return Moment(MonData.u32(b, 4), MonData.u32(b, 0x24), MonData.u16(b, 0x28), MonData.u32(b, 0) != 0)
    }

    private var random = 0

    /** Finds the random number generator: the only 16 bytes that turn into their later selves by running it. */
    fun findRandom(): Boolean {
        if (random != 0) return true
        val a = mem.read(Gba.IWRAM, Gba.IWRAM_SIZE) ?: return false
        Thread.sleep(120)
        val b = mem.read(Gba.IWRAM, Gba.IWRAM_SIZE) ?: return false
        for (o in 0..Gba.IWRAM_SIZE - 16 step 4) {
            val steps = MonData.u32(b, o + 12) - MonData.u32(a, o + 12)
            if (steps !in 1..2000) continue
            val x = GameRandom.at(a, o)
            repeat(steps) { x.next() }
            if (x.same(GameRandom.at(b, o))) { random = Gba.IWRAM + o; return true }
        }
        return false
    }

    fun random(): GameRandom? = if (random == 0) null else mem.read(random, 16)?.let { GameRandom.at(it, 0) }

    fun inBattle(): Boolean = main != 0 && (mem.read(main + 0x439, 1)?.get(0)?.toInt() ?: 0) and 2 != 0

    /** Every group of Pokémon in the game's work memory (offset -> first one), and which of those are in the save block. */
    private fun scan(): Triple<ByteArray, Map<Int, Mon>, List<Int>>? {
        val w = mem.read(Gba.EWRAM, Gba.EWRAM_SIZE) ?: return null
        val mons = HashMap<Int, Mon>()
        for (o in 0..w.size - MonData.SIZE step 4) if (w[o + 19].toInt() and 3 == 2) MonData.parse(w, o)?.let { mons[o] = it }
        val firsts = mons.filterKeys { it - MonData.SIZE !in mons }
        val saves = firsts.keys.filter { looksLikeSave(w, it, mons.keys) }
        // The other side's party sits 600 bytes after the player's, so it isn't a group of its own.
        val live = firsts.filterKeys { it !in saves && (1..3).none { k -> it - k * PARTY in firsts } }
        return Triple(w, live, saves)
    }

    /**
     * Looks for the player's party. The right one holds the same Pokémon as the party in the save block; without
     * a saved party (before the first starter) nothing is certain yet, see [newcomer].
     */
    fun findParties(): Boolean {
        val (w, live, saves) = scan() ?: return false
        val saved = saves.flatMap { s -> (0 until 6).mapNotNull { MonData.parse(w, s + it * MonData.SIZE)?.pid } }.toSet()
        val sure = live.keys.filter { a -> (0 until 6).any { MonData.parse(w, a + it * MonData.SIZE)?.pid in saved } }
        if (!knowsParty || sure.isNotEmpty()) {
            parties = (sure.ifEmpty { live.keys }).sorted().map { Gba.EWRAM + it }
            knowsParty = sure.isNotEmpty()
        }
        // The save block (position, map) moves around; the game keeps a pointer to it.
        savePointers = emptyList()
        if (saves.isNotEmpty()) mem.read(Gba.IWRAM, Gba.IWRAM_SIZE)?.let { iw ->
            val at = saves.map { Gba.EWRAM + it - SAVE_PARTY }.toSet()
            savePointers = (0..Gba.IWRAM_SIZE - 4 step 4).filter { MonData.u32(iw, it) in at }.map { Gba.IWRAM + it }
        }
        return knowsParty
    }

    /** All Pokémon lying around in memory right now, for [newcomer] to compare with. */
    fun everyone(): Set<Int>? = scan()?.second?.values?.map { it.pid }?.toSet()

    /** A Pokémon that wasn't there before, when there was no party yet: the first starter. Settles where the party is. */
    fun newcomer(before: Set<Int>): Mon? {
        val (at, mon) = scan()?.second?.filterValues { it.pid !in before }?.minByOrNull { it.key } ?: return null
        parties = listOf(Gba.EWRAM + at)
        knowsParty = true
        return mon
    }

    /** The copy of the party inside the save block: its count and a sane map position sit just before it. */
    private fun looksLikeSave(w: ByteArray, party: Int, mons: Set<Int>): Boolean {
        val s = party - SAVE_PARTY
        if (s < 0) return false
        val count = MonData.u32(w, party - 4)
        val size = (0 until 6).takeWhile { party + it * MonData.SIZE in mons }.size
        return count in 1..6 && count <= size &&
            MonData.u16(w, s) < 1000 && MonData.u16(w, s + 2) < 1000 && MonData.u16(w, s + 0x32) in 1..4000
    }

    /** The player's party. Null when the game can't be read right now, which is not the same as an empty party. */
    fun party(): List<Mon>? {
        val p = parties.firstOrNull() ?: return emptyList()
        val b = mem.read(p, PARTY) ?: return null
        return (0 until 6).mapNotNull { MonData.parse(b, it * MonData.SIZE) }
    }

    /** The wild Pokémon (or trainer's Pokémon) of the current battle, or of the last one. Null as in [party]. */
    fun enemies(): List<Mon>? {
        for (p in parties) {
            val b = mem.read(p + PARTY, 2 * MonData.SIZE) ?: return null
            val found = (0..1).mapNotNull { MonData.parse(b, it * MonData.SIZE) }
            if (found.isNotEmpty()) {
                parties = listOf(p)
                knowsParty = true
                return found
            }
        }
        return emptyList()
    }

    /** Where the player stands. Null if it can't be told. */
    fun spot(): Spot? {
        val seen = savePointers.mapNotNull { ptr ->
            val at = mem.read(ptr, 4)?.let { MonData.u32(it, 0) } ?: return null
            if (at !in Gba.EWRAM until Gba.EWRAM + Gba.EWRAM_SIZE - 0x1000) return@mapNotNull null
            val b = mem.read(at, 8) ?: return null
            Spot(MonData.u16(b, 0), MonData.u16(b, 2), MonData.u16(b, 4))
        }
        return seen.distinct().singleOrNull()
    }

    private companion object {
        const val PARTY = 6 * MonData.SIZE
        const val SAVE_PARTY = 0x238 // part of the save format, so it can't change without breaking saves
    }
}

// ---------------------------------------------------------------- the hunt

enum class HuntMode { WATCH, RESET, WILD }

/** [ball]: which starter to take from the bag, -1 left, 0 middle (or "just press A"), 1 right. */
data class HuntPlan(
    val mode: HuntMode, val ball: Int = 0, val turbo: Boolean = false,
    /** For [HuntMode.RESET]: look ahead in the game's random numbers and press A on a frame that gives a shiny. */
    val timed: Boolean = false,
    /** Shiny rolls per Pokémon: 1, or 3 with the Shiny Charm. */
    val rolls: Int = 1,
)

/**
 * How the hunt treats the device it runs on. [patienceMs]: how long the game may be away (RetroArch closed, in the
 * background or in its menu) before giving up. [setup]: what to tell the user when RetroArch doesn't listen.
 */
data class HuntPlace(val patienceMs: Long, val setup: String) {
    companion object {
        val TV = HuntPlace(60_000, "Run the set-up again (with RetroArch closed).")
    }
}

sealed class HuntEnd {
    data class Shiny(val mon: Mon) : HuntEnd()
    /** Stopped by the hunter itself: [why] is shown to the user as it is. */
    data class Problem(val why: String) : HuntEnd()
    object Stopped : HuntEnd()
}

class ShinyHunt(
    private val mem: GameMemory,
    private val pads: List<GameButtons>,
    private val plan: HuntPlan,
    private val onStatus: (String) -> Unit,
    private val onChecked: (Mon) -> Unit,
    private val place: HuntPlace = HuntPlace.TV,
    private val random: Random = Random.Default,
    private val onLog: (String) -> Unit = {},
) {
    @Volatile private var stop = false
    private val game = GameView(mem)
    private var pad: GameButtons? = null
    private var field = 0 // the "walking around" screen
    private var fast = false

    /** For the tests: everything pressed so far, by button. */
    val presses = HashMap<Int, Int>()

    fun stop() { stop = true }

    private class Quit(val end: HuntEnd) : Exception()
    private fun problem(why: String): Nothing = throw Quit(HuntEnd.Problem(why))

    fun run(): HuntEnd {
        onLog("START ${plan.mode} ball=${plan.ball} fast-forward=${plan.turbo}")
        val end = hunt()
        val now = game.moment()
        onLog("END ${when (end) { is HuntEnd.Shiny -> "shiny ${end.mon}"; is HuntEnd.Problem -> end.why; HuntEnd.Stopped -> "stopped by you" }}" +
            " | try $tries, last status \"$lastSaid\", screen ${now?.let { hex(it.screen) + (if (it.walking) " (walking)" else "") + " frame ${it.frames}" } ?: "can't be read"}, map ${hex(field)}")
        return end
    }

    private fun hunt(): HuntEnd = try {
        when (plan.mode) {
            HuntMode.WATCH -> watch()
            HuntMode.RESET -> { takeOver(); resets() }
            HuntMode.WILD -> { takeOver(); if (plan.turbo) { say("Checking how fast the game can run…"); turboOn() }; wild() }
        }
    } catch (q: Quit) {
        q.end
    } finally {
        pad?.hold(0)
        if (frozen) { mem.command("PAUSE_TOGGLE"); frozen = false }
        if (fast) mem.command("FAST_FORWARD")
    }

    private fun pause(ms: Long) {
        val until = now() + ms
        while (true) {
            if (stop) throw Quit(HuntEnd.Stopped)
            val left = until - now()
            if (left <= 0) return
            Thread.sleep(minOf(left, 50))
        }
    }

    private fun now() = System.nanoTime() / 1_000_000

    private var lastFrames = 0
    private var lastChange = 0L

    /**
     * The game's current screen. Waits while the game stands still (RetroArch's own menu is open, or it's in the
     * background) with every button released, so nothing is ever pressed in RetroArch's menu.
     */
    private fun moment(): Moment {
        val m = game.moment()
        if (m != null) {
            if (m.frames != lastFrames || lastChange == 0L) { lastFrames = m.frames; lastChange = now(); return m }
            if (now() - lastChange < 250) return m
        }
        return waitForGame()
    }

    private fun waitForGame(): Moment {
        pad?.hold(0)
        val since = now()
        val said = lastSaid
        var before: Moment? = null
        while (now() - since < place.patienceMs) {
            val m = game.moment()
            if (m != null && before != null && m.frames != before.frames) {
                lastFrames = m.frames
                lastChange = now()
                if (lastSaid != said) say(said)
                return m
            }
            before = m
            if (now() - since > 1_000) say("Paused. Go back to the game to carry on.")
            pause(120)
        }
        problem("The game was paused or closed for too long, so the hunt ended. Your count is kept.")
    }

    /** These wait while the game is in the background, instead of taking "can't read" for "nobody there". */
    private fun party(): List<Mon> = patiently { game.party() }
    private fun enemies(): List<Mon> = patiently { game.enemies() }

    private fun <T : Any> patiently(read: () -> T?): T {
        while (true) {
            read()?.let { return it }
            waitForGame()
        }
    }

    private var lastSaid = ""
    private fun say(s: String) { if (s != lastSaid) { lastSaid = s; onStatus(s); log(s) } }

    /** The first tries are written down step by step; after that only what's out of the ordinary. */
    private var tries = 0
    private fun log(s: String) { if (tries <= 3) onLog(s) }
    private fun hex(i: Int) = Integer.toHexString(i)

    /** How much quicker than normal the game runs, as a factor for waiting times (1 = normal, 0.25 = 4x or faster). */
    private var pace = 1.0
    private fun quick(ms: Long) = (ms * pace).toLong()

    private fun tap(mask: Int, ms: Long = 90) {
        val p = pad ?: return
        // The game has to be running right now: two looks, a few frames apart.
        val a = moment().frames
        pause(maxOf(20, quick(35)))
        if (moment().frames == a) waitForGame()
        presses[mask] = (presses[mask] ?: 0) + 1
        p.hold(mask)
        try { pause(maxOf(40, quick(ms))) } finally { p.hold(0) }
        pause(maxOf(25, quick(60)))
    }

    // ---- getting started

    private fun connect() {
        say("Finding the game…")
        val since = now()
        var last = ""
        while (!game.findMain()) {
            val quiet = mem.silence()
            val why = when {
                quiet != null -> quiet.text
                game.standing -> "RetroArch's menu is open or the game is paused"
                else -> "The game is running, but I don't recognise it (${game.found})"
            }
            if (why != last) { last = why; onLog(why) }
            if (now() - since > 2_500) say("$why. Waiting…")
            // With the wrong emulator core, waiting won't help.
            if (quiet == Silence.WRONG_CORE && now() - since > 5_000) problem("$why. Open Super Emerald with the mGBA core, then try again.")
            if (now() - since > maxOf(20_000, place.patienceMs / 3)) problem("$why. Have Super Emerald open with your save loaded. ${if (quiet == Silence.NO_ANSWER) place.setup else ""}".trim())
            pause(700)
        }
        onLog("Found the game: ${game.found}")
    }

    private fun takeOver() {
        connect()
        if (game.inBattle()) problem("You're in a battle. Finish it first, then start the hunt.")
        if (plan.mode == HuntMode.WILD && !game.findParties()) problem("Load your save first, then start the hunt.")
        if (plan.mode == HuntMode.RESET) game.findParties() // none yet when hunting the very first starter
        onLog(game.describe())
        pad = pads.firstOrNull { p -> heard(p).also { onLog("Button test with the ${p.name}: ${if (it) "the game noticed" else "NOTHING happened"}") } }
            ?: problem("The game doesn't react to my button presses. ${place.setup}")
        repeat(4) { tap(Gba.B); pause(250) } // closes the Start menu if it's open
        field = theMap()
        onLog("You're on the map (screen ${hex(field)})")
    }

    /** The screen the player walks around on: it has to stay put for a moment, outside of battles and menus. */
    private fun theMap(): Int {
        var at = now()
        var last = moment().screen
        val since = at
        while (now() - at < 1_200) {
            pause(80)
            val m = moment()
            if (m.screen != last || !m.walking || game.inBattle()) { last = m.screen; at = now() }
            if (now() - since > 15_000) problem("Start the hunt while you're walking around: not in a battle, a menu or on the title screen.")
        }
        return last
    }

    /** Holds B for a moment and checks that the game itself noticed. */
    private fun heard(p: GameButtons): Boolean {
        p.hold(Gba.B)
        try {
            repeat(20) {
                pause(50)
                if (moment().keys and Gba.B != 0) return true
            }
        } finally { p.hold(0) }
        return false
    }

    // ---- watching while the player plays

    private fun watch(): HuntEnd {
        connect()
        val seen = HashSet<Int>()
        var strangers: Set<Int>? = null
        while (!game.findParties()) {
            // On the map without a party: a new game, so the next Pokémon to turn up is the starter.
            if (moment().walking && !game.inBattle()) { if (strangers == null) strangers = game.everyone() }
            say(if (strangers == null) "Waiting for your save to load…" else "Watching for your first Pokémon…")
            val first = strangers?.let { game.newcomer(it) }
            if (first != null) {
                seen += first.pid
                onChecked(first)
                if (first.shiny) return HuntEnd.Shiny(first)
                break
            }
            pause(1500)
        }
        say("Watching. Play as usual.")
        val owners = party().map { it.otId }.toMutableSet()
        party().forEach { seen += it.pid }
        val fighting = game.inBattle()
        enemies().forEach { if (!fighting) seen += it.pid } // left over from the last battle
        while (true) {
            pause(200)
            moment() // waits while the game is paused or in the background
            val party = party()
            party.forEach { owners += it.otId }
            val fresh = party.filter { it.pid !in seen } + enemies().filter { it.pid !in seen && it.otId in owners }
            for (m in fresh.distinctBy { it.pid }) {
                seen += m.pid
                onChecked(m)
                if (m.shiny) return HuntEnd.Shiny(m)
            }
        }
    }

    // ---- starters, gifts and legendaries: reload the in-game save until it's shiny

    private fun resets(): HuntEnd {
        var misses = 0
        var lost = 0
        if (plan.turbo) { say("Checking how fast the game can run…"); turboOn() }
        if (plan.timed) timed()?.let { return it }
        while (true) {
            tries++
            say("Restarting the game…")
            restart()
            if (!loadSave()) {
                onLog("Try $tries: didn't get back to the map. Now on screen ${hex(moment().screen)}, passed ${bootLog.joinToString { hex(it) }}")
                if (++lost >= 4) problem("I couldn't get back into the game after restarting it. Do you have an in-game save?")
                continue
            }
            lost = 0
            val mon = meet()
            if (mon == null) {
                onLog("Try $tries: pressed A, but no new Pokémon. Now on screen ${hex(moment().screen)}, ${game.describe()}")
                if (++misses >= 3) problem("I pressed A for a while but no Pokémon showed up, 3 times in a row. Save right in front of it, facing it, then try again.")
                continue
            }
            misses = 0
            log("Try $tries: ${mon.name} Lv. ${mon.level}, shiny=${mon.shiny}")
            onChecked(mon)
            if (mon.shiny) return HuntEnd.Shiny(mon)
        }
    }

    private var resetsNeeded = 1

    /**
     * Restarts the game. RetroArch versions after 1.20 ignore a single reset ("Press again to reset", on by default) unless a
     * second one follows within 3 seconds, so it's asked again until the game really restarts. If RetroArch won't, the
     * game's own A + B + Start + Select does it.
     */
    private fun restart() {
        val before = moment().frames
        fun gone(ms: Long): Boolean {
            val until = now() + ms
            while (now() < until) {
                // Straight from the game, not through moment(): it may stand still for a moment while it restarts.
                val m = game.moment()
                // Only the frame counter starting over proves it: the screen also changes when a battle begins.
                if (m != null && m.frames < before) return true
                pause(30)
            }
            return false
        }
        var asked = 0
        while (asked < 6) {
            asked++
            mem.command("RESET")
            // Once it's known that two are needed, don't wait for the first. They do have to be separate presses.
            if (gone(if (asked < resetsNeeded) 120 else 500)) {
                if (asked > resetsNeeded) { onLog("RetroArch restarts the game after $asked resets"); resetsNeeded = 2 }
                return
            }
        }
        onLog("RetroArch didn't restart the game, trying A + B + Start + Select")
        moment() // waits if RetroArch's menu is open
        pad?.hold(Gba.A or Gba.B or Gba.START or Gba.SELECT)
        try { pause(300) } finally { pad?.hold(0) } // let go again, or it would keep restarting
        if (gone(2_500)) return
        problem("RetroArch didn't restart the game.")
    }

    /** The screens between power-on and the map, learned the first time. */
    private var bootScreens = emptySet<Int>()
    private var bootLog = emptyList<Int>()
    private var loadingScreen = 0
    private var loadingSince = 0L

    /**
     * From power-on through the title screen and CONTINUE, back to where the game was saved. False if an A press
     * slipped through to the map and already opened something (then this try can't be steered any more).
     */
    private fun loadSave(): Boolean {
        say("Loading your save…")
        val since = now()
        loadingSince = 0
        val passed = LinkedHashSet<Int>()
        while (now() - since < 75_000) {
            // The last screen before the map loads by itself. A press there would only land on the map.
            val at = moment().screen
            val lastOne = at == loadingScreen
            if (lastOne && loadingSince == 0L) loadingSince = now()
            if (!lastOne || now() - loadingSince > 5_000) tap(Gba.A)
            val next = now() + quick(random.nextLong(60, 300))
            do {
                val m = moment()
                if (m.screen == field && m.walking) { bootScreens = bootScreens + passed; loadingScreen = passed.lastOrNull() ?: 0; return true }
                if (bootScreens.isNotEmpty() && m.screen !in bootScreens) {
                    pause(30) // some screens only last a frame or two
                    val again = moment().screen
                    if (again == field) return true
                    if (again == m.screen) return false
                }
                if (passed.add(m.screen)) bootLog = passed.toList()
                pause(10)
            } while (now() < next)
        }
        return false
    }

    /** Presses A until a new Pokémon appears: in the party (starter, gift) or as the opponent (legendary). */
    private fun meet(): Mon? {
        say("Talking to it…")
        if (!game.knowsParty) game.findParties()
        val strangers = if (game.knowsParty) emptySet() else game.everyone().orEmpty()
        val had = party().map { it.pid }.toSet()
        val old = enemies().map { it.pid }.toSet()
        pause(quick(random.nextLong(0, 900))) // a different moment each time, so the game can't repeat itself
        val since = now()
        var picked = plan.ball == 0
        var lastScreen = 0
        var scanned = 0L
        while (now() - since < 75_000) {
            val m = moment()
            val inField = m.screen == field
            if (!picked && !inField) {
                // The bag with the three balls has opened (same screen twice in a row): point at the chosen one.
                if (m.screen == lastScreen) {
                    pause(350)
                    tap(if (plan.ball < 0) Gba.LEFT else Gba.RIGHT)
                    pause(450)
                    picked = true
                }
                lastScreen = m.screen
                continue
            }
            if (!game.knowsParty && !inField && now() - scanned > 1200) { // searching all of memory is slow: now and then
                scanned = now()
                game.newcomer(strangers)?.let { return it }
            }
            val mon = party().firstOrNull { it.pid !in had } ?: enemies().firstOrNull { it.pid !in old }
            if (mon != null) return mon
            if (picked) { tap(Gba.A); pause(quick(random.nextLong(100, 350))); continue }
            // Left or right ball: no stray A may land on the bag screen. An earlier one (even the last one on the
            // title screen) may be opening it right now, so wait before pressing, not after.
            val next = now() + quick(random.nextLong(1_400, 1_900))
            while (now() < next && moment().screen == field) pause(15)
            if (moment().screen == field) tap(Gba.A)
        }
        return null
    }

    // ---- the same, but timed: press A on a frame that gives a shiny

    /** The game is paused by us (frame by frame). */
    private var frozen = false

    /** Stops the game between two frames. False if RetroArch won't (RetroAchievements' hardcore mode, for one). */
    private fun freeze(): Boolean {
        moment() // not while RetroArch's menu is open
        mem.command("FRAMEADVANCE")
        frozen = true
        var last = -1
        var same = 0
        val until = now() + 1_500
        while (now() < until) {
            pause(25)
            val f = game.moment()?.frames ?: continue
            if (f == last) { if (++same >= 3) return true } else { same = 0; last = f }
        }
        frozen = false
        return false
    }

    /** Exactly one frame further. */
    private fun oneFrame(): Boolean {
        val before = game.moment()?.frames ?: return false
        mem.command("FRAMEADVANCE")
        val until = now() + 1_000
        while (now() < until) {
            val f = game.moment()?.frames
            if (f != null && f != before) { game.moment(); return true } // the second look gives RetroArch time to see the next press as a new one
        }
        return false
    }

    private fun unfreeze() {
        repeat(3) {
            val before = game.moment()?.frames
            mem.command("PAUSE_TOGGLE")
            val until = now() + 600
            while (now() < until) {
                pause(25)
                val f = game.moment()?.frames
                if (f != null && f != before) { frozen = false; lastFrames = f; lastChange = now(); return }
            }
        }
        frozen = false
        waitForGame()
    }

    /** Presses A in the game's next frame. The generator as it was right before that, or null if the game wouldn't stop. */
    private fun exactPress(): GameRandom? {
        if (!frozen && !freeze()) return null
        val at = game.random()
        pad?.hold(Gba.A)
        pause(70) // the press is waiting at RetroArch's door before the frame runs
        val ok = at != null && oneFrame() && oneFrame()
        unfreeze()
        pause(maxOf(40, quick(70)))
        pad?.hold(0)
        return if (ok) at else null
    }

    private fun shinyNumber(pid: Int, ot: Int) = MonData.isShiny(pid, ot, false)

    /**
     * Waits for the next moment at which pressing A gives a shiny: the Pokémon's number is the one [offset] steps after the
     * press. Leaves the game frozen on the frame before. False if something new appeared meanwhile ([look]) or it didn't work.
     */
    private fun aim(offset: Int, ot: Int, look: () -> Boolean): Boolean {
        repeat(6) {
            val from = game.random() ?: return false
            val margin = (40 / pace).toInt() + 20
            val run = from.copy()
            val hits = BooleanArray(400_000)
            for (i in hits.indices) hits[i] = shinyNumber(run.next(), ot)
            val k = (margin until hits.size - offset - 3).firstOrNull { k -> (0 until plan.rolls).any { hits[k + offset + it] } } ?: return false
            val target = from.ctr + k
            say("Shiny frame found. Pressing A in about ${span((k / 60.0 * pace).toLong())}…")
            var looked = now()
            while (true) {
                moment() // waits if the game is paused or in the background
                val left = target - (game.random() ?: return false).ctr
                if (left < margin / 2) break
                if (now() - looked > 1_000) { looked = now(); if (look()) return false }
                pause(((left - margin / 2) * 1000L / 60 * pace / 2).toLong().coerceIn(10, 1_000))
            }
            if (!freeze()) return false
            while (true) {
                val left = target - (game.random() ?: return false).ctr
                if (left == 0) return true
                if (left < 0) break // the game used an extra number just now: take the next shiny frame
                if (!oneFrame()) return false
            }
            unfreeze()
        }
        return false
    }

    private fun span(s: Long) = if (s < 90) "$s s" else "${(s + 30) / 60} min"

    private class Timed(val mon: Mon, val presses: List<GameRandom>, val aimed: Boolean)

    /** One calm walk through the same button presses, a fixed time apart, with press number [which] on a shiny frame. */
    private fun calmTry(which: Int, offset: Int, ot: Int?): Timed? {
        say(if (which == 0) "Learning the timing…" else "Getting to the right moment…")
        val strangers = if (game.knowsParty) emptySet() else game.everyone().orEmpty()
        val had = party().map { it.pid }.toSet()
        val old = enemies().map { it.pid }.toSet()
        fun newOne(): Mon? = if (game.knowsParty) party().firstOrNull { it.pid !in had } ?: enemies().firstOrNull { it.pid !in old }
            else if (moment().screen != field) game.newcomer(strangers) else enemies().firstOrNull { it.pid !in old }

        val presses = ArrayList<GameRandom>()
        var picked = plan.ball == 0
        pause(quick(700))
        while (presses.size < 40) {
            val settled = now() + maxOf(700, quick(2_300))
            while (now() < settled) {
                newOne()?.let { return Timed(it, presses, false) }
                pause(60)
            }
            if (!picked && moment().screen != field) {
                tap(if (plan.ball < 0) Gba.LEFT else Gba.RIGHT)
                picked = true
                continue
            }
            var aimed = false
            if (presses.size + 1 == which && ot != null) {
                var found: Mon? = null
                aimed = aim(offset, ot) { found = newOne(); found != null }
                found?.let { return Timed(it, presses, false) }
            }
            presses += exactPress() ?: return null
            if (aimed) {
                val until = now() + 12_000
                while (now() < until) { newOne()?.let { return Timed(it, presses, true) }; pause(60) }
            }
        }
        return null
    }

    /**
     * The first try learns which A press creates the Pokémon and how many random numbers later; from then on that press is
     * made on a frame that gives a shiny. Null if the timing can't be worked out here: then it's hunting the normal way.
     */
    private fun timed(): HuntEnd? {
        if (!game.findRandom()) { onLog("Timing: the random number generator wasn't found, hunting the normal way"); return null }
        if (loadingScreen == 0) {
            // One run through the title screen first, to know where to stop pressing A. Otherwise one lands on the map.
            say("Learning the title screen…")
            restart()
            loadSave()
        }
        val votes = LinkedHashMap<Pair<Int, Int>, Int>()
        var best: Pair<Int, Int>? = null
        var ot: Int? = null
        var odd = 0
        var missed = 0
        while (odd < 4 && missed < 10) {
            tries++
            say("Restarting the game…")
            restart()
            if (!loadSave()) { odd++; onLog("Timing: didn't get back to the map"); continue }
            val t = calmTry(best?.first ?: 0, best?.second ?: 0, ot)
            if (t == null) { odd++; onLog("Timing: no Pokémon appeared, or the game couldn't be stopped on a frame"); continue }
            onChecked(t.mon)
            ot = t.mon.otId
            val press = t.presses.lastOrNull()?.copy()
            val offset = press?.let { p -> (0 until 8_000).firstOrNull { p.next() == t.mon.pid } }
            onLog("Timing try $tries: ${t.mon.name}, shiny=${t.mon.shiny}, aimed=${t.aimed}, press ${t.presses.size}, offset ${offset ?: "unknown"}${best?.let { " (expected press ${it.first}, offset ${it.second})" } ?: ""}")
            if (t.mon.shiny) return HuntEnd.Shiny(t.mon)
            if (t.aimed) missed++
            if (offset == null) { odd++; continue }
            val seen = t.presses.size to offset
            votes[seen] = (votes.remove(seen) ?: 0) + 1 // removed and added again: the latest wins a tie
            best = votes.entries.reduce { x, y -> if (y.value >= x.value) y else x }.key
        }
        onLog("Timing doesn't work out here, hunting the normal way")
        say("Timing doesn't work here. Hunting the normal way…")
        return null
    }

    // ---- wild Pokémon: walk back and forth in the grass, run from the ones that aren't shiny

    private fun wild(): HuntEnd {
        val home = game.spot() ?: problem("I can't tell where you're standing. Save in the game once, then try again.")
        val owners = party().map { it.otId }.toSet()
        var last = enemies().map { it.pid }.toSet()
        var upDown = false
        var lane = home.y // the row (or column) it walks along
        var flip = false
        var stuck = 0
        var since = now()
        say("Walking in the grass…")
        while (true) {
            if (moment().screen != field || enemies().any { it.pid !in last }) {
                pad?.hold(0)
                val mon = waitForOpponent(last)
                if (mon == null) {
                    backToField("Something opened that isn't a battle, and I couldn't close it.")
                    continue
                }
                if (mon.otId !in owners) problem("That's a trainer, not a wild Pokémon. Win this one yourself, then move to grass away from trainers.")
                last = enemies().map { it.pid }.toSet() + mon.pid
                onChecked(mon)
                if (mon.shiny) return HuntEnd.Shiny(mon)
                val second = enemies().firstOrNull { it.pid != mon.pid }
                if (second != null) { onChecked(second); if (second.shiny) return HuntEnd.Shiny(second) }
                runAway()
                party().firstOrNull()?.let {
                    if (it.hp * 4 <= it.maxHp) problem("${it.name} is low on HP (${it.hp}/${it.maxHp}). Heal it, then start again. Your count is kept.")
                }
                since = now()
                stuck = 0
                say("Walking in the grass…")
                continue
            }
            val at = game.spot() ?: run { waitForGame(); game.spot() } ?: problem("I lost track of where you're standing.")
            if (at.map != home.map || abs(at.x - home.x) > 6 || abs(at.y - home.y) > 6) problem("You're not where the hunt started any more, so I stopped walking.")
            if (now() - since > 180_000) problem("No wild Pokémon for 3 minutes. Is Infinite Repel on, or is this not grass?")
            // A button pressed just as a battle ended can move the player a tile sideways: walk back to the line first.
            val aside = if (upDown) at.x - lane else at.y - lane
            if (aside != 0) {
                val dir = if (upDown) (if (aside > 0) Gba.LEFT else Gba.RIGHT) else (if (aside > 0) Gba.UP else Gba.DOWN)
                if (!step(dir, at) && !step(dir, at)) lane = if (upDown) at.x else at.y // something's in the way: walk here instead
                continue
            }
            val off = if (upDown) at.y - home.y else at.x - home.x
            val back = if (off == 0) flip.also { flip = !flip } else off > 0
            val dir = if (upDown) (if (back) Gba.UP else Gba.DOWN) else (if (back) Gba.LEFT else Gba.RIGHT)
            if (step(dir, at)) { stuck = 0; continue }
            if (++stuck % 3 == 0) { repeat(2) { tap(Gba.B); pause(200) } } // a message box or a phone call
            if (stuck == 6 || stuck == 12) { upDown = !upDown; lane = if (upDown) at.x else at.y; say("Blocked that way, trying the other…") }
            if (stuck >= 18) problem("I can't walk here. Stand in the middle of some grass and start again.")
        }
    }

    /** Holds a direction until the player has moved (or a battle starts). True if something happened. */
    private fun step(dir: Int, from: Spot): Boolean {
        pad?.hold(dir)
        presses[dir] = (presses[dir] ?: 0) + 1
        try {
            val since = now()
            while (now() - since < 900) {
                pause(15)
                if (moment().screen != field) return true
                if (game.spot() != from) return true
            }
            return false
        } finally { pad?.hold(0) }
    }

    private fun waitForOpponent(last: Set<Int>): Mon? {
        val since = now()
        while (now() - since < 10_000) {
            enemies().firstOrNull { it.pid !in last }?.let { return it }
            pause(80)
        }
        return null
    }

    private fun backToField(ifNot: String) {
        val since = now()
        while (moment().screen != field) {
            if (now() - since > 20_000) problem(ifNot)
            tap(Gba.B)
            pause(300)
        }
    }

    private var battleScreen = 0

    /**
     * Picks RUN until the battle is over. B first, every time: if anything else is open (the move list, the bag)
     * that closes it, so a mistimed press can never use a move, an item or a ball.
     */
    private fun runAway() {
        say("Not shiny. Running…")
        val since = now()
        if (battleScreen == 0) { // learn what the battle screen is: the one that stays on
            var same = moment().screen
            var at = now()
            while (now() - at < 1_500) {
                pause(100)
                val s = moment().screen
                if (s != same || s == field || !game.inBattle()) { same = s; at = now() }
                if (now() - since > 30_000) problem("The battle didn't start properly.")
            }
            battleScreen = same
        }
        while (true) {
            val s = moment().screen
            if (s == field) return
            if (now() - since > 120_000) problem("I couldn't get away from this one. Finish the battle yourself, then start again.")
            tap(Gba.B)
            if (s != battleScreen) { pause(quick(250)); continue }
            tap(Gba.B)
            pause(quick(120))
            // Looked at before every press: once the battle is over, a direction would walk the player away.
            if (moment().screen != battleScreen) continue
            tap(Gba.RIGHT)
            if (moment().screen != battleScreen) continue
            tap(Gba.DOWN)
            if (moment().screen != battleScreen) continue
            tap(Gba.A)
            val t = now()
            while (now() - t < quick(900)) { if (moment().screen == field) return; pause(60) }
        }
    }

    // ---- fast-forward

    /** Game frames per second right now (60 = normal speed). */
    private fun speed(): Double {
        val a = moment(); val t = System.nanoTime()
        pause(900)
        val b = moment()
        return (b.frames - a.frames) * 1e9 / (System.nanoTime() - t)
    }

    /**
     * RetroArch only has an on/off toggle and doesn't say which it is, so the speed is measured. If the TV can't run
     * the game any faster, it's left the way it was.
     */
    private fun turboOn() {
        var now = speed()
        if (now <= 80) { // above that, the player already has it on
            mem.command("FAST_FORWARD")
            pause(400)
            now = speed()
            if (now > 80) fast = true else { mem.command("FAST_FORWARD"); pause(200) }
        }
        pace = (60 / now).coerceIn(0.25, 1.0)
    }
}
