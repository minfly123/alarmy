package com.piizx.alarm

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.Button

object Sounds {
    val NAMES = listOf(
        "Sirene Polisi",
        "Klakson Ganda",
        "Pekik Melengking",
        "Alarm Darurat"
    )

    fun name(index: Int): String = NAMES.getOrElse(index) { NAMES[0] }
}

object Links {
    const val SUPPORT =
        "https://wa.me/6285129853168?text=Halo%20Dukungan%20PiiZx%2C%20saya%20ingin%20melaporkan%20masalah%20atau%20bug%20pada%20aplikasi%20alarm."
    const val CHANNEL = "https://whatsapp.com/channel/0029VbDlzlq2phHNpX6Suo24"
}

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

fun roundedBg(
    color: Int,
    radiusPx: Float,
    strokeColor: Int? = null,
    strokeWidthPx: Int = 0
): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    cornerRadius = radiusPx
    setColor(color)
    if (strokeColor != null) setStroke(strokeWidthPx, strokeColor)
}

fun Context.pillButton(label: String, bgColor: Int, textColor: Int): Button =
    Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(textColor)
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        background = roundedBg(bgColor, dp(28).toFloat())
        stateListAnimator = null
        setPadding(dp(20), dp(14), dp(20), dp(14))
    }
