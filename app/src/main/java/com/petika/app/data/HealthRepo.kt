package com.petika.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

data class HealthEntry(
    val weightKg: Double? = null,
    val steps: Int? = null,
    val exercise: String = ""
)

/** Backed by health.json in the vault folder. Keys are full ISO dates. */
object HealthRepo {

    private const val FILE = "health.json"

    private var loaded = false
    private val _entries = MutableStateFlow<Map<String, HealthEntry>>(emptyMap())
    val entries: StateFlow<Map<String, HealthEntry>> = _entries.asStateFlow()

    suspend fun load(context: Context) {
        _entries.value = VaultJson.loadIn(
            context, VaultBootstrap.DATA_FOLDER, FILE, "Health", emptyMap()
        ) { parse(it) }
        loaded = true
    }

    suspend fun setEntry(context: Context, date: String, entry: HealthEntry) {
        if (!loaded) load(context)
        _entries.value =
            if (entry.weightKg == null && entry.steps == null && entry.exercise.isBlank())
                _entries.value - date
            else _entries.value + (date to entry)
        VaultJson.writeIn(context, VaultBootstrap.DATA_FOLDER, FILE, serialize(_entries.value))
    }

    internal fun parse(text: String): Map<String, HealthEntry> {
        val root = JSONObject(text)
        val map = mutableMapOf<String, HealthEntry>()
        for (key in root.keys()) {
            val o = root.getJSONObject(key)
            map[key] = HealthEntry(
                weightKg = if (o.has("weightKg")) o.getDouble("weightKg") else null,
                steps = if (o.has("steps")) o.getInt("steps") else null,
                exercise = o.optString("exercise")
            )
        }
        return map
    }

    internal fun serialize(entries: Map<String, HealthEntry>): String {
        val root = JSONObject()
        entries.forEach { (date, e) ->
            val o = JSONObject()
            e.weightKg?.let { o.put("weightKg", it) }
            e.steps?.let { o.put("steps", it) }
            if (e.exercise.isNotBlank()) o.put("exercise", e.exercise)
            root.put(date, o)
        }
        return root.toString(2)
    }
}
