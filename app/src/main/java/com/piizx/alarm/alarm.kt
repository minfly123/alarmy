package com.piizx.alarm

data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val label: String,
    val sound: Int,
    val enabled: Boolean
)
