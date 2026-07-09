package com.petika.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One recovered-from-corruption event, shown to the user as a one-line notice. */
data class QuarantineEvent(val section: String, val fileName: String, val corruptFile: String?)

/**
 * Collects the (rare) events where a JSON file failed to parse and was set aside
 * as `*.corrupt-*` instead of being overwritten (P0-2). The UI observes [events]
 * and surfaces a banner so the user knows a file was recovered, never silently.
 */
object QuarantineLog {

    private val _events = MutableStateFlow<List<QuarantineEvent>>(emptyList())
    val events: StateFlow<List<QuarantineEvent>> = _events.asStateFlow()

    fun record(section: String, fileName: String, corruptFile: String?) {
        _events.value = _events.value + QuarantineEvent(section, fileName, corruptFile)
    }

    /** Dismiss a notice once the user has seen it. */
    fun clear(event: QuarantineEvent) {
        _events.value = _events.value - event
    }
}
