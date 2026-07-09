package com.petika.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One reminder inside a suite. [time] is 24h "HH:mm". */
data class Reminder(val time: String, val label: String)

data class Suite(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val reminders: List<Reminder> = emptyList()
)

data class IntervalState(
    val enabled: Boolean = false,
    val minutes: Int = 30,
    val nextAt: Long = 0L
)

data class RemindersState(
    val suites: List<Suite> = emptyList(),
    val activeSuiteIds: Set<String> = emptySet(),
    val interval: IntervalState = IntervalState()
)

/** Backed by reminders.json in the vault folder. */
object RemindersRepo {

    private const val FILE = "reminders.json"

    private val _state = MutableStateFlow(RemindersState())
    val state: StateFlow<RemindersState> = _state.asStateFlow()

    suspend fun load(context: Context): RemindersState {
        val parsed = VaultJson.loadIn(
            context, VaultBootstrap.DATA_FOLDER, FILE, "Reminders", RemindersState()
        ) { parse(it) }
        _state.value = parsed
        return parsed
    }

    suspend fun update(
        context: Context,
        transform: (RemindersState) -> RemindersState
    ): RemindersState {
        val next = transform(_state.value)
        _state.value = next
        VaultJson.writeIn(context, VaultBootstrap.DATA_FOLDER, FILE, serialize(next))
        return next
    }

    internal fun parse(text: String): RemindersState {
        val root = JSONObject(text)
        val suites = mutableListOf<Suite>()
        val arr = root.optJSONArray("suites") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            val reminders = mutableListOf<Reminder>()
            val ra = s.optJSONArray("reminders") ?: JSONArray()
            for (j in 0 until ra.length()) {
                val r = ra.getJSONObject(j)
                reminders.add(Reminder(r.getString("time"), r.optString("label", "Reminder")))
            }
            suites.add(Suite(s.getString("id"), s.getString("name"), reminders))
        }
        val active = mutableSetOf<String>()
        val aa = root.optJSONArray("activeSuiteIds") ?: JSONArray()
        for (i in 0 until aa.length()) active.add(aa.getString(i))
        val interval = root.optJSONObject("interval")?.let {
            IntervalState(
                enabled = it.optBoolean("enabled", false),
                minutes = it.optInt("minutes", 30),
                nextAt = it.optLong("nextAt", 0L)
            )
        } ?: IntervalState()
        return RemindersState(suites, active, interval)
    }

    internal fun serialize(state: RemindersState): String {
        val root = JSONObject()
        root.put("version", 1)
        val arr = JSONArray()
        state.suites.forEach { s ->
            val so = JSONObject()
            so.put("id", s.id)
            so.put("name", s.name)
            val ra = JSONArray()
            s.reminders.forEach { r ->
                ra.put(JSONObject().put("time", r.time).put("label", r.label))
            }
            so.put("reminders", ra)
            arr.put(so)
        }
        root.put("suites", arr)
        root.put("activeSuiteIds", JSONArray(state.activeSuiteIds.toList()))
        root.put(
            "interval",
            JSONObject()
                .put("enabled", state.interval.enabled)
                .put("minutes", state.interval.minutes)
                .put("nextAt", state.interval.nextAt)
        )
        return root.toString(2)
    }
}
