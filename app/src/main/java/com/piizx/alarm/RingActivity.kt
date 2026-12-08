package com.piizx.alarm

import android.animation.Animator
import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast

/** Layar peringatan penuh: berkedip, bergetar, dengan tombol Matikan & Snooze. */
class RingActivity : Activity() {

    private val animators = mutableListOf<Animator>()
    private var alarmId = -1

    private val stoppedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            finish()
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        alarmId = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
        val alarm = AlarmStore.get(this, alarmId)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(48), dp(24), dp(40))
            setBackgroundColor(Color.parseColor("#FF1744"))
        }

        val icon = TextView(this).apply {
            text = "⏰"
            textSize = 72f
            gravity = Gravity.CENTER
        }
        val title = TextView(this).apply {
            text = "ALARM!!!"
            textSize = 46f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
        }
        val clock = TextClock(this).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            textSize = 84f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
        }
        val label = TextView(this).apply {
            text = alarm?.label?.takeIf { it.isNotBlank() } ?: "Waktunya bangun!"
            textSize = 24f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
        }

        val spacer = android.view.View(this)

        val snoozeBtn = pillButton(
            "Snooze ${AlarmService.SNOOZE_MINUTES} menit",
            Color.WHITE,
            Color.BLACK
        ).apply { setOnClickListener { snooze() } }

        val stopBtn = pillButton("MATIKAN ALARM", Color.BLACK, Color.WHITE).apply {
            textSize = 20f
            setOnClickListener { stopAlarm() }
        }

        root.addView(icon, wrap())
        root.addView(title, wrap())
        root.addView(clock, wrap())
        root.addView(label, wrap().apply { topMargin = dp(8) })
        root.addView(spacer, LinearLayout.LayoutParams(0, 0, 1f))
        root.addView(snoozeBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) })
        root.addView(stopBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(72)
        ))

        setContentView(root)
        startAnimations(root, title, clock, icon)

        val filter = IntentFilter(AlarmService.ACTION_STOPPED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stoppedReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stoppedReceiver, filter)
        }
    }

    private fun wrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun startAnimations(
        root: LinearLayout,
        title: TextView,
        clock: TextClock,
        icon: TextView
    ) {
        // Kedip merah <-> kuning, ~2 kali per detik (di bawah batas aman 3 Hz).
        val flash = ValueAnimator.ofObject(
            ArgbEvaluator(),
            Color.parseColor("#FF1744"),
            Color.parseColor("#FFEA00")
        ).apply {
            duration = 250
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { root.setBackgroundColor(it.animatedValue as Int) }
        }

        // Judul bergetar kiri-kanan.
        val shake = ObjectAnimator.ofFloat(title, "translationX", -20f, 20f).apply {
            duration = 60
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }

        // Jam berdenyut membesar-mengecil.
        val pulse = ObjectAnimator.ofPropertyValuesHolder(
            clock,
            PropertyValuesHolder.ofFloat("scaleX", 1f, 1.15f),
            PropertyValuesHolder.ofFloat("scaleY", 1f, 1.15f)
        ).apply {
            duration = 300
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }

        // Ikon berputar goyang.
        val wobble = ObjectAnimator.ofFloat(icon, "rotation", -18f, 18f).apply {
            duration = 120
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }

        for (a in listOf<Animator>(flash, shake, pulse, wobble)) {
            animators.add(a)
            a.start()
        }
    }

    private fun stopAlarm() {
        startService(
            Intent(this, AlarmService::class.java).setAction(AlarmService.ACTION_STOP)
        )
        finish()
    }

    private fun snooze() {
        startService(
            Intent(this, AlarmService::class.java)
                .setAction(AlarmService.ACTION_SNOOZE)
                .putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
        )
        Toast.makeText(
            this,
            "Snooze ${AlarmService.SNOOZE_MINUTES} menit",
            Toast.LENGTH_SHORT
        ).show()
        finish()
    }

    // Tombol kembali dinonaktifkan: alarm harus dimatikan lewat tombol di layar.
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        // sengaja kosong
    }

    override fun onDestroy() {
        for (a in animators) a.cancel()
        animators.clear()
        try {
            unregisterReceiver(stoppedReceiver)
        } catch (e: IllegalArgumentException) {
            // sudah dilepas
        }
        super.onDestroy()
    }
}
