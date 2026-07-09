package com.petika.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** Backed by diary.json in the vault folder. Keys are full ISO dates, values are the day's note. */
object DiaryRepo {

    private const val FILE = "diary.json"

    private var loaded = false
    private val _entries = MutableStateFlow<Map<String, String>>(emptyMap())
    val entries: StateFlow<Map<String, String>> = _entries.asStateFlow()

    suspend fun load(context: Context) {
        _entries.value = VaultJson.loadIn(
            context, VaultBootstrap.DATA_FOLDER, FILE, "Diary", emptyMap()
        ) { parse(it) }
        loaded = true
    }

    suspend fun setEntry(context: Context, date: String, text: String) {
        if (!loaded) load(context)
        _entries.value =
            if (text.isBlank()) _entries.value - date
            else _entries.value + (date to text)
        VaultJson.writeIn(context, VaultBootstrap.DATA_FOLDER, FILE, serialize(_entries.value))
    }

    internal fun parse(text: String): Map<String, String> {
        val root = JSONObject(text)
        val map = mutableMapOf<String, String>()
        for (key in root.keys()) map[key] = root.getString(key)
        return map
    }

    internal fun serialize(entries: Map<String, String>): String {
        val root = JSONObject()
        entries.forEach { (date, text) -> root.put(date, text) }
        return root.toString(2)
    }
}
