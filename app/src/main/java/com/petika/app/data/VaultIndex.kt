package com.petika.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * vault-index.json — a machine-readable catalog of the vault: every folder
 * with its (mandatory) description and file list, plus loose files at the root.
 */
object VaultIndex {

    private const val FILE = "vault-index.json"

    private var loaded = false
    private val _descriptions = MutableStateFlow<Map<String, String>>(emptyMap())
    val descriptions: StateFlow<Map<String, String>> = _descriptions.asStateFlow()

    suspend fun load(context: Context) {
        val text = VaultJson.read(context, FILE)
        _descriptions.value = if (text.isNullOrBlank()) emptyMap()
        else runCatching { parseDescriptions(text) }.getOrDefault(emptyMap())
        loaded = true
    }

    suspend fun setDescription(context: Context, folderName: String, description: String?) {
        if (!loaded) load(context)
        _descriptions.value =
            if (description == null) _descriptions.value - folderName
            else _descriptions.value + (folderName to description)
        sync(context)
    }

    /** Add descriptions for folders that don't have one yet (seeds the default folders). */
    suspend fun seedMissingDescriptions(
        context: Context,
        defaults: Map<String, String>,
        syncIfUnchanged: Boolean = false
    ) {
        if (!loaded) load(context)
        val missing = defaults.filterKeys { it !in _descriptions.value }
        if (missing.isEmpty()) {
            if (syncIfUnchanged) sync(context)
            return
        }
        _descriptions.value = _descriptions.value + missing
        sync(context)
    }

    suspend fun renameFolder(context: Context, oldName: String, newName: String) {
        if (!loaded) load(context)
        val desc = _descriptions.value[oldName]
        _descriptions.value = _descriptions.value - oldName +
            (if (desc != null) mapOf(newName to desc) else emptyMap())
        sync(context)
    }

    /** Rescan the vault and rewrite the index file. */
    suspend fun sync(context: Context) {
        if (!loaded) load(context)
        val root = VaultJson.vaultRoot(context) ?: return
        val children = root.listFiles()

        val foldersArr = JSONArray()
        children.filter { it.isDirectory }
            .sortedBy { it.name?.lowercase() ?: "" }
            .forEach { dir ->
                val name = dir.name ?: return@forEach
                val filesArr = JSONArray()
                dir.listFiles()
                    .mapNotNull { it.name }
                    .sorted()
                    .forEach { filesArr.put(it) }
                foldersArr.put(
                    JSONObject()
                        .put("name", name)
                        .put("description", _descriptions.value[name] ?: "")
                        .put("files", filesArr)
                )
            }

        val rootFilesArr = JSONArray()
        children.filter { !it.isDirectory }
            .mapNotNull { it.name }
            .sorted()
            .forEach { rootFilesArr.put(it) }

        val json = JSONObject()
            .put("folders", foldersArr)
            .put("rootFiles", rootFilesArr)
            .toString(2)
        VaultJson.write(context, FILE, json)
    }

    private fun parseDescriptions(text: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val arr = JSONObject(text).optJSONArray("folders") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val desc = o.optString("description")
            if (desc.isNotBlank()) map[o.getString("name")] = desc
        }
        return map
    }
}
