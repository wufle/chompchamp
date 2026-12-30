package au.chompchamp

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat

/**
 * The noise the anchor alarm makes: the phone's alarm sound over and over, vibration, and a notification that shows on the
 * lock screen. All of it counts as an alarm, so it comes through with the screen off, on silent and in Battery Saver.
 */
class AnchorAlarm(private val ctx: Context) {
    private val nm = ctx.getSystemService(NotificationManager::class.java)
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var on = false
    private var said: String? = null
    private var lastPulse = 0L

    /** Is the phone's alarm volume turned right down? */
    val muted get() = ctx.getSystemService(AudioManager::class.java)?.getStreamVolume(AudioManager.STREAM_ALARM) == 0

    /** Start, or keep going: call every few seconds while it should sound. */
    fun sound(title: String, text: String) {
        if (!on) { on = true; closed(false) }
        if (player == null && tone == null) startSound()
        if (said != "$title\n$text") { said = "$title\n$text"; notify(title, text) }
        // Called on every fix too: let the last beep and buzz finish.
        val now = SystemClock.elapsedRealtime()
        if (now - lastPulse < PULSE_MS) return
        lastPulse = now
        tone?.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 2500)
        // Once more each time rather than on repeat: Android can stop a repeating one when the screen goes off.
        @Suppress("DEPRECATION")
        ctx.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 300, 600, 300, 600), -1), attrs)
    }

    fun stop() {
        if (!on) return
        on = false
        said = null
        lastPulse = 0L
        player?.let { p -> runCatching { p.stop() }; p.release() }
        player = null
        tone?.release()
        tone = null
        ctx.getSystemService(Vibrator::class.java)?.cancel()
        nm.cancel(ALARM_ID)
    }

    /** The phone's own alarm sound, or beeps if it has none that plays. */
    private fun startSound() {
        val uri = RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val p = MediaPlayer()
        runCatching {
            p.setAudioAttributes(attrs)
            p.setDataSource(ctx, uri)
            p.isLooping = true
            p.setOnErrorListener { bad, _, _ -> bad.release(); if (player === bad) player = null; if (on) beep(); true }
            p.prepare()
            p.start()
            player = p
        }.onFailure { p.release(); beep() }
    }

    private fun beep() { tone = tone ?: runCatching { ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME) }.getOrNull() }

    private fun channel() = nm.createNotificationChannel(
        // The sound and vibration are ours, so the notification makes none.
        NotificationChannel(CHANNEL, "Anchor alarm", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null); enableVibration(false); lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        })

    private fun builder(title: String, text: String): NotificationCompat.Builder {
        channel()
        return NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_anchor)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(TrackService.openApp(ctx))
    }

    private fun notify(title: String, text: String) {
        val silence = PendingIntent.getService(ctx, 1, Intent(ctx, TrackService::class.java).setAction(TrackService.SILENCE),
            PendingIntent.FLAG_IMMUTABLE)
        runCatching {
            nm.notify(ALARM_ID, builder(title, text).setCategory(NotificationCompat.CATEGORY_ALARM).setOngoing(true)
                .setOnlyAlertOnce(true).addAction(0, "Silence for 10 min", silence).build())
        }
    }

    /** The app is closing with the alarm on, so nothing watches the anchor any more: leave a notice. Or take it away again. */
    fun closed(show: Boolean) {
        if (!show) { nm.cancel(CLOSED_ID); return }
        runCatching {
            nm.notify(CLOSED_ID, builder("Anchor alarm is off", "ChompChamp was closed, so it isn't watching your anchor. Tap to open it again.")
                .setAutoCancel(true).build())
        }
    }

    companion object {
        private const val CHANNEL = "anchor"
        private const val ALARM_ID = 2
        private const val PULSE_MS = 3_000L
        private const val CLOSED_ID = 3
    }
}
