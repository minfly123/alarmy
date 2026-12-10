package com.piizx.alarm

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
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

/**
 * Dashboard: jam digital real-time, daftar alarm, tombol "+" dan tombol "!" (lisensi).
 * Sebelum dashboard bisa dipakai, pengguna WAJIB mengaktifkan:
 *  1. izin latar belakang tanpa pembatasan baterai,
 *  2. izin aktivitas latar belakang / mulai otomatis (pengaturan khusus merek ponsel),
 *  3. izin tampil di atas aplikasi lain.
 */
class MainActivity : Activity() {

    companion object {
        private const val REQ_NOTIF = 101
        private const val PREFS = "piizx_prefs"
        private const val KEY_BG_CONFIRMED = "bg_activity_confirmed"

        // Izin tambahan (tidak wajib) yang dijawab "Nanti" pada sesi ini.
        private val skippedSteps = mutableSetOf<String>()
    }

    private class GateRow(
        val view: View,
        val status: TextView,
        val button: Button,
        val confirm: Button?
    )

    private lateinit var dashboard: View
    private lateinit var gate: View
    private lateinit var rowBattery: GateRow
    private lateinit var rowBackground: GateRow
    private lateinit var rowOverlay: GateRow

    private lateinit var listContainer: LinearLayout
    private lateinit var emptyView: TextView
    private lateinit var streakView: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var previewPlayer: SirenPlayer? = null
    private var permissionDialog: AlertDialog? = null

