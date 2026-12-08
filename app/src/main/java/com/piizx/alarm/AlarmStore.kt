package com.piizx.alarm

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Penyimpanan lokal alarm (SharedPreferences berisi JSON). */
object AlarmStore {
    private const val PREFS = "piizx_alarm_store"
    private const val KEY_LIST = "alarms"
    private const val KEY_NEXT_ID = "next_id"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun load(context: Context): List<Alarm> {
        val raw = prefs(context).getString(KEY_LIST, "[]") ?: "[]"
        val out = mutableListOf<Alarm>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    Alarm(
                        id = o.getInt("id"),
                        hour = o.getInt("hour"),
                        minute = o.getInt("minute"),
                        label = o.optString("label", ""),
                        sound = o.optInt("sound", 0),
                        enabled = o.optBoolean("enabled", true)
                    )
                )
            }
        } catch (e: JSONException) {
            // data rusak: abaikan, mulai dari daftar kosong
        }
        return out.sortedWith(compareBy({ it.hour }, { it.minute }))
    }

    @Synchronized
    private fun save(context: Context, list: List<Alarm>) {
        val arr = JSONArray()
        for (a in list) {
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("hour", a.hour)
                    .put("minute", a.minute)
                    .put("label", a.label)
                    .put("sound", a.sound)
                    .put("enabled", a.enabled)
            )
        }
        prefs(context).edit().putString(KEY_LIST, arr.toString()).apply()
    }

    @Synchronized
    fun add(context: Context, hour: Int, minute: Int, label: String, sound: Int): Alarm {
        val p = prefs(context)
        val id = p.getInt(KEY_NEXT_ID, 1)
        p.edit().putInt(KEY_NEXT_ID, id + 1).apply()
        val alarm = Alarm(id, hour, minute, label, sound, true)
        save(context, load(context) + alarm)
        return alarm
    }

    @Synchronized
    fun get(context: Context, id: Int): Alarm? = load(context).firstOrNull { it.id == id }

    @Synchronized
    fun setEnabled(context: Context, id: Int, enabled: Boolean): Alarm? {
        var updated: Alarm? = null
        val list = load(context).map {
            if (it.id == id) it.copy(enabled = enabled).also { a -> updated = a } else it
        }
        save(context, list)
        return updated
    }

    @Synchronized
    fun remove(context: Context, id: Int) {
        save(context, load(context).filter { it.id != id })
    }
}
