package com.petika.app.data

import android.content.Context
import org.json.JSONObject

/**
 * Persisted vault-layout generation marker (`vault-schema.json`). Drives the
 * ordered migration registry in [VaultMigrations]: the app runs pending steps
 * from the stored version up to [VaultMigrations.CURRENT_SCHEMA], updating the
 * marker after each step so an interrupted upgrade resumes at the right place.
 * Absent marker = schema 0 (a legacy / pre-registry vault).
 */
object VaultSchema {

    private const val FILE = "vault-schema.json"

    suspend fun read(context: Context): Int {
        val text = VaultJson.read(context, FILE) ?: return 0
        return runCatching { JSONObject(text).optInt("version", 0) }.getOrDefault(0)
    }

    suspend fun write(context: Context, version: Int) {
        VaultJson.write(context, FILE, JSONObject().put("version", version).toString(2))
    }
}
