package com.piizx.alarm

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Sintesis SFX keras secara real-time (tanpa file audio) lewat AudioTrack.
 * Berputar terus sampai stop() dipanggil.
 *
 * Pola:
 *  0 = Sirene Polisi     (sapuan frekuensi naik-turun)
 *  1 = Klakson Ganda     (dua nada sumbang, putus-putus)
 *  2 = Pekik Melengking  (loncat cepat 2,6 kHz <-> 3,4 kHz)
 *  3 = Alarm Darurat     (sapuan gergaji cepat + denyut)
 */
class SirenPlayer(private val pattern: Int) {

    @Volatile
    private var running = false

    fun start() {
        if (running) return
        running = true
        Thread { playLoop() }.also {
            it.name = "PiiZxSiren"
            it.priority = Thread.MAX_PRIORITY
            it.start()
        }
    }

    fun stop() {
        running = false
    }

    private fun playLoop() {
        val sampleRate = 44100
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            running = false
            return
        }

        val track: AudioTrack = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, 8192))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            running = false
            return
        }

        val twoPi = 2.0 * PI
        val chunk = ShortArray(2048)
        var n = 0L
        var p1 = 0.0
        var p2 = 0.0

        try {
            track.play()
            while (running) {
                for (i in chunk.indices) {
                    val t = n.toDouble() / sampleRate

                    val v: Double = when (pattern) {
                        0 -> {
                            val x = (t % 1.2) / 1.2
                            val tri = if (x < 0.5) x * 2.0 else (1.0 - x) * 2.0
                            val f = 650.0 + 900.0 * tri
                            p1 += twoPi * f / sampleRate
                            if (p1 > twoPi) p1 -= twoPi
                            tanh(3.0 * sin(p1))
                        }
                        1 -> {
                            val gateOn = (t % 0.4) < 0.3
                            p1 += twoPi * 420.0 / sampleRate
                            p2 += twoPi * 530.0 / sampleRate
                            if (p1 > twoPi) p1 -= twoPi
                            if (p2 > twoPi) p2 -= twoPi
                            val s = tanh(3.0 * (sin(p1) + sin(p2)) * 0.5)
                            if (gateOn) s else 0.0
                        }
                        2 -> {
                            val high = ((t / 0.08).toLong() and 1L) == 0L
                            val f = if (high) 2600.0 else 3400.0
                            p1 += twoPi * f / sampleRate
                            if (p1 > twoPi) p1 -= twoPi
                            tanh(4.0 * sin(p1))
                        }
                        else -> {
                            val x = (t * 4.0) % 1.0
                            val f = 800.0 + 2000.0 * x
                            p1 += twoPi * f / sampleRate
                            if (p1 > twoPi) p1 -= twoPi
                            val saw = (p1 / twoPi) * 2.0 - 1.0
                            val pulse = if (((t * 8.0) % 1.0) < 0.85) 1.0 else 0.35
                            tanh(2.0 * saw) * pulse
                        }
                    }

                    chunk[i] = (v * 0.95 * Short.MAX_VALUE).toInt().toShort()
                    n++
                }
                track.write(chunk, 0, chunk.size)
            }
        } finally {
            try {
                track.stop()
            } catch (e: Exception) {
                // abaikan
            }
            track.release()
        }
    }
}
