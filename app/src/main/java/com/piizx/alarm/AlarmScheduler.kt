package com.piizx.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.util.Calendar

/** Menjadwalkan alarm lewat AlarmManager.setAlarmClock (tepat waktu, tembus Doze). */
object AlarmScheduler {
    const val EXTRA_ALARM_ID = "alarm_id"
    const val EXTRA_SNOOZE = "is_snooze"
    private const val SNOOZE_REQUEST_OFFSET = 1_000_000

    /** Waktu berikutnya (epoch ms) untuk jam:menit tertentu; selalu di masa depan. */
    fun nextTriggerMillis(hour: Int, minute: Int): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, hour)
        c.set(Calendar.MINUTE, minute)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        if (c.timeInMillis <= System.currentTimeMillis()) {
            c.add(Calendar.DAY_OF_YEAR, 1)
        }
        return c.timeInMillis
    }

    /** Jadwalkan (atau batalkan, bila nonaktif) alarm untuk kemunculan berikutnya. */
    fun schedule(context: Context, alarm: Alarm) {
        if (!alarm.enabled) {
            cancel(context, alarm.id)
            return
        }
        setAt(context, alarm.id, nextTriggerMillis(alarm.hour, alarm.minute), snooze = false)
    }

    fun scheduleSnooze(context: Context, alarmId: Int, minutes: Int) {
        setAt(context, alarmId, System.currentTimeMillis() + minutes * 60_000L, snooze = true)
    }

    fun cancel(context: Context, alarmId: Int) {
        val am = context.getSystemService(AlarmManager::class.java)
        for (snooze in listOf(false, true)) {
            val pi = pendingIntent(context, alarmId, snooze, PendingIntent.FLAG_NO_CREATE)
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        }
    }

    private fun pendingIntent(
        context: Context,
        alarmId: Int,
        snooze: Boolean,
        extraFlags: Int
    ): PendingIntent? {
        val intent = Intent(context, AlarmReceiver::class.java)
            .putExtra(EXTRA_ALARM_ID, alarmId)
            .putExtra(EXTRA_SNOOZE, snooze)
        val requestCode = if (snooze) alarmId + SNOOZE_REQUEST_OFFSET else alarmId
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            extraFlags or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun setAt(context: Context, alarmId: Int, triggerAt: Long, snooze: Boolean) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pendingIntent(context, alarmId, snooze, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        val showIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showIntent), pi)
        } catch (e: SecurityException) {
            // Izin alarm tepat belum diberikan: pakai cadangan (bisa meleset beberapa menit).
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }
}
