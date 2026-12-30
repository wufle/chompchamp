package au.chompchamp

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Keeps GPS fixes coming to [MainActivity] while a trip is recording or the anchor alarm is on, and the screen is off or
 * another app is in front. Does no work itself; the notification shows it's on. Stopping a trip asks the user to
 * confirm, so it's done in the app: tapping the notification opens it.
 */
class TrackService : Service() {
    /** Held while the anchor alarm is on: with GPS lost no fix wakes the phone, and that's when the alarm has to go off. */
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == SILENCE) {
            onSilence?.invoke() ?: stopSelf()
            return START_NOT_STICKY
        }
        val trip = intent?.getBooleanExtra(TRIP, true) ?: true
        val anchor = intent?.getBooleanExtra(ANCHOR, false) ?: false
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Trip recording and anchor watch", NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(if (trip) R.drawable.ic_my_location else R.drawable.ic_anchor)
            .setContentTitle(if (trip && anchor) "Recording a trip · anchor alarm on" else if (anchor) "Anchor alarm on" else "Recording a trip")
            .setContentText("Tap to open ChompChamp." + if (trip) " To stop, press and hold the red light on the map."
                else " Turn it off with the Anchor button in Fish mode.")
            .setContentIntent(openApp(this))
            .setOngoing(true)
            .build()
        runCatching {
            ServiceCompat.startForeground(this, 1, n,
                if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
        }.onFailure { stopSelf() }
        keepAwake(anchor)
        return START_NOT_STICKY
    }

    @SuppressLint("WakelockTimeout")   // as long as the alarm is on; let go in onDestroy
    private fun keepAwake(on: Boolean) {
        if (on == (awake != null)) return
        if (on) awake = getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "chompchamp:anchor")?.also { it.acquire() }
        else { awake?.release(); awake = null }
    }

    override fun onDestroy() {
        keepAwake(false)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "trip"
        private const val TRIP = "trip"
        private const val ANCHOR = "anchor"
        /** The action of the alarm notification's button. */
        const val SILENCE = "au.chompchamp.SILENCE"
        var onSilence: (() -> Unit)? = null

        fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

        /** Call while the app is on screen: Android doesn't allow starting it from the background. Again to change what it's for. */
        fun start(ctx: Context, trip: Boolean, anchor: Boolean) {
            runCatching {
                ContextCompat.startForegroundService(ctx, Intent(ctx, TrackService::class.java).putExtra(TRIP, trip).putExtra(ANCHOR, anchor))
            }
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, TrackService::class.java)) }
    }
}
