package com.petika.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** [reminder] is an optional "HH:mm" — notify at that time on this day every year. */
data class DayEntry(val title: String, val summary: String, val reminder: String? = null)

/**
 * Backed by calendar.json in the vault folder.
 * Keys are year-agnostic "MM-dd" (e.g. "07-12"), so notes repeat every year.
 * Each day maps to a list of notes (zero notes = key absent).
 */
object CalendarRepo {

    private const val FILE = "calendar.json"

    private var loaded = false
    private val _notes = MutableStateFlow<Map<String, List<DayEntry>>>(emptyMap())
    val notes: StateFlow<Map<String, List<DayEntry>>> = _notes.asStateFlow()

    suspend fun load(context: Context) {
        _notes.value = VaultJson.loadIn(
            context, VaultBootstrap.DATA_FOLDER, FILE, "Calendar", emptyMap()
        ) { parse(it) }
        loaded = true
    }

    suspend fun ensureLoaded(context: Context) {
        if (!loaded) load(context)
    }

    /** Replace the full note list for a day; empty list removes the day. */
    suspend fun setDay(context: Context, dayKey: String, list: List<DayEntry>) {
        ensureLoaded(context)
        _notes.value =
            if (list.isEmpty()) _notes.value - dayKey
            else _notes.value + (dayKey to list)
        VaultJson.writeIn(context, VaultBootstrap.DATA_FOLDER, FILE, serialize(_notes.value))
    }

    internal fun parse(text: String): Map<String, List<DayEntry>> {
        val root = JSONObject(text)
        val map = mutableMapOf<String, List<DayEntry>>()
        for (key in root.keys()) {
            // Migrate old "2026-07-12" keys to year-agnostic "07-12".
            val dayKey = if (key.length == 10) key.substring(5) else key
            val list = mutableListOf<DayEntry>()
            when (val v = root.get(key)) {
                is JSONArray -> {
                    for (i in 0 until v.length()) {
                        val o = v.getJSONObject(i)
                        list.add(
                            DayEntry(
                                o.optString("title"),
                                o.optString("summary"),
                                o.optString("reminder").ifBlank { null }
                            )
                        )
                    }
                }
                is JSONObject ->
                    list.add(DayEntry(v.optString("title"), v.optString("summary")))
            }
            if (list.isNotEmpty()) map[dayKey] = (map[dayKey] ?: emptyList()) + list
        }
        return map
    }

    internal fun serialize(notes: Map<String, List<DayEntry>>): String {
        val root = JSONObject()
        notes.forEach { (dayKey, list) ->
            val arr = JSONArray()
            list.forEach { e ->
                val o = JSONObject().put("title", e.title).put("summary", e.summary)
                e.reminder?.let { o.put("reminder", it) }
                arr.put(o)
            }
            root.put(dayKey, arr)
        }
        return root.toString(2)
    }
}
