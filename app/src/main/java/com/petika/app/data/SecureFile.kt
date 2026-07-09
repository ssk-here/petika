package com.petika.app.data

import org.json.JSONObject

/**
 * Self-contained format for secure.txt (v2). Everything needed to unlock with
 * the password alone travels INSIDE the file:
 *
 * {
 *   "version": 2,
 *   "salt": "<base64 PBKDF2 salt>",
 *   "wrappedKey": "<base64 of the data key wrapped by the password-derived key>",
 *   "hint": "user-written password hint (plaintext, max 3000 chars)",
 *   "data": "<base64 iv+AES-GCM ciphertext of the notes>"
 * }
 *
 * This makes the file portable and backup-safe: copy it to a new phone,
 * install Petika, enter the same password, and the notes open — no
 * app-private state required. Only the OPTIONAL fingerprint fast-path keeps a
 * device-bound wrapped copy in app-private storage (Android Keystore keys
 * cannot leave the device by design).
 *
 * v1 legacy files were a bare Base64 payload with salt/wrapped key in
 * app-private DataStore; [parse] returns null for those so the caller can
 * migrate them on the next successful password unlock.
 */
object SecureFile {

    const val HINT_MAX_CHARS = 3000

    data class Content(
        val salt: String,
        val wrappedKey: String,
        val hint: String,
        val data: String
    )

    /** Returns the parsed v2 content, or null for legacy/blank/foreign content. */
    fun parse(text: String?): Content? {
        if (text.isNullOrBlank()) return null
        return runCatching {
            val o = JSONObject(text)
            if (o.optInt("version") < 2) return null
            Content(
                salt = o.getString("salt"),
                wrappedKey = o.getString("wrappedKey"),
                hint = o.optString("hint").take(HINT_MAX_CHARS),
                data = o.optString("data")
            )
        }.getOrNull()
    }

    fun serialize(content: Content): String =
        JSONObject()
            .put("version", 2)
            .put("salt", content.salt)
            .put("wrappedKey", content.wrappedKey)
            .put("hint", content.hint.take(HINT_MAX_CHARS))
            .put("data", content.data)
            .toString(2)
}
