package com.petika.app.data

import kotlinx.coroutines.flow.MutableStateFlow

/** Holds a URL shared into the app (e.g. from Instagram) until the Links screen consumes it. */
object ShareInbox {
    val pendingUrl = MutableStateFlow<String?>(null)
}
