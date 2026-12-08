package com.piizx.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.Locale

/**
 * Foreground service yang membunyikan SFX keras + getar terus-menerus
 * sampai pengguna menekan "Matikan" atau "Snooze".
 */
class AlarmService : Service() {

    companion object {
        const val ACTION_RING = "com.piizx.alarm.RING"
        const val ACTION_STOP = "com.piizx.alarm.STOP"
        const val ACTION_SNOOZE = "com.piizx.alarm.SNOOZE"
        const val ACTION_STOPPED = "com.piizx.alarm.STOPPED"
        const val CHANNEL_ID = "piizx_alarm_ring"
        const val NOTIF_ID = 7001
        const val SNOOZE_MINUTES = 5
    }

    private var siren: SirenPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var originalVolume = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1) ?: -1
        when (intent?.action) {
            ACTION_STOP -> shutdown()
            ACTION_SNOOZE -> {
                if (id >= 0) AlarmScheduler.scheduleSnooze(this, id, SNOOZE_MINUTES)
                shutdown()
            }
            else -> startRinging(id)
        }
        return START_NOT_STICKY
    }

    private fun startRinging(id: Int) {
        val alarm = AlarmStore.get(this, id)
        createChannel()

        // Wajib segera masuk foreground setelah startForegroundService().
        val notification = buildNotification(alarm, id)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }

        if (alarm == null) {
            shutdown()
            return
        }

        stopMedia()
        acquireWakeLock()
        maxOutAlarmVolume()
        siren = SirenPlayer(alarm.sound).also { it.start() }
        startVibration()
    }

    private fun shutdown() {
        stopMedia()
        stopForeground(STOP_FOREGROUND_REMOVE)
        sendBroadcast(Intent(ACTION_STOPPED).setPackage(packageName))
        stopSelf()
    }

    private fun stopMedia() {
        siren?.stop()
        siren = null
        vibrator?.cancel()
        vibrator = null
        restoreVolume()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PiiZxAlarm:ring").apply {
            acquire(10 * 60 * 1000L)
        }
    }

    private fun maxOutAlarmVolume() {
        try {
            val am = getSystemService(AudioManager::class.java)
            originalVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(
                AudioManager.STREAM_ALARM,
                am.getStreamMaxVolume(AudioManager.STREAM_ALARM),
                0
            )
        } catch (e: Exception) {
            originalVolume = -1
        }
    }

    private fun restoreVolume() {
        if (originalVolume < 0) return
        try {
            getSystemService(AudioManager::class.java)
                .setStreamVolume(AudioManager.STREAM_ALARM, originalVolume, 0)
        } catch (e: Exception) {
            // abaikan
        }
        originalVolume = -1
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            getSystemService(Vibrator::class.java)
        }
        if (v == null || !v.hasVibrator()) return
        vibrator = v
        val pattern = longArrayOf(0, 700, 150, 700, 150, 1400, 400)
        val effect = VibrationEffect.createWaveform(pattern, 0) // 0 = ulang terus
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        v.vibrate(effect, attrs)
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Alarm berbunyi",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifikasi saat alarm sedang berbunyi"
                setSound(null, null) // suara dibuat sendiri oleh SirenPlayer
                enableVibration(false) // getar diatur sendiri
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(alarm: Alarm?, id: Int): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        val ringIntent = Intent(this, RingActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(AlarmScheduler.EXTRA_ALARM_ID, id)
        val openPi = PendingIntent.getActivity(this, 10, ringIntent, flags)

        val stopPi = PendingIntent.getService(
            this, 11,
            Intent(this, AlarmService::class.java).setAction(ACTION_STOP),
            flags
        )
        val snoozePi = PendingIntent.getService(
            this, 12,
            Intent(this, AlarmService::class.java)
                .setAction(ACTION_SNOOZE)
                .putExtra(AlarmScheduler.EXTRA_ALARM_ID, id),
            flags
        )

        val title = alarm?.label?.takeIf { it.isNotBlank() } ?: "Alarm"
        val timeText = alarm?.let {
            String.format(Locale.getDefault(), "%02d:%02d", it.hour, it.minute)
        } ?: ""

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            "Matikan",
            stopPi
        ).build()
        val snoozeAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_pause),
            "Snooze $SNOOZE_MINUTES mnt",
            snoozePi
        ).build()

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("⏰ $title")
            .setContentText("Alarm $timeText berbunyi")
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(openPi)
            .setFullScreenIntent(openPi, true)
            .addAction(stopAction)
            .addAction(snoozeAction)
            .build()
    }

    override fun onDestroy() {
        stopMedia()
        super.onDestroy()
    }
}
