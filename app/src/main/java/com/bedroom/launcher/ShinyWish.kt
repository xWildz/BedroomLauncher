package com.bedroom.launcher

import kotlin.math.exp
import kotlin.math.pow

/*
 * Which shiny to wait for: its nature and how many perfect IVs (starters, gifts and legendaries with RNG timing).
 * Free of Android code, like ShinyCore.kt. The rules are pokeemerald-expansion's src/pokemon.c.
 */

object Natures {
    val names = listOf(
        "Hardy", "Lonely", "Brave", "Adamant", "Naughty", "Bold", "Docile", "Relaxed", "Impish", "Lax", "Timid", "Hasty", "Serious",
        "Jolly", "Naive", "Modest", "Mild", "Quiet", "Bashful", "Rash", "Calm", "Gentle", "Sassy", "Careful", "Quirky",
    )
    private val stats = listOf("Atk", "Def", "Speed", "Sp. Atk", "Sp. Def")

    fun of(pid: Int) = Integer.remainderUnsigned(pid, 25)

    /** "+Atk, −Sp. Atk", or "no change". */
    fun effect(n: Int) = if (n / 5 == n % 5) "no change" else "+${stats[n / 5]}, −${stats[n % 5]}"

    private const val ADAMANT = 3; private const val BOLD = 5; private const val RELAXED = 7; private const val IMPISH = 8
    private const val TIMID = 10; private const val JOLLY = 13; private const val NAIVE = 14; private const val MODEST = 15
    private const val CALM = 20; private const val CAREFUL = 23

    /** The usual picks for starters (by what they evolve into) and for legendaries, by National Dex number. */
    private val usual: Map<Int, Set<Int>> = HashMap<Int, Set<Int>>().apply {
        fun of(vararg dex: Int, n: Set<Int>) = dex.forEach { put(it, n) }
        of(255, 158, 387, 498, 722, 810, 813, 906, 912, 244, 377, 383, 384, 486, 493, 638, 639, 644, 645, 718, 888, n = setOf(ADAMANT, JOLLY))
        of(4, 155, 252, 495, 501, 653, 656, 816, 146, 150, 243, 380, 381, 382, 481, 483, 484, 485, 491, 492, 641, 642, 643, 646, 647, 716, 717, 890, n = setOf(TIMID, MODEST))
        of(1, 7, n = setOf(MODEST, BOLD))
        of(393, 728, 909, 144, 378, n = setOf(MODEST, CALM))
        of(152, 249, 488, n = setOf(BOLD, CALM))
        of(258, n = setOf(ADAMANT, RELAXED))
        of(390, n = setOf(JOLLY, NAIVE))
        of(650, n = setOf(IMPISH, ADAMANT))
        of(725, 250, n = setOf(ADAMANT, CAREFUL))
        of(379, n = setOf(CAREFUL, IMPISH))
        of(145, 245, 251, n = setOf(TIMID, BOLD))
        of(151, 482, 640, n = setOf(TIMID, JOLLY))
        of(385, n = setOf(JOLLY, CAREFUL))
        of(386, n = setOf(TIMID, NAIVE))
        of(480, n = setOf(BOLD, IMPISH))
        of(487, n = setOf(BOLD, ADAMANT))
    }

    /** What suits [mon]: the usual pick, or else by whether it hits harder with Attack or Special Attack. */
    fun best(mon: Mon): Set<Int> = usual[mon.species] ?: run {
        fun base(stat: Int, i: Int): Double { // the stat without its nature and IV
            val up = mon.nature / 5; val down = mon.nature % 5
            val n = if (up == down) 1.0 else if (up == stat) 1.1 else if (down == stat) 0.9 else 1.0
            return (mon.stats[i] / n - 5) * 100 / mon.level - mon.ivs[i]
        }
        if (base(0, 1) >= base(3, 4)) setOf(ADAMANT, JOLLY) else setOf(TIMID, MODEST)
    }
}

/** [nature]: 0–24, [ANY] or [BEST]. [perfect]: how many IVs have to be 31. */
data class HuntWish(val nature: Int = ANY, val perfect: Int = 0) {
    val any get() = nature == ANY && perfect == 0

    companion object {
        const val ANY = -1
        const val BEST = -2
        fun of(nature: String?, perfect: String?) = HuntWish(
            (nature?.toIntOrNull() ?: ANY).takeIf { it in BEST..24 } ?: ANY, (perfect?.toIntOrNull() ?: 0).coerceIn(0, 6),
        )
    }
}

/**
 * How the game gets a new Pokémon's IVs from its random numbers, as seen from one it has just made. [six]: a number for each
 * IV, or one for all. [gap]: numbers in between that go to something else. [sure]: IVs the species always has perfect
 * (3 for most legendaries). IVs are in the game's order: HP, Attack, Defense, Speed, Sp. Atk, Sp. Def.
 */
