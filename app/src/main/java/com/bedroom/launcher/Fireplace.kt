package com.bedroom.launcher

import android.app.Activity
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import java.io.File
import kotlin.concurrent.thread

/**
 * "Fireplace": its own app in the TV's app list. A 4K fire (a simulated one, no footage: see tools/fireplace_src)
 * played on the TV's video layer, the only part of this TV that shows true 4K, with the live crackle from Sleep
 * Sounds. Both videos are inside the app, so there's nothing to copy to the TV.
 *
 * OK = sound on / off, Up / Down = louder / quieter, Back = leave. Turns itself off after 4 hours.
 * Green button five times in a row: somebody comes down the chimney.
 */
class FireplaceActivity : Activity(), SurfaceHolder.Callback {
    companion object {
        private const val AUTO_OFF_MS = 4 * 60 * 60_000L
        private const val GREEN_PRESSES = 5
        private const val GREEN_GAP_MS = 2_000L   // at most this long between two presses
        private const val SCAN_GREEN = 0x18f      // Linux KEY_GREEN, for remotes whose key code Android doesn't map
        private const val DIP_MS = 260L
    }

    private var player: MediaPlayer? = null
    private var holder: SurfaceHolder? = null
    private lateinit var note: TextView
    private lateinit var dark: View
    private lateinit var presents: ImageView
    private val handler = Handler(Looper.getMainLooper())
    private var startedSound = false
    private var santa = false
    private var greens = 0
    private var lastGreen = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        fun full() = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val surface = SurfaceView(this)
        surface.holder.addCallback(this)
        root.addView(surface, full())
        // What Santa leaves on the hearth, exactly where the video had it. Stays until you leave the fireplace.
        presents = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY; visibility = View.GONE }
        root.addView(presents, full())
        // Covers the moment it takes the TV to switch videos.
        dark = View(this).apply { setBackgroundColor(Color.BLACK) }
        root.addView(dark, full())
        note = TextView(this).apply {
            setTextColor(0xCCFFE0B0.toInt())
            textSize = 16f
            setShadowLayer(8f, 0f, 0f, Color.BLACK)
            setPadding(48, 32, 48, 32)
        }
        root.addView(note, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))
        setContentView(root)
        SleepSoundEngine.appCtx = applicationContext
        SleepSoundEngine.duck = 1.0
        if (soundOn()) startSound()
        flash("OK: sound on/off · Up/Down: volume · Back: leave")
        handler.postDelayed({ finish() }, AUTO_OFF_MS)
        // Up to 2.2 the video was a separate file copied over from the PC; it isn't used any more.
        thread(isDaemon = true) { runCatching { File(getExternalFilesDir(null), "fireplace/fireplace-4k.mp4").delete() } }
    }

    private fun soundOn() = BedroomPrefs.get(this).getBoolean("fireSound", true)

    private fun flash(text: String) {
        note.text = text
        note.alpha = 1f
        note.animate().cancel()
        note.animate().alpha(0f).setStartDelay(3500).setDuration(1200).start()
    }

    private fun startSound() {
        if (SleepSoundEngine.playing.value == null) {
            SleepSoundEngine.play("fire")
            startedSound = true
        }
    }

    private fun fail(text: String) {
        note.animate().cancel()
        dark.animate().cancel()
        dark.alpha = 0f
        note.alpha = 1f
        note.text = text
    }

    /** Plays one of the two videos from the start; the screen comes up from black at its first picture. */
    private fun show(video: Int, loop: Boolean, onEnd: (() -> Unit)? = null) {
        val h = holder ?: return
        releasePlayer()
        try {
            player = MediaPlayer().apply {
                resources.openRawResourceFd(video).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setDisplay(h)
                isLooping = loop
                setOnPreparedListener { it.start() }
                setOnInfoListener { mp, what, _ ->
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && mp === player) lightUp()
                    false
                }
                setOnCompletionListener { mp -> if (mp === player) onEnd?.invoke() }
                setOnErrorListener { mp, what, extra ->
                    Log.w(TAG, "Fireplace video error $what/$extra")
                    if (mp === player) {
                        // If only Santa's video fails, go back to the fire.
                        if (onEnd != null) handler.post(onEnd) else fail("This TV couldn't play the fireplace video ($what/$extra).")
                    }
                    true
                }
                prepareAsync()
            }
            applyClipVolume()
            // In case a TV never reports the first picture.
            handler.removeCallbacks(lightUpLate)
            handler.postDelayed(lightUpLate, 2500)
        } catch (e: Exception) {
            Log.w(TAG, "Fireplace video failed", e)
            if (onEnd != null) handler.post(onEnd) else fail("Couldn't open the fireplace video.")
        }
    }

    private val lightUpLate = Runnable { lightUp() }

    private fun lightUp() {
        handler.removeCallbacks(lightUpLate)
        dark.animate().cancel()
        dark.animate().alpha(0f).setStartDelay(0).setDuration(DIP_MS * 2).start()
    }

    private fun releasePlayer() {
        player?.release()
        player = null
    }

    /** Only Santa's video has a sound track; it follows the fireplace's own sound switch and volume. */
    private fun applyClipVolume() {
        val v = if (santa && soundOn()) SleepSoundEngine.volume.value / 100f else 0f
        runCatching { player?.setVolume(v, v) }
    }

    /** Dims to black, then does [then]. */
    private fun dim(then: () -> Unit) {
        dark.animate().cancel()
        dark.animate().alpha(1f).setStartDelay(0).setDuration(DIP_MS).start()
        handler.postDelayed({ if (!isFinishing) then() }, DIP_MS + 30)
    }

    private fun greenPressed() {
        if (santa || holder == null) return
        val now = SystemClock.elapsedRealtime()
        greens = if (now - lastGreen <= GREEN_GAP_MS) greens + 1 else 1
        lastGreen = now
        if (greens < GREEN_PRESSES) return
        greens = 0
        santa = true
        note.animate().cancel()
        note.alpha = 0f
        SleepSoundEngine.duck = 0.3
        // Get the presents' picture ready while he's busy (they're in the video until it ends).
        thread(isDaemon = true) {
            val bmp = runCatching { BitmapFactory.decodeResource(resources, R.drawable.fireplace_presents, BitmapFactory.Options().apply { inScaled = false }) }.getOrNull()
            handler.post { if (!isFinishing) presents.setImageBitmap(bmp) }
        }
        dim {
            presents.visibility = View.GONE
            show(R.raw.fireplace_santa, loop = false, onEnd = ::santaLeft)
        }
    }

    private fun santaLeft() {
        if (!santa) return
        santa = false
        SleepSoundEngine.duck = 1.0
        dim {
            presents.visibility = View.VISIBLE
            show(R.raw.fireplace, loop = true)
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        this.holder = holder
        santa = false
        SleepSoundEngine.duck = 1.0
        show(R.raw.fireplace, loop = true)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        this.holder = null
        handler.removeCallbacks(lightUpLate)
        releasePlayer()
    }

    private fun isGreen(e: KeyEvent) = e.keyCode == KeyEvent.KEYCODE_PROG_GREEN || e.scanCode == SCAN_GREEN

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Idle.poke()
        if (isGreen(event)) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) greenPressed()
            return true
        }
        if (event.action != KeyEvent.ACTION_UP) return when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> true
            else -> super.dispatchKeyEvent(event)
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                val on = SleepSoundEngine.playing.value == "fire"
                if (on) { SleepSoundEngine.stop(); startedSound = false } else startSound()
                BedroomPrefs.get(this).edit().putBoolean("fireSound", !on).apply()
                applyClipVolume()
                flash(if (on) "Sound off" else "Crackling sound on")
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> { changeVolume(10); return true }
            KeyEvent.KEYCODE_DPAD_DOWN -> { changeVolume(-10); return true }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun changeVolume(by: Int) {
        SleepSoundEngine.setVolume(SleepSoundEngine.volume.value + by)
        applyClipVolume()
        flash("Sound ${SleepSoundEngine.volume.value}%")
    }

    override fun onStop() {
        super.onStop()
        SleepSoundEngine.duck = 1.0
        // Leaving the fireplace: stop the crackle we started (not a sleep sound you picked yourself).
        if (startedSound && SleepSoundEngine.playing.value == "fire") SleepSoundEngine.stop()
        startedSound = false
        if (!isFinishing) finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        super.onDestroy()
    }
}
