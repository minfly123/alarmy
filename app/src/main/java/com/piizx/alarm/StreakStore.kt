package com.piizx.alarm

import android.content.Context
import java.util.TimeZone

/**
 * Penyimpanan lokal streak "Tantangan 2 Menit" (SharedPreferences).
 *
 * Aturan:
 *  - Alarm dimatikan dengan kode benar dalam <= 2 menit sejak mulai berbunyi = sukses.
 *  - Streak hanya bertambah maksimal +1 per hari, dan hanya bila terakhir sukses adalah kemarin.
 *  - Belum pernah sukses atau terlewat >= 1 hari penuh: mulai dari 1.
 *  - Dimatikan > 2 menit: alarm tetap mati, tetapi streak di-reset ke 0.
 *  - Jam perangkat mundur drastis: streak tidak diubah (penjagaan ringan lewat lastClockMs).
 */
object StreakStore {
    const val LIMIT_MS = 120_000L

    private const val PREFS = "piizx_streak"
    private const val KEY_CURRENT = "currentStreak"
    private const val KEY_BEST = "bestStreak"
    private const val KEY_LAST_DAY = "lastSuccessDay"
    private const val KEY_LAST_CLOCK = "lastClockMs"

    private const val NO_DAY = -1L
    private const val DAY_MS = 86_400_000L
    private const val CLOCK_BACK_TOLERANCE_MS = 60 * 60 * 1000L // mundur > 1 jam dianggap drastis

    enum class Outcome { INCREASED, STARTED, ALREADY_TODAY, TOO_SLOW, CLOCK_GUARD }

    data class Result(
        val durationMs: Long,
        val outcome: Outcome,
        val streak: Int,
        val best: Int
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Nomor hari (zona waktu lokal) sejak epoch. */
    private fun dayOf(ms: Long): Long {
        val offset = TimeZone.getDefault().getOffset(ms)
        return Math.floorDiv(ms + offset, DAY_MS)
    }

    /** Dipanggil saat kode benar dimasukkan untuk MEMATIKAN alarm (bukan snooze). */
    @Synchronized
    fun recordSuccess(context: Context, startMs: Long, nowMs: Long): Result {
        val p = prefs(context)
        var current = p.getInt(KEY_CURRENT, 0)
        var best = p.getInt(KEY_BEST, 0)
        var lastDay = p.getLong(KEY_LAST_DAY, NO_DAY)
        val lastClock = p.getLong(KEY_LAST_CLOCK, 0L)

        val duration = nowMs - startMs
        val today = dayOf(nowMs)

        // Penjagaan jam: jam perangkat mundur drastis -> jangan ubah streak sama sekali.
        if (duration < 0L || nowMs < lastClock - CLOCK_BACK_TOLERANCE_MS) {
            return Result(maxOf(duration, 0L), Outcome.CLOCK_GUARD, current, best)
        }

        val outcome: Outcome
        if (duration > LIMIT_MS) {
            current = 0
            lastDay = NO_DAY
            outcome = Outcome.TOO_SLOW
        } else if (lastDay == today) {
            outcome = Outcome.ALREADY_TODAY // sudah sukses hari ini: tidak menambah
        } else if (lastDay == today - 1) {
            current += 1
            lastDay = today
            outcome = Outcome.INCREASED
        } else {
            current = 1 // belum pernah sukses atau terlewat >= 1 hari penuh
            lastDay = today
            outcome = Outcome.STARTED
        }
        if (current > best) best = current

        p.edit()
            .putInt(KEY_CURRENT, current)
            .putInt(KEY_BEST, best)
            .putLong(KEY_LAST_DAY, lastDay)
            .putLong(KEY_LAST_CLOCK, maxOf(lastClock, nowMs))
            .apply()

        return Result(duration, outcome, current, best)
    }

    /** Streak untuk ditampilkan: 0 bila sudah terlewat lebih dari sehari tanpa sukses. */
    fun activeStreak(context: Context): Int {
        val p = prefs(context)
        val lastDay = p.getLong(KEY_LAST_DAY, NO_DAY)
        if (lastDay == NO_DAY) return 0
        val today = dayOf(System.currentTimeMillis())
        return if (lastDay >= today - 1) p.getInt(KEY_CURRENT, 0) else 0
    }

    fun bestStreak(context: Context): Int = prefs(context).getInt(KEY_BEST, 0)
}
