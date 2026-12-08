package com.piizx.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Dipanggil AlarmManager saat waktu alarm tiba. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
        val isSnooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE, false)
        val alarm = AlarmStore.get(context, id) ?: return

        if (!isSnooze) {
            if (!alarm.enabled) return
            // Alarm berulang setiap hari: jadwalkan kemunculan berikutnya (besok).
            AlarmScheduler.schedule(context, alarm)
        }

        val service = Intent(context, AlarmService::class.java)
            .setAction(AlarmService.ACTION_RING)
            .putExtra(AlarmScheduler.EXTRA_ALARM_ID, id)
        context.startForegroundService(service)
    }
}
