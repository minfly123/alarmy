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
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/**
 * Layar alarm penuh. Tombol "Matikan" dan "Snooze" sama-sama meminta pengguna
 * mengetik ulang kode acak 5 karakter. Kode salah = alarm tetap berbunyi.
 * Mematikan alarm dalam <= 2 menit menjaga streak; setelah berhasil ditampilkan
 * durasi dan status streak.
 */
class RingActivity : Activity() {

    companion object {
        const val EXTRA_REQUEST = "ring_request"
        const val REQ_STOP = "stop"
        const val REQ_SNOOZE = "snooze"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val animators = mutableListOf<Animator>()
    private var alarmId = -1
    private var pendingAction = REQ_STOP
    private var done = false
    private var showingResult = false

    private lateinit var scroll: ScrollView
    private lateinit var icon: TextView
    private lateinit var titleView: TextView
    private lateinit var clock: TextClock
    private lateinit var label: TextView
    private lateinit var streakInfo: TextView
    private lateinit var mainPanel: LinearLayout
    private lateinit var challengePanel: LinearLayout
    private lateinit var resultPanel: LinearLayout
    private lateinit var instruction: TextView
    private lateinit var codeView: TextView
    private lateinit var input: EditText
    private lateinit var errorView: TextView
    private lateinit var confirmBtn: Button
    private lateinit var resultDuration: TextView
    private lateinit var resultStreak: TextView
    private lateinit var resultBest: TextView

    // Hanya huruf A-Z dan angka 0-9, otomatis kapital.
    private val codeFilter = InputFilter { src, start, end, _, _, _ ->
        val sb = StringBuilder()
        for (i in start until end) {
            val c = src[i].uppercaseChar()
            if ((c in 'A'..'Z') || (c in '0'..'9')) sb.append(c)
        }
        sb.toString()
    }

    private val stoppedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Saat hasil streak sedang ditampilkan, layar ditutup lewat tombol "Tutup".
            if (!showingResult) finish()
        }
    }

    // Memperbarui info streak + sisa waktu tantangan 2 menit setiap detik.
    private val tick = object : Runnable {
        override fun run() {
            updateStreakInfo()
            handler.postDelayed(this, 1000L)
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
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        alarmId = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
        val alarm = AlarmStore.get(this, alarmId)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(40), dp(24), dp(32))
        }

        icon = TextView(this).apply {
            text = "\u23F0"
            textSize = 72f
            gravity = Gravity.CENTER
        }
        titleView = TextView(this).apply {
            text = "ALARM!!!"
            textSize = 46f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
        }
        clock = TextClock(this).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            textSize = 84f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
        }
        label = TextView(this).apply {
            text = alarm?.label?.takeIf { it.isNotBlank() } ?: "Waktunya bangun!"
            textSize = 24f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
        }
        streakInfo = TextView(this).apply {
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
        }
        val spacer = View(this)

        // ---- Panel utama: dua tombol (keduanya meminta kode) ----
        val snoozeBtn = pillButton(
            "Snooze ${AlarmService.SNOOZE_MINUTES} menit",
            Color.WHITE,
            Color.BLACK
        ).apply { setOnClickListener { openChallenge(REQ_SNOOZE) } }

        val stopBtn = pillButton("MATIKAN ALARM", Color.BLACK, Color.WHITE).apply {
            textSize = 20f
            setOnClickListener { openChallenge(REQ_STOP) }
        }

        mainPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(snoozeBtn, fullWidth(WRAP).apply { bottomMargin = dp(14) })
            addView(stopBtn, fullWidth(dp(72)))
        }

        // ---- Panel kode: tampil setelah salah satu tombol diketuk ----
        instruction = TextView(this).apply {
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
        }
        codeView = TextView(this).apply {
            textSize = 44f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            letterSpacing = 0.25f
            background = roundedBg(Color.WHITE, dp(16).toFloat())
            setPadding(dp(16), dp(18), dp(16), dp(18))
        }
        input = EditText(this).apply {
            hint = "Ketik ulang kode di atas"
            setHintTextColor(Color.parseColor("#777777"))
            setTextColor(Color.BLACK)
            textSize = 28f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = roundedBg(Color.WHITE, dp(16).toFloat(), Color.BLACK, dp(3))
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_DONE
            filters = arrayOf(codeFilter, InputFilter.LengthFilter(5))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    submit()
                    true
                } else {
                    false
                }
            }
        }
        errorView = TextView(this).apply {
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = roundedBg(Color.BLACK, dp(12).toFloat())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            visibility = View.GONE
        }
        confirmBtn = pillButton("", Color.BLACK, Color.WHITE).apply {
            textSize = 20f
            setOnClickListener { submit() }
        }
        val backBtn = pillButton("Kembali", Color.WHITE, Color.BLACK)
            .apply { setOnClickListener { closeChallenge() } }

        challengePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(instruction, fullWidth(WRAP).apply { bottomMargin = dp(12) })
            addView(codeView, fullWidth(WRAP))
            addView(input, fullWidth(dp(68)).apply { topMargin = dp(14) })
            addView(errorView, fullWidth(WRAP).apply { topMargin = dp(10) })
            addView(confirmBtn, fullWidth(dp(68)).apply { topMargin = dp(14) })
            addView(backBtn, fullWidth(WRAP).apply { topMargin = dp(10) })
        }

        // ---- Panel hasil: tampil setelah alarm berhasil dimatikan ----
        val resultTitle = TextView(this).apply {
            text = "\u2714 Alarm dimatikan"
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        resultDuration = TextView(this).apply {
            textSize = 20f
            setTextColor(Color.parseColor("#9AA0A6"))
            gravity = Gravity.CENTER
        }
        resultStreak = TextView(this).apply {
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.1f)
        }
        resultBest = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.parseColor("#9AA0A6"))
            gravity = Gravity.CENTER
        }
        val closeBtn = pillButton("Tutup", Color.parseColor("#FF1744"), Color.WHITE)
            .apply { setOnClickListener { finish() } }

        resultPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
            addView(resultTitle, fullWidth(WRAP))
            addView(resultDuration, fullWidth(WRAP).apply { topMargin = dp(24) })
            addView(resultStreak, fullWidth(WRAP).apply { topMargin = dp(14) })
            addView(resultBest, fullWidth(WRAP).apply { topMargin = dp(10) })
            addView(closeBtn, fullWidth(dp(64)).apply { topMargin = dp(32) })
        }

        root.addView(icon, wrap())
        root.addView(titleView, wrap())
        root.addView(clock, wrap())
        root.addView(label, wrap().apply { topMargin = dp(8) })
        root.addView(streakInfo, wrap().apply { topMargin = dp(14) })
        root.addView(resultPanel, fullWidth(WRAP).apply { topMargin = dp(60) })
        root.addView(spacer, LinearLayout.LayoutParams(0, 0, 1f))
        root.addView(mainPanel, fullWidth(WRAP))
        root.addView(challengePanel, fullWidth(WRAP))

        scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.parseColor("#FF1744"))
            addView(
                root,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        setContentView(scroll)
        startAnimations(titleView)
        handler.post(tick)

        val filter = IntentFilter(AlarmService.ACTION_STOPPED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stoppedReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stoppedReceiver, filter)
        }

        handleRequest(intent.getStringExtra(EXTRA_REQUEST))
    }

    // Tombol notifikasi (Matikan / Snooze) membuka layar ini lewat sini.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        alarmId = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
        handleRequest(intent.getStringExtra(EXTRA_REQUEST))
    }

    private fun handleRequest(request: String?) {
        if (request != null && (request == REQ_STOP || request == REQ_SNOOZE)) {
            openChallenge(request)
        }
    }

    private val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

    private fun wrap() = LinearLayout.LayoutParams(WRAP, WRAP)

    private fun fullWidth(height: Int) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height)

    private fun updateStreakInfo() {
        val streak = StreakStore.activeStreak(this)
        val fire = "\uD83D\uDD25"
        val start = AlarmService.alarmStartTimeMillis
        if (start <= 0L) {
            streakInfo.text = "$fire Streak $streak hari"
            return
        }
        val remainSec = (StreakStore.LIMIT_MS - (System.currentTimeMillis() - start)) / 1000L
        streakInfo.text = if (remainSec > 0L) {
            String.format(
                Locale.getDefault(),
                "%s Streak %d hari \u2022 sisa waktu %d:%02d",
                fire, streak, remainSec / 60, remainSec % 60
            )
        } else {
            "$fire Waktu 2 menit habis \u2014 streak akan di-reset"
        }
    }

    private fun openChallenge(request: String) {
        if (showingResult) return
        val code = AlarmService.currentCode
        if (code == null) {
            finish() // alarm sudah tidak berbunyi
            return
        }
        pendingAction = request
        val snooze = request == REQ_SNOOZE
        instruction.text =
            if (snooze) "Ketik kode ini untuk SNOOZE:" else "Ketik kode ini untuk MEMATIKAN alarm:"
        codeView.text = code
        confirmBtn.text = if (snooze) "Konfirmasi Snooze" else "MATIKAN ALARM"
        errorView.visibility = View.GONE
        input.setText("")

        icon.visibility = View.GONE
        clock.visibility = View.GONE
        label.visibility = View.GONE
        mainPanel.visibility = View.GONE
        challengePanel.visibility = View.VISIBLE

        input.requestFocus()
        input.post {
            getSystemService(InputMethodManager::class.java)
                ?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun closeChallenge() {
        getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(input.windowToken, 0)
        challengePanel.visibility = View.GONE
        mainPanel.visibility = View.VISIBLE
        icon.visibility = View.VISIBLE
        clock.visibility = View.VISIBLE
        label.visibility = View.VISIBLE
    }

    private fun submit() {
        if (done) return
        val expected = AlarmService.currentCode
        if (expected == null) {
            finish()
            return
        }
        val typed = input.text.toString().trim().uppercase(Locale.ROOT)
        if (typed != expected) {
            errorView.text = "Kode salah! Alarm tetap berbunyi. Coba lagi."
            errorView.visibility = View.VISIBLE
            input.setText("")
            ObjectAnimator.ofFloat(input, "translationX", 0f, -24f, 24f, -16f, 16f, 0f)
                .apply { duration = 350 }
                .start()
            return
        }

        done = true
        if (pendingAction == REQ_SNOOZE) {
            // Snooze bukan keberhasilan: streak tidak dihitung.
            startService(
                Intent(this, AlarmService::class.java)
                    .setAction(AlarmService.ACTION_SNOOZE)
                    .putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                    .putExtra(AlarmService.EXTRA_CODE, typed)
            )
            Toast.makeText(
                this,
                "Snooze ${AlarmService.SNOOZE_MINUTES} menit",
                Toast.LENGTH_SHORT
            ).show()
            finish()
            return
        }

        // Matikan alarm: hitung durasi sejak alarm mulai berbunyi, lalu perbarui streak.
        val start = AlarmService.alarmStartTimeMillis
        val result = if (start > 0L) {
            StreakStore.recordSuccess(this, start, System.currentTimeMillis())
        } else {
            null
        }
        showingResult = true // sebelum service mengirim siaran "berhenti"
        startService(
            Intent(this, AlarmService::class.java)
                .setAction(AlarmService.ACTION_STOP)
                .putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                .putExtra(AlarmService.EXTRA_CODE, typed)
        )
        showResult(result)
    }

    private fun showResult(r: StreakStore.Result?) {
        showingResult = true
        handler.removeCallbacks(tick)
        for (a in animators) a.cancel()
        animators.clear()
        getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(input.windowToken, 0)

        scroll.setBackgroundColor(Color.parseColor("#0F1115"))
        for (v in listOf<View>(icon, titleView, clock, label, streakInfo, mainPanel, challengePanel)) {
            v.visibility = View.GONE
        }

        if (r != null) {
            val seconds = Math.round(r.durationMs / 1000.0)
            resultDuration.text = "Waktu mematikan: $seconds detik"

            val fire = "\uD83D\uDD25"
            val (line, good) = when (r.outcome) {
                StreakStore.Outcome.INCREASED ->
                    Pair("$fire Streak naik menjadi ${r.streak} hari", true)
                StreakStore.Outcome.STARTED ->
                    Pair("$fire Streak dimulai: ${r.streak} hari", true)
                StreakStore.Outcome.ALREADY_TODAY ->
                    Pair("$fire Streak hari ini sudah tercatat (${r.streak} hari)", true)
                StreakStore.Outcome.TOO_SLOW ->
                    Pair("Lebih dari 2 menit \u2014 streak di-reset ke 0", false)
                StreakStore.Outcome.CLOCK_GUARD ->
                    Pair("Jam perangkat tidak wajar \u2014 streak tidak diubah", false)
            }
            resultStreak.text = line
            resultStreak.setTextColor(if (good) Color.WHITE else Color.parseColor("#FF5252"))
            resultBest.text = "Streak terbaik: ${r.best} hari"
            resultDuration.visibility = View.VISIBLE
            resultStreak.visibility = View.VISIBLE
            resultBest.visibility = View.VISIBLE
        } else {
            resultDuration.visibility = View.GONE
            resultStreak.visibility = View.GONE
            resultBest.visibility = View.GONE
        }

        resultPanel.visibility = View.VISIBLE
        handler.postDelayed({ finish() }, 15_000L) // tutup otomatis
    }

    private fun startAnimations(title: TextView) {
        // Kedip merah <-> kuning, ~2 kali per detik (di bawah batas aman 3 Hz).
        val flash = ValueAnimator.ofObject(
            ArgbEvaluator(),
            Color.parseColor("#FF1744"),
            Color.parseColor("#FFEA00")
        ).apply {
            duration = 250
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { scroll.setBackgroundColor(it.animatedValue as Int) }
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

        // Ikon goyang.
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

    // Tombol kembali tidak bisa menutup layar alarm; hanya menutup panel kode / hasil.
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (showingResult) {
            finish()
        } else if (challengePanel.visibility == View.VISIBLE) {
            closeChallenge()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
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
