package com.piizx.alarm

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextClock
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import java.util.Locale

/** Dashboard: jam digital real-time, daftar alarm, tombol "+" dan tombol "!" (lisensi). */
class MainActivity : Activity() {

    companion object {
        private var promptedExactAlarm = false
        private const val REQ_NOTIF = 101
    }

    private lateinit var listContainer: LinearLayout
    private lateinit var emptyView: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var previewPlayer: SirenPlayer? = null

    private val cardColor = Color.parseColor("#1B1F27")
    private val accent = Color.parseColor("#FF1744")
    private val muted = Color.parseColor("#9AA0A6")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        requestNotificationPermission()
    }

    override fun onResume() {
        super.onResume()
        refreshList()
        checkExactAlarmPermission()
    }

    override fun onDestroy() {
        stopPreview()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ UI

    private fun buildUi(): View {
        val root = FrameLayout(this)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), 0)
        }

        // Baris atas: judul + tombol "!" di pojok kanan atas.
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appTitle = TextView(this).apply {
            text = "PiiZx Alarm"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val infoBtn = TextView(this).apply {
            text = "!"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            contentDescription = "Lisensi & Info Aplikasi"
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(2), Color.WHITE)
            }
            setOnClickListener { startActivity(Intent(this@MainActivity, LicenseActivity::class.java)) }
        }
        topBar.addView(appTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(infoBtn, LinearLayout.LayoutParams(dp(40), dp(40)))
        column.addView(topBar)

        // Jam digital real-time.
        val clock = TextClock(this).apply {
            format24Hour = "HH:mm:ss"
            format12Hour = "HH:mm:ss"
            textSize = 58f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        column.addView(clock, matchWrap(top = 24))

        val date = TextClock(this).apply {
            format24Hour = "EEEE, d MMMM yyyy"
            format12Hour = "EEEE, d MMMM yyyy"
            textSize = 15f
            setTextColor(muted)
            gravity = Gravity.CENTER
        }
        column.addView(date, matchWrap(top = 0))

        val sectionTitle = TextView(this).apply {
            text = "Alarm Saya"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        column.addView(sectionTitle, matchWrap(top = 28))

        // Daftar alarm.
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(120)) // ruang agar tombol "+" tidak menutupi item
        }
        emptyView = TextView(this).apply {
            text = "Belum ada alarm.\nKetuk tombol + untuk menambahkan."
            textSize = 15f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(40), 0, dp(40))
        }
        listContainer.addView(emptyView)

        val scroll = ScrollView(this).apply { addView(listContainer) }
        column.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        root.addView(column, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        // Tombol "+" di bagian bawah layar.
        val fab = TextView(this).apply {
            text = "+"
            textSize = 36f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            contentDescription = "Tambah alarm"
            elevation = dp(8).toFloat()
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(accent)
            }
            setOnClickListener { showAddDialog() }
        }
        root.addView(fab, FrameLayout.LayoutParams(dp(68), dp(68)).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(28)
        })

        return root
    }

    private fun matchWrap(top: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }

    // ------------------------------------------------------------ Daftar

    private fun refreshList() {
        listContainer.removeAllViews()
        val alarms = AlarmStore.load(this)
        if (alarms.isEmpty()) {
            listContainer.addView(emptyView)
            return
        }
        for (alarm in alarms) {
            listContainer.addView(buildRow(alarm), matchWrap(top = 10))
        }
    }

    private fun buildRow(alarm: Alarm): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(cardColor, dp(16).toFloat())
            setPadding(dp(18), dp(14), dp(10), dp(14))
        }

        val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val timeView = TextView(this).apply {
            text = String.format(Locale.getDefault(), "%02d:%02d", alarm.hour, alarm.minute)
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (alarm.enabled) Color.WHITE else Color.parseColor("#5F6368"))
        }
        val subtitle = buildString {
            if (alarm.label.isNotBlank()) append(alarm.label).append(" • ")
            append(Sounds.name(alarm.sound))
        }
        val subView = TextView(this).apply {
            text = subtitle
            textSize = 13f
            setTextColor(muted)
        }
        textCol.addView(timeView)
        textCol.addView(subView)

        val toggle = Switch(this).apply {
            isChecked = alarm.enabled
            setOnCheckedChangeListener { _, checked ->
                val updated = AlarmStore.setEnabled(this@MainActivity, alarm.id, checked)
                if (updated != null) {
                    AlarmScheduler.schedule(this@MainActivity, updated)
                    if (checked) {
                        Toast.makeText(
                            this@MainActivity,
                            remainingText(updated.hour, updated.minute),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                refreshList()
            }
        }

        val delete = TextView(this).apply {
            text = "✕"
            textSize = 20f
            setTextColor(Color.parseColor("#FF5252"))
            contentDescription = "Hapus alarm"
            setPadding(dp(16), dp(8), dp(12), dp(8))
            setOnClickListener { confirmDelete(alarm) }
        }

        row.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(toggle)
        row.addView(delete)
        return row
    }

    private fun confirmDelete(alarm: Alarm) {
        val time = String.format(Locale.getDefault(), "%02d:%02d", alarm.hour, alarm.minute)
        AlertDialog.Builder(this)
            .setMessage("Hapus alarm $time?")
            .setPositiveButton("Hapus") { _, _ ->
                AlarmScheduler.cancel(this, alarm.id)
                AlarmStore.remove(this, alarm.id)
                refreshList()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // --------------------------------------------------- Dialog tambah alarm

    private fun showAddDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_add_alarm, null)
        val picker = view.findViewById<TimePicker>(R.id.time_picker)
        val labelEdit = view.findViewById<EditText>(R.id.edit_label)
        val spinner = view.findViewById<Spinner>(R.id.spinner_sound)
        val previewBtn = view.findViewById<Button>(R.id.btn_preview)

        picker.setIs24HourView(true)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            Sounds.NAMES
        )

        previewBtn.setOnClickListener {
            stopPreview()
            val player = SirenPlayer(spinner.selectedItemPosition)
            previewPlayer = player
            player.start()
            handler.postDelayed({ stopPreview() }, 2000)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Alarm Baru")
            .setView(view)
            .setPositiveButton("Simpan") { _, _ ->
                val alarm = AlarmStore.add(
                    this,
                    picker.hour,
                    picker.minute,
                    labelEdit.text.toString().trim(),
                    spinner.selectedItemPosition
                )
                AlarmScheduler.schedule(this, alarm)
                Toast.makeText(this, remainingText(alarm.hour, alarm.minute), Toast.LENGTH_LONG).show()
                refreshList()
            }
            .setNegativeButton("Batal", null)
            .create()
        dialog.setOnDismissListener { stopPreview() }
        dialog.show()
    }

    private fun stopPreview() {
        handler.removeCallbacksAndMessages(null)
        previewPlayer?.stop()
        previewPlayer = null
    }

    private fun remainingText(hour: Int, minute: Int): String {
        val diffMs = AlarmScheduler.nextTriggerMillis(hour, minute) - System.currentTimeMillis()
        val totalMin = ((diffMs + 59_999L) / 60_000L).toInt()
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h > 0) "Alarm berbunyi dalam $h jam $m menit" else "Alarm berbunyi dalam $m menit"
    }

    // ------------------------------------------------------------- Izin

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
    }

    private fun checkExactAlarmPermission() {
        if (promptedExactAlarm || Build.VERSION.SDK_INT < 31) return
        val am = getSystemService(AlarmManager::class.java)
        if (am.canScheduleExactAlarms()) return
        promptedExactAlarm = true
        AlertDialog.Builder(this)
            .setTitle("Izin diperlukan")
            .setMessage("Agar alarm berbunyi tepat waktu, izinkan \"Alarm & pengingat\" untuk aplikasi ini.")
            .setPositiveButton("Buka Pengaturan") { _, _ ->
                startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:$packageName")
                    )
                )
            }
            .setNegativeButton("Nanti", null)
            .show()
    }
}