data class IvRule(val six: Boolean, val gap: Int, val sure: Int) {
    /** [r]: the generator right after the personality number and its shiny rolls. It's moved on. */
    fun roll(r: GameRandom): IntArray {
        repeat(gap) { r.next() }
        val iv = IntArray(6)
        if (six) for (i in 0 until 6) iv[i] = (r.next() ushr 16) and 31
        else r.next().let { v ->
            for (i in 0 until 3) { iv[i] = (v ushr (5 * i)) and 31; iv[3 + i] = (v ushr (16 + 5 * i)) and 31 }
        }
        if (sure >= 6) iv.fill(31)
        else {
            val left = mutableListOf(0, 1, 2, 3, 4, 5)
            repeat(sure) { iv[left.removeAt((r.next() ushr 16) % left.size)] = 31 }
        }
        return iv
    }

    companion object {
        /** The rule that gives exactly [ivs], or null if none does. */
        fun find(after: GameRandom, ivs: List<Int>): IvRule? {
            for (gap in 0..6) for (six in listOf(false, true)) for (sure in 0..6) {
                if (sure == 6) continue // all perfect whatever the numbers were: nothing to learn or choose
                val rule = IvRule(six, gap, sure)
                if (rule.roll(after.copy()).toList() == ivs) return rule
            }
            return null
        }
    }
}

/** Looks ahead in the game's random numbers for the Pokémon that's wanted. */
class Forecast(
    private val ot: Int, private val rolls: Int, private val natures: Set<Int>?, private val perfect: Int, private val rule: IvRule?,
) {
    /**
     * In how many frames to press A, at least [min] and less than [max], when the Pokémon's number is the one [offset] steps
     * after the press. Null if there's no good frame in that time.
     */
    fun next(from: GameRandom, offset: Int, min: Int, max: Int): Int? {
        val run = from.copy()
        val good = BooleanArray(25) { natures == null || it in natures }
        val seen = IntArray(4)
        var lastShiny = -9 // where the last shiny number was
        val end = max.toLong() + offset + rolls
        var i = 0
        while (i < end) {
            val v = run.next()
            seen[i and 3] = v
            if (MonData.isShiny(v, ot, false)) {
                for (r in rolls - 1 downTo 0) { // with the Shiny Charm, a number before it gets this one as an extra roll
                    val at = i - r
                    if (at < offset + min || at - offset >= max || lastShiny >= at) continue
                    if (!good[Natures.of(seen[at and 3])]) continue
                    if (perfect > 0 && rule != null && rule.roll(run.copy()).count { it == 31 } < perfect) continue
                    return at - offset
                }
                lastShiny = i
            }
            i++
        }
        return null
    }
}

object HuntOdds {
    /** The chance that any given frame gives the wanted shiny. */
    fun perFrame(rolls: Int, natures: Int, perfect: Int, sure: Int): Double {
        val need = (perfect - sure).coerceAtLeast(0)
        val free = 6 - sure
        var iv = 0.0
        for (k in need..free) {
            var ways = 1.0
            for (j in 0 until k) ways = ways * (free - j) / (j + 1)
            iv += ways * (1 / 32.0).pow(k) * (31 / 32.0).pow(free - k)
        }
        return (1 - (1 - MonData.SHINY_ODDS / 65536.0).pow(rolls)) * natures / 25.0 * iv
    }

    /**
     * Seconds until it's there, on average, when the game is restarted ([restart] seconds) whenever the next good frame is
     * further away than that. It's also exactly the longest wait that's worth it.
     */
    fun seconds(perFrame: Double, restart: Double, fps: Double = 60.0): Double {
        if (perFrame <= 0) return Double.MAX_VALUE
        val mean = 1 / (perFrame * fps)
        var lo = 0.0
        var hi = restart / mean + 2
        repeat(60) { val x = (lo + hi) / 2; if (x - (1 - exp(-x)) < restart / mean) lo = x else hi = x }
        // For tiny x the formula above loses its digits; there it's simply the square root.
        val x = if (restart / mean < 1e-6) kotlin.math.sqrt(2 * restart / mean) else hi
        return x * mean
    }

    /** For the phone, before a hunt. [legend]: 3 perfect IVs for free, as in the newer games. */
    fun estimate(wish: HuntWish, legend: Boolean, charm: Boolean): Double = seconds(
        perFrame(if (charm) 3 else 1, when (wish.nature) { HuntWish.ANY -> 25; HuntWish.BEST -> 2; else -> 1 }, wish.perfect, if (legend) 3 else 0), 25.0,
    )
}
