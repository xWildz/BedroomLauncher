package com.bedroom.remote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import org.json.JSONObject
import kotlin.concurrent.thread

/**
 * While a shiny hunt runs on the TV: shows the count in a notification, and buzzes when it ends (a shiny, or
 * something the hunter needs help with), also with the phone locked. Stops by itself when the hunt is over.
 * For a hunt on this phone it's also what does the hunting (see [LocalHunt]).
 */
class HuntService : Service() {
    companion object {
        private const val CHANNEL = "shiny_hunt"
        private const val ALARM = "shiny_found"
        private const val ID = 21
        private const val ALARM_ID = 22
        private const val EVERY_MS = 6_000L
        private const val GIVE_UP_MS = 30 * 60_000L
        private const val LOCAL = "local"
        private const val STOP = "com.bedroom.remote.STOP_HUNT"

        /** [local]: the hunt runs on this phone; otherwise follow the one on the TV. */
        fun start(ctx: Context, local: Boolean = false) {
            try {
                ctx.startForegroundService(Intent(ctx, HuntService::class.java).putExtra(LOCAL, local))
            } catch (e: Exception) {
                Log.w("HuntService", "Couldn't start", e)
            }
        }

        fun clearAlarm(ctx: Context) {
            ctx.getSystemService(NotificationManager::class.java)?.cancel(ALARM_ID)
        }
    }

    @Volatile private var going = false
    @Volatile private var following = false
    @Volatile private var hunting = false
    private var wifi: WifiManager.WifiLock? = null
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            LocalHunt.action(this, "shinystop", emptyMap())
            if (!hunting && !following) stopSelf()
            return START_NOT_STICKY
        }
        val local = intent?.getBooleanExtra(LOCAL, false) == true
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Shiny hunt running", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        nm.createNotificationChannel(
            NotificationChannel(ALARM, "Shiny found", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 200, 600, 200, 600, 200, 1200)
            },
        )
        val n = if (local) progress("Go to RetroArch. The hunt starts when the game is on screen.", true) else progress("Hunting on the TV…")
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            else startForeground(ID, n)
        } catch (e: Exception) {
            Log.w("HuntService", "startForeground failed", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!going) {
            going = true
            @Suppress("DEPRECATION")
            wifi = getSystemService(WifiManager::class.java)?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "BedroomRemote:hunt")
                ?.apply { setReferenceCounted(false); acquire() }
            // The phone's processor would sleep with the screen off, and the alarm would come late.
            awake = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BedroomRemote:hunt")
                ?.apply { setReferenceCounted(false); acquire(48 * 3_600_000L) }
        }
        if (local) {
            if (!hunting) { hunting = true; thread(name = "hunt-here") { huntHere(nm) } }
        } else if (!following) { following = true; thread(name = "hunt-watch") { follow(nm) } }
        // After being killed: keep following the TV, but don't start pressing buttons on the phone by surprise.
        return if (local) START_NOT_STICKY else START_STICKY
    }

    private fun follow(nm: NotificationManager) {
        var heard = System.currentTimeMillis()
        var quiet = 0
        while (going) {
            val j = TvClient.callBlocking(this, "shiny")
            if (j != null && j.optBoolean("ok")) {
                heard = System.currentTimeMillis()
                quiet = 0
                if (!j.optBoolean("running")) {
                    j.optJSONObject("end")?.let { alarm(nm, it, j) }
                    break
                }
                nm.notify(ID, progress("${j.optInt("count")} checked" + j.optString("last").let { if (it.isBlank()) "" else " · last: $it" }, due = j.optLong("shinyIn", -1).let { if (it < 0) 0 else System.currentTimeMillis() + it }))
            } else {
                if (++quiet == 10) nm.notify(ID, progress("Can't reach the TV right now. Still trying."))
                if (System.currentTimeMillis() - heard > GIVE_UP_MS) break
            }
            try { Thread.sleep(EVERY_MS) } catch (e: InterruptedException) { break }
        }
        following = false
        if (!hunting) stopSelf()
    }

    private fun huntHere(nm: NotificationManager) {
        val ticker = thread(name = "hunt-count") {
            var shown = ""
            var shownDue = 0L
            while (going && hunting) {
                try { Thread.sleep(1500) } catch (e: InterruptedException) { break }
                if (!LocalHunt.running) continue
                val j = LocalHunt.json(this)
                val text = "${j.optInt("count")} checked · ${j.optString("status")}"
                val left = j.optLong("shinyIn", -1)
                val due = if (left < 0) 0 else System.currentTimeMillis() + left
                if (text != shown || Math.abs(due - shownDue) > 1_500) { shown = text; shownDue = due; nm.notify(ID, progress(text, true, due)) }
            }
        }
        Updater.busy.incrementAndGet() // updating the app would end the hunt
        val end = try { LocalHunt.run(this) } finally { Updater.busy.decrementAndGet() }
        hunting = false
        ticker.interrupt()
        runCatching { ticker.join(1000) }
        if (end != null) alarm(nm, end, LocalHunt.json(this), "It's waiting in RetroArch.")
        if (!following) stopSelf() else nm.notify(ID, progress("Hunting on the TV…"))
    }

    private fun alarm(nm: NotificationManager, end: JSONObject, j: JSONObject, where: String = "It's waiting on the TV.") {
        val title = when (end.optString("kind")) {
            "shiny" -> "✨ ${end.optString("text")}"
            "problem" -> "The shiny hunt stopped"
            else -> return // you stopped it yourself
        }
        val text = if (end.optString("kind") == "shiny") "${end.optString("quality").let { if (it.isBlank()) "" else "$it. " }}After ${j.optInt("count")} checked. $where" else end.optString("text")
        nm.notify(
            ALARM_ID,
            Notification.Builder(this, ALARM).setSmallIcon(R.drawable.ic_stat_tv).setContentTitle(title).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open()).setAutoCancel(true)
                .setCategory(Notification.CATEGORY_ALARM).build(),
        )
    }

    private fun open() = PendingIntent.getActivity(
        this, 21, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** [due]: when A is pressed on the shiny frame; the notification counts down to it by itself. */
    private fun progress(text: String, stop: Boolean = false, due: Long = 0): Notification = Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_tv).setContentTitle("Shiny hunt").setContentText(text)
        .setContentIntent(open()).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(due > 0)
        .apply { if (due > 0) setWhen(due).setUsesChronometer(true).setChronometerCountDown(true) }
        .apply {
            if (!stop) return@apply
            val pi = PendingIntent.getService(this@HuntService, 23, Intent(this@HuntService, HuntService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
            addAction(Notification.Action.Builder(Icon.createWithResource(this@HuntService, R.drawable.ic_stat_tv), "Stop", pi).build())
        }.build()

    override fun onDestroy() {
        going = false
        if (hunting) LocalHunt.action(this, "shinystop", emptyMap())
        runCatching { wifi?.release() }
        runCatching { awake?.release() }
        super.onDestroy()
    }
}
