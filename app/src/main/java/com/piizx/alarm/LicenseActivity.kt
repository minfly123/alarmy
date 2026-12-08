package com.piizx.alarm

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Html
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Halaman "Lisensi & Info Aplikasi" (dibuka dari tombol "!" di dashboard). */
class LicenseActivity : Activity() {

    private val cardColor = Color.parseColor("#1B1F27")
    private val bgColor = Color.parseColor("#0F1115")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.9.1"
        } catch (e: Exception) {
            "1.9.1"
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }

        // --- Header ---
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = TextView(this).apply {
            text = "←"
            textSize = 28f
            setTextColor(Color.WHITE)
            contentDescription = "Kembali"
            setPadding(dp(4), dp(8), dp(16), dp(8))
            setOnClickListener { finish() }
        }
        val title = TextView(this).apply {
            text = "Lisensi & Info Aplikasi"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        header.addView(back)
        header.addView(title)
        column.addView(header, lp(0))

        // --- Kartu informasi lisensi ---
        val infoCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(cardColor, dp(16).toFloat())
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        infoCard.addView(TextView(this).apply {
            text = "PiiZx Alarm"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        infoCard.addView(TextView(this).apply {
            text = "Versi $version"
            textSize = 14f
            setTextColor(Color.parseColor("#9AA0A6"))
        })
        infoCard.addView(html("Aplikasi ini dibuat oleh <b>PiiZx</b>.", 17f), lp(18))
        infoCard.addView(
            html("Aplikasi ini adalah <b>aplikasi gratis</b> (tidak berbayar).", 17f),
            lp(8)
        )
        column.addView(infoCard, lp(20))

        // --- Peringatan penipuan ---
        val warning = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(
                Color.parseColor("#3A1114"),
                dp(16).toFloat(),
                Color.parseColor("#FF5252"),
                dp(2)
            )
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        warning.addView(TextView(this).apply {
            text = "⚠️ PERINGATAN"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#FF5252"))
        })
        warning.addView(
            html(
                "Jika ada pihak yang menjual atau mengatasnamakan kami, itu adalah " +
                    "<b>penipuan</b>; kami tidak pernah menjual aplikasi ini.",
                16f
            ),
            lp(8)
        )
        column.addView(warning, lp(14))

        // --- Dua tombol tepat di bawah informasi lisensi ---
        val supportBtn = pillButton("Pengaduan / Lapor Bug", Color.parseColor("#25D366"), Color.BLACK)
            .apply { setOnClickListener { openLink(Links.SUPPORT) } }
        val channelBtn = pillButton("Join Saluran", Color.parseColor("#128C7E"), Color.WHITE)
            .apply { setOnClickListener { openLink(Links.CHANNEL) } }
        column.addView(supportBtn, lp(20))
        column.addView(channelBtn, lp(12))

        val scroll = ScrollView(this).apply {
            setBackgroundColor(bgColor)
            isFillViewport = true
            addView(column)
        }
        setContentView(scroll)
    }

    private fun lp(topMarginDp: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(topMarginDp) }

    private fun html(source: String, sizeSp: Float) = TextView(this).apply {
        text = Html.fromHtml(source, Html.FROM_HTML_MODE_LEGACY)
        textSize = sizeSp
        setTextColor(Color.WHITE)
        setLineSpacing(0f, 1.15f)
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Tidak dapat membuka tautan. Pastikan WhatsApp atau browser terpasang.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
