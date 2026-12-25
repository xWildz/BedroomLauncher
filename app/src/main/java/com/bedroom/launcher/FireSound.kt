package com.bedroom.launcher

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The sound of a wood fire, made live (no recording, so it never repeats). A real fire is mostly the soft flutter
 * of flames, with crackles that come in bursts: many tiny ticks, fewer snaps, now and then a pop that knocks and
 * sets off a flurry. Each crackle rings at its own pitch, somewhere between left and right, and the brick firebox
 * answers with a few faint echoes.
 *
 * Runs on the audio thread: nothing is allocated per sample.
 */
class FireSound(private val rate: Int, private val rnd: Random) {
    var l = 0.0
        private set
    var r = 0.0
        private set

    private class Snap { var a1 = 0.0; var a2 = 0.0; var y1 = 0.0; var y2 = 0.0; var kick = 0.0; var kickDecay = 0.0; var left = 0; var pan = 0.5; var knock = 0.0; var knockPh = 0.0; var knockStep = 0.0 }
    private val snaps = Array(12) { Snap() }
    private var nextSnap = 0

    private var t = 0
    private var brown = 0.0; private var rumble = 0.0
    private var midL = 0.0; private var midL2 = 0.0; private var midR = 0.0; private var midR2 = 0.0
    private var hissPrevL = 0.0; private var hissPrevR = 0.0; private var hissL = 0.0; private var hissR = 0.0
    private var flutter = 0.5; private var flutterTo = 0.5; private var flap = 0.5; private var flapTo = 0.5
    private var busy = 0.4; private var busyTo = 0.4; private var flurry = 0.0
    private var sizzle = 0.0; private var sizzleTo = 0.0
    private val echoL = DoubleArray(8192); private val echoR = DoubleArray(8192); private var at = 0
    private var wetL = 0.0; private var wetR = 0.0
    private val d1 = (rate * 0.0113).toInt(); private val d2 = (rate * 0.0197).toInt(); private val d3 = (rate * 0.0371).toInt(); private val d4 = (rate * 0.0730).toInt()
    private val flurryDecay = exp(-1.0 / (rate * 0.35))
    private val knockDecay = exp(-1.0 / (rate * 0.022))

    private fun white() = rnd.nextDouble() * 2 - 1

    /** [size] 0..1: a tiny tick to a loud pop. */
    private fun snap(size: Double) {
        val s = snaps[nextSnap]
        nextSnap = (nextSnap + 1) % snaps.size
        val f = 900.0 * (7.5 - 4.5 * size).pow(rnd.nextDouble()) + 250 // small bits ring higher
        val ring = 0.0006 + 0.0030 * rnd.nextDouble() * (0.4 + size)
        val p = exp(-1.0 / (rate * ring))
        s.a1 = 2 * p * cos(2 * PI * f / rate)
        s.a2 = -p * p
        s.y1 = 0.0; s.y2 = 0.0
        s.kick = (0.05 + 0.75 * size) * (1 - p) * 34.0
        s.kickDecay = exp(-1.0 / (rate * (0.0003 + 0.0035 * size * rnd.nextDouble())))
        s.left = (rate * (0.012 + 0.09 * size)).toInt()
        s.pan = 0.15 + 0.7 * rnd.nextDouble()
        s.knock = if (size > 0.55) 0.55 * size else 0.0 // a pop also thumps the log
        s.knockPh = 0.0
        s.knockStep = 2 * PI * (95 + 90 * rnd.nextDouble()) / rate
    }

    fun next() {
        // Slow changes, 100 times a second: how high the flames flutter and how lively the crackling is.
        if (t++ % (rate / 100) == 0) {
            if (rnd.nextDouble() < 0.025) flutterTo = rnd.nextDouble()
            if (rnd.nextDouble() < 0.14) flapTo = rnd.nextDouble()
            if (rnd.nextDouble() < 0.006) busyTo = rnd.nextDouble().pow(1.6)
            if (rnd.nextDouble() < 0.0018) sizzleTo = 0.4 + 0.6 * rnd.nextDouble() else if (rnd.nextDouble() < 0.012) sizzleTo = 0.0 // sap boiling out
            flutter += (flutterTo - flutter) * 0.05
            flap += (flapTo - flap) * 0.22
            busy += (busyTo - busy) * 0.02
            sizzle += (sizzleTo - sizzle) * 0.012
        }
        // Flames: a low rumble plus a soft, breathing flutter.
        brown = (brown + 0.02 * white()) / 1.012
        rumble += 0.022 * (brown - rumble)
        val breath = (0.35 + 0.65 * flutter) * (0.55 + 0.45 * flap)
        val wl = white(); val wr = white()
        midL += 0.055 * (wl - midL); midL2 += 0.055 * (midL - midL2)
        midR += 0.055 * (wr - midR); midR2 += 0.055 * (midR - midR2)
        hissL = 0.75 * (hissL + wl - hissPrevL); hissPrevL = wl
        hissR = 0.75 * (hissR + wr - hissPrevR); hissPrevR = wr
        val low = rumble * 1.1 * (0.5 + 0.5 * breath)
        val hiss = 0.0030 + 0.0120 * sizzle * (0.6 + 0.4 * flap)
        var outL = low + midL2 * 1.0 * breath + hissL * hiss
        var outR = low + midR2 * 1.0 * breath + hissR * hiss

        // Crackles.
        val chance = (1.2 + 15.0 * busy + 60.0 * flurry) / rate
        if (rnd.nextDouble() < chance) {
            val size = (-ln(1 - rnd.nextDouble() * 0.9999) * 0.135).coerceAtMost(1.0) // mostly tiny, seldom big
            snap(size)
            if (size > 0.42 && flurry < 0.25) flurry = 0.45 + 0.55 * rnd.nextDouble()
        }
        flurry *= flurryDecay
        var cl = 0.0; var cr = 0.0
        for (s in snaps) {
            if (s.left <= 0) continue
            s.left--
            val x = s.kick * white()
            s.kick *= s.kickDecay
            val y = s.a1 * s.y1 + s.a2 * s.y2 + x
            s.y2 = s.y1; s.y1 = y
            var v = y
            if (s.knock > 0.001) { s.knockPh += s.knockStep; v += sin(s.knockPh) * s.knock; s.knock *= knockDecay }
            cl += v * (1 - s.pan); cr += v * s.pan
        }
        outL += cl; outR += cr

        // The firebox: short, dull echoes, crossed over so they spread around you.
        echoL[at] = outL; echoR[at] = outR
        val m = 8191
        wetL += 0.30 * (echoR[(at - d1) and m] * 0.30 + echoL[(at - d2) and m] * 0.24 + echoR[(at - d3) and m] * 0.16 + echoL[(at - d4) and m] * 0.09 - wetL)
        wetR += 0.30 * (echoL[(at - d1) and m] * 0.26 + echoR[(at - d2) and m] * 0.26 + echoL[(at - d3) and m] * 0.15 + echoR[(at - d4) and m] * 0.10 - wetR)
        at = (at + 1) and m
        l = soft(outL + wetL)
        r = soft(outR + wetR)
    }

    /** Rounds off the loudest pops instead of clipping them. */
    private fun soft(x: Double): Double = 1.5 * x / (1 + 0.9 * kotlin.math.abs(x))
}