    private val cardColor = Color.parseColor("#1B1F27")
    private val accent = Color.parseColor("#FF1744")
    private val muted = Color.parseColor("#9AA0A6")
    private val okColor = Color.parseColor("#00E676")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        refreshList()
        refreshStreak()
        updateGate()
    }

    override fun onDestroy() {
        permissionDialog?.dismiss()
        permissionDialog = null
        stopPreview()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ UI

    private fun buildUi(): View {
        val root = FrameLayout(this)
        dashboard = buildDashboard()
        gate = buildGate()
        root.addView(dashboard, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        root.addView(gate, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        dashboard.visibility = View.GONE // tampil hanya setelah semua izin wajib aktif
        return root
    }

    private fun buildDashboard(): View {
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

        // Indikator streak (tantangan mematikan alarm <= 2 menit).
        streakView = TextView(this).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = roundedBg(cardColor, dp(20).toFloat())
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        column.addView(streakView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(14)
        })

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

    // ---------------------------------------------- Layar izin wajib (gate)

    private fun buildGate(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(40), dp(20), dp(32))
        }

        column.addView(TextView(this).apply {
            text = "\u26A0\uFE0F Izin Wajib"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        column.addView(TextView(this).apply {
            text = "Aktifkan ketiga izin di bawah agar alarm berbunyi tepat waktu dan layar alarm " +
                "tampil penuh. Aplikasi baru bisa dipakai setelah semuanya aktif."
            textSize = 15f
            setTextColor(muted)
            setLineSpacing(0f, 1.15f)
        }, matchWrap(top = 8))

        rowBattery = buildGateRow(
            "Tanpa pembatasan baterai",
            "Pilih \"Izinkan\" pada dialog yang muncul. Pengaturan baterai aplikasi menjadi " +
                "\"Tidak dibatasi\" agar alarm tidak dimatikan sistem.",
            { requestBatteryUnrestricted() }
        )

        rowBackground = buildGateRow(
            "Izinkan berjalan di latar belakang",
            "Ketuk \"Buka Pengaturan\", lalu aktifkan \"Mulai otomatis\" / \"Aktivitas latar " +
                "belakang\" / \"Izinkan berjalan di latar belakang\" untuk PiiZx Alarm. Ponsel tidak " +
                "memberi tahu aplikasi apakah ini sudah aktif, jadi setelah mengaktifkannya kembali " +
                "ke sini dan ketuk \"Sudah Saya Aktifkan\".",
            { openBackgroundSettings() },
            "Sudah Saya Aktifkan",
            { confirmBackground() }
        )

        rowOverlay = buildGateRow(
            "Tampil di atas aplikasi lain",
            "Aktifkan sakelar \"Izinkan tampilan di atas aplikasi lain\" agar layar alarm " +
                "muncul penuh, bukan sekadar notifikasi.",
            { requestOverlay() }
        )

        column.addView(rowBattery.view, matchWrap(top = 24))
        column.addView(rowBackground.view, matchWrap(top = 14))
        column.addView(rowOverlay.view, matchWrap(top = 14))

        return ScrollView(this).apply {
            isFillViewport = true
            addView(column)
        }
    }

    private fun buildGateRow(
        title: String,
        desc: String,
        onClick: () -> Unit,
        confirmLabel: String? = null,
        onConfirm: (() -> Unit)? = null
    ): GateRow {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(cardColor, dp(16).toFloat())
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val status = TextView(this).apply {
            text = "\u2716"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#FF5252"))
            setPadding(0, 0, dp(12), 0)
        }
        val titleView = TextView(this).apply {
            text = title
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        header.addView(status)
        header.addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(header)

        card.addView(TextView(this).apply {
            text = desc
            textSize = 14f
            setTextColor(muted)
            setLineSpacing(0f, 1.15f)
        }, matchWrap(top = 8))

        val buttonLabel = if (confirmLabel != null) "Buka Pengaturan" else "Aktifkan"
        val button = pillButton(buttonLabel, accent, Color.WHITE).apply {
            setOnClickListener { onClick() }
        }
        card.addView(button, matchWrap(top = 12))

        var confirm: Button? = null
        if (confirmLabel != null && onConfirm != null) {
            confirm = pillButton(confirmLabel, Color.parseColor("#2A2F3A"), Color.WHITE).apply {
                setOnClickListener { onConfirm() }
            }
            card.addView(confirm, matchWrap(top = 10))
        }

        return GateRow(card, status, button, confirm)
    }

    private fun prefs() = getSharedPreferences(PREFS, MODE_PRIVATE)

    private fun isBatteryUnrestricted(): Boolean =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun isBackgroundConfirmed(): Boolean = prefs().getBoolean(KEY_BG_CONFIRMED, false)

    private fun canDrawOverOtherApps(): Boolean = Settings.canDrawOverlays(this)

    private fun setRowState(row: GateRow, ok: Boolean) {
        row.status.text = if (ok) "\u2714" else "\u2716"
        row.status.setTextColor(if (ok) okColor else Color.parseColor("#FF5252"))
        val vis = if (ok) View.GONE else View.VISIBLE
        row.button.visibility = vis
        row.confirm?.visibility = vis
    }

    /** Periksa ulang izin wajib; tampilkan dashboard hanya bila semuanya aktif. */
    private fun updateGate() {
        val batteryOk = isBatteryUnrestricted()
        val backgroundOk = isBackgroundConfirmed()
        val overlayOk = canDrawOverOtherApps()
        setRowState(rowBattery, batteryOk)
        setRowState(rowBackground, backgroundOk)
        setRowState(rowOverlay, overlayOk)

        if (batteryOk && backgroundOk && overlayOk) {
            if (gate.visibility != View.GONE) {
                gate.visibility = View.GONE
                dashboard.visibility = View.VISIBLE
            }
            runOptionalPermissions()
        } else {
            permissionDialog?.dismiss()
            dashboard.visibility = View.GONE
            gate.visibility = View.VISIBLE
        }
    }

    private fun requestBatteryUnrestricted() {
        openSettings(
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            ),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        )
    }

    private fun requestOverlay() {
        openSettings(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ),
            null
        )
    }

    /**
     * Membuka halaman "Mulai otomatis / Aktivitas latar belakang" milik merek ponsel.
     * Setiap kandidat dicoba berurutan; yang tidak ada di ponsel ini dilewati.
     * Bila tidak ada halaman khusus (mis. Android murni), dibuka halaman Info Aplikasi.
     */
    private fun openBackgroundSettings() {
        fun component(pkg: String, cls: String) = Intent().setClassName(pkg, cls)

        val candidates = listOf(
            // Xiaomi / Redmi / POCO (MIUI & HyperOS): halaman "Mulai otomatis di latar belakang"
            component("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
            // cadangan Xiaomi bila dua di atas tidak tersedia: halaman izin aplikasi
            Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.PermissionsEditorActivity"
                )
                .putExtra("extra_pkgname", packageName),
            // Oppo / Realme / OnePlus (ColorOS)
            component("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            component("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            component("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            component("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
            // Vivo / iQOO
            component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            // Huawei / Honor
            component("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            component("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            component("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            // Samsung
            component("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            // Asus
            component("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
            // Infinix / Tecno / Itel
            component("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
            // Cadangan umum: halaman Info Aplikasi
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        )

        for (candidate in candidates) {
            try {
                startActivity(candidate)
                return
            } catch (e: Exception) {
                // tidak ada di ponsel ini, coba berikutnya
            }
        }
        Toast.makeText(this, "Tidak dapat membuka pengaturan.", Toast.LENGTH_LONG).show()
    }

    private fun confirmBackground() {
        AlertDialog.Builder(this)
            .setTitle("Sudah diaktifkan?")
            .setMessage(
                "Pastikan \"Mulai otomatis\" / \"Aktivitas latar belakang\" untuk PiiZx Alarm sudah " +
                    "aktif di pengaturan ponsel. Tanpa ini, alarm bisa gagal berbunyi."
            )
            .setPositiveButton("Ya, sudah") { _, _ ->
                prefs().edit().putBoolean(KEY_BG_CONFIRMED, true).apply()
                updateGate()
            }
            .setNegativeButton("Belum", null)
            .show()
    }

    // ------------------------------------------------------------ Daftar

    private fun refreshStreak() {
        val streak = StreakStore.activeStreak(this)
        val best = StreakStore.bestStreak(this)
        streakView.text = "\uD83D\uDD25 Streak $streak hari  \u2022  Terbaik $best"
    }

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
            if (alarm.label.isNotBlank()) append(alarm.label).append(" \u2022 ")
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
            text = "\u2715"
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

    // ------------------------------------- Izin tambahan (tidak wajib, berurutan)

    private fun runOptionalPermissions() {
        if (permissionDialog?.isShowing == true) return

        // Notifikasi (Android 13+).
        if (Build.VERSION.SDK_INT >= 33 &&
            "notif" !in skippedSteps &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            skippedSteps.add("notif")
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            return
        }

        // Alarm & pengingat (Android 12-12L): agar alarm tepat waktu.
        if (Build.VERSION.SDK_INT >= 31 && "exact" !in skippedSteps &&
            !getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        ) {
            askStep(
                key = "exact",
                title = "Izinkan Alarm & pengingat",
                message = "Agar alarm berbunyi tepat waktu, izinkan \"Alarm & pengingat\" untuk aplikasi ini.",
                intent = Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:$packageName")
                )
            )
            return
        }

        // Notifikasi layar penuh (Android 14+).
        if (Build.VERSION.SDK_INT >= 34 && "fullscreen" !in skippedSteps &&
            !getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        ) {
            askStep(
                key = "fullscreen",
                title = "Izinkan notifikasi layar penuh",
                message = "Agar layar alarm muncul otomatis saat ponsel terkunci, izinkan " +
                    "\"Notifikasi layar penuh\" untuk aplikasi ini.",
                intent = Intent(
                    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }

    private fun askStep(key: String, title: String, message: String, intent: Intent) {
        permissionDialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton("Izinkan") { _, _ ->
                skippedSteps.add(key)
                openSettings(intent, null)
            }
            .setNegativeButton("Nanti") { _, _ ->
                skippedSteps.add(key)
                runOptionalPermissions()
            }
            .create()
        permissionDialog?.show()
    }

    private fun openSettings(primary: Intent, fallback: Intent?) {
        val candidates = listOfNotNull(
            primary,
            fallback,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        )
        for (candidate in candidates) {
            try {
                startActivity(candidate)
                return
            } catch (e: Exception) {
                // coba kandidat berikutnya
            }
        }
        Toast.makeText(this, "Tidak dapat membuka pengaturan.", Toast.LENGTH_LONG).show()
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF) runOptionalPermissions()
    }
}
