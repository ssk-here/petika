package com.petika.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SavedLink(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val tags: List<String> = emptyList()
)

/** Backed by links.json in the vault folder — Instagram reels, web links, etc. */
object LinksRepo {

    private const val FILE = "links.json"

    private var loaded = false
    private val _links = MutableStateFlow<List<SavedLink>>(emptyList())
    val links: StateFlow<List<SavedLink>> = _links.asStateFlow()

    suspend fun load(context: Context) {
        _links.value = VaultJson.loadIn(
            context, VaultBootstrap.DATA_FOLDER, FILE, "Links", emptyList()
        ) { parse(it) }
        loaded = true
    }

    suspend fun update(context: Context, transform: (List<SavedLink>) -> List<SavedLink>) {
        if (!loaded) load(context)
        _links.value = transform(_links.value)
        VaultJson.writeIn(context, VaultBootstrap.DATA_FOLDER, FILE, serialize(_links.value))
    }

    internal fun parse(text: String): List<SavedLink> {
        val arr = JSONObject(text).optJSONArray("links") ?: JSONArray()
        val list = mutableListOf<SavedLink>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val tags = mutableListOf<String>()
            val ta = o.optJSONArray("tags") ?: JSONArray()
            for (j in 0 until ta.length()) tags.add(ta.getString(j))
            list.add(
                SavedLink(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    title = o.optString("title"),
                    url = o.getString("url"),
                    tags = tags
                )
            )
        }
        return list
    }

    internal fun serialize(list: List<SavedLink>): String {
        val arr = JSONArray()
        list.forEach { l ->
            arr.put(
                JSONObject()
                    .put("id", l.id)
                    .put("title", l.title)
                    .put("url", l.url)
                    .put("tags", JSONArray(l.tags))
            )
        }
        return JSONObject().put("version", 1).put("links", arr).toString(2)
    }
}
