package com.petika.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TodoItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val done: Boolean = false
)

/** Backed by todo.json in the vault folder. */
object TodoRepo {

    private const val FILE = "todo.json"

    private val _items = MutableStateFlow<List<TodoItem>>(emptyList())
    val items: StateFlow<List<TodoItem>> = _items.asStateFlow()

    suspend fun load(context: Context) {
        _items.value = VaultJson.loadIn(
            context, VaultBootstrap.DATA_FOLDER, FILE, "TODO", emptyList()
        ) { parse(it) }
    }

    suspend fun update(context: Context, transform: (List<TodoItem>) -> List<TodoItem>) {
        _items.value = transform(_items.value)
        VaultJson.writeIn(context, VaultBootstrap.DATA_FOLDER, FILE, serialize(_items.value))
    }

    internal fun parse(text: String): List<TodoItem> {
        val root = JSONObject(text)
        val arr = root.optJSONArray("items") ?: JSONArray()
        val list = mutableListOf<TodoItem>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                TodoItem(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    text = o.getString("text"),
                    done = o.optBoolean("done", false)
                )
            )
        }
        return list
    }

    internal fun serialize(items: List<TodoItem>): String {
        val arr = JSONArray()
        items.forEach { t ->
            arr.put(JSONObject().put("id", t.id).put("text", t.text).put("done", t.done))
        }
        return JSONObject().put("version", 1).put("items", arr).toString(2)
    }
}
