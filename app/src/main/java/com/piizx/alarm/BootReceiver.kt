package com.piizx.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Menjadwalkan ulang alarm aktif setelah perangkat restart atau aplikasi diperbarui. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            AlarmStore.load(context)
                .filter { it.enabled }
                .forEach { AlarmScheduler.schedule(context, it) }
        }
    }
}
