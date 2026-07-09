package com.petika.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * PERSISTENCE CONTRACT — do not rename these literals.
 * The DataStore file names and the vault-URI / section-order keys must stay stable
 * across app versions: they are what lets an updated APK find the vault folder and
 * the user's layout without re-prompting.
 *
 * Two files by design (B-8): general device preferences live in "settings";
 * Secure key material (Keystore-wrapped DEK for the fingerprint path) lives in a
 * separate "secure_keys" file so crypto material never shares a container with a
 * growing prefs blob.
 */
internal const val DATASTORE_NAME = "settings"
internal const val SECURE_KEYS_NAME = "secure_keys"
internal const val VAULT_URI_KEY = "vault_uri"
internal const val SECTION_ORDER_KEY = "section_order"

private val Context.dataStore by preferencesDataStore(name = DATASTORE_NAME)
private val Context.secureKeysStore by preferencesDataStore(name = SECURE_KEYS_NAME)

/** Theme options (B-1). "system" follows the OS; the default. */
object ThemeMode {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
}

/** Auto-lock policy for Secure (B-4c). */
object AutoLock {
    const val IMMEDIATE = "immediate"
    const val AFTER_1_MIN = "1min"
}

/** Regional preferences (B-7). "system" defers to the device. */
object FirstDayOfWeek { const val SYSTEM = "system"; const val SUNDAY = "sunday"; const val MONDAY = "monday" }
object TimeFormatPref { const val SYSTEM = "system"; const val H12 = "12h"; const val H24 = "24h" }
object BackupNudge { const val MONTHLY = "monthly"; const val NEVER = "never" }

class SettingsStore(private val context: Context) {

    private object Keys {
        val VAULT_URI = stringPreferencesKey(VAULT_URI_KEY)
        val SECTION_ORDER = stringPreferencesKey(SECTION_ORDER_KEY)
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DOCS_INTRO_SEEN = booleanPreferencesKey("documents_intro_seen")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val AUTO_LOCK = stringPreferencesKey("auto_lock")
        val FIRST_DAY_OF_WEEK = stringPreferencesKey("first_day_of_week")
        val TIME_FORMAT = stringPreferencesKey("time_format")
        val CURRENCY = stringPreferencesKey("currency_code")
        val BACKUP_NUDGE = stringPreferencesKey("backup_nudge")
        val LAST_NUDGE_AT = longPreferencesKey("last_backup_nudge_at")
    }

    // Secure key material lives in its own DataStore file (B-8).
    private object SecureKeys {
        val SALT = stringPreferencesKey("secure_salt")
        val METHOD = stringPreferencesKey("secure_method")
        val WRAP_PW = stringPreferencesKey("secure_wrap_pw")
        val WRAP_BIO = stringPreferencesKey("secure_wrap_bio")
        val BIO_STREAK = intPreferencesKey("secure_bio_streak")
    }

    // ---------- vault ----------

    val vaultUri: Flow<String?> = context.dataStore.data.map { it[Keys.VAULT_URI] }

    suspend fun setVaultUri(value: String) {
        context.dataStore.edit { it[Keys.VAULT_URI] = value }
    }

    // ---------- section order (A-2) ----------

    val sectionOrder: Flow<List<String>> =
        context.dataStore.data.map { Section.decodeOrder(it[Keys.SECTION_ORDER]) }

    suspend fun setSectionOrder(ids: List<String>) {
        context.dataStore.edit { it[Keys.SECTION_ORDER] = Section.encodeOrder(ids) }
    }

    // ---------- appearance (B-1) ----------

    val themeMode: Flow<String> =
        context.dataStore.data.map { it[Keys.THEME_MODE] ?: ThemeMode.SYSTEM }

    suspend fun setThemeMode(value: String) {
        context.dataStore.edit { it[Keys.THEME_MODE] = value }
    }

    // ---------- onboarding ----------

    val documentsIntroSeen: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.DOCS_INTRO_SEEN] ?: false }

    suspend fun setDocumentsIntroSeen() {
        context.dataStore.edit { it[Keys.DOCS_INTRO_SEEN] = true }
    }

    // ---------- notifications (B-3) ----------

    val notificationsEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.NOTIFICATIONS_ENABLED] ?: true }

    suspend fun setNotificationsEnabled(value: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = value }
    }

    // ---------- security (B-4) ----------

    val autoLock: Flow<String> =
        context.dataStore.data.map { it[Keys.AUTO_LOCK] ?: AutoLock.IMMEDIATE }

    suspend fun setAutoLock(value: String) {
        context.dataStore.edit { it[Keys.AUTO_LOCK] = value }
    }

    // ---------- regional (B-7) ----------

    val firstDayOfWeek: Flow<String> =
        context.dataStore.data.map { it[Keys.FIRST_DAY_OF_WEEK] ?: FirstDayOfWeek.SYSTEM }

    suspend fun setFirstDayOfWeek(value: String) {
        context.dataStore.edit { it[Keys.FIRST_DAY_OF_WEEK] = value }
    }

    val timeFormat: Flow<String> =
        context.dataStore.data.map { it[Keys.TIME_FORMAT] ?: TimeFormatPref.SYSTEM }

    suspend fun setTimeFormat(value: String) {
        context.dataStore.edit { it[Keys.TIME_FORMAT] = value }
    }

    /** The chosen display-currency ISO code (e.g. "INR"); display-only, never stored in expense JSON. */
    val currencyCode: Flow<String> =
        context.dataStore.data.map { it[Keys.CURRENCY] ?: Currencies.DEFAULT_CODE }

    suspend fun setCurrencyCode(value: String) {
        context.dataStore.edit { it[Keys.CURRENCY] = value }
    }

    // ---------- backup nudge (B-6) ----------

    val backupNudge: Flow<String> =
        context.dataStore.data.map { it[Keys.BACKUP_NUDGE] ?: BackupNudge.MONTHLY }

    suspend fun setBackupNudge(value: String) {
        context.dataStore.edit { it[Keys.BACKUP_NUDGE] = value }
    }

    val lastNudgeAt: Flow<Long> =
        context.dataStore.data.map { it[Keys.LAST_NUDGE_AT] ?: 0L }

    suspend fun setLastNudgeAt(value: Long) {
        context.dataStore.edit { it[Keys.LAST_NUDGE_AT] = value }
    }

    // ---------- Secure key material (separate file, B-8) ----------

    val secureSalt: Flow<String?> = context.secureKeysStore.data.map { it[SecureKeys.SALT] }
    val secureMethod: Flow<String?> = context.secureKeysStore.data.map { it[SecureKeys.METHOD] }
    val secureWrapPw: Flow<String?> = context.secureKeysStore.data.map { it[SecureKeys.WRAP_PW] }
    val secureWrapBio: Flow<String?> = context.secureKeysStore.data.map { it[SecureKeys.WRAP_BIO] }

    suspend fun setSecureConfig(salt: String, method: String, wrapPw: String) {
        context.secureKeysStore.edit {
            it[SecureKeys.SALT] = salt
            it[SecureKeys.METHOD] = method
            it[SecureKeys.WRAP_PW] = wrapPw
        }
    }

    suspend fun setSecureWrapBio(value: String?) {
        context.secureKeysStore.edit {
            if (value == null) it.remove(SecureKeys.WRAP_BIO)
            else it[SecureKeys.WRAP_BIO] = value
        }
    }

    val secureBioStreak: Flow<Int> =
        context.secureKeysStore.data.map { it[SecureKeys.BIO_STREAK] ?: 0 }

    suspend fun setSecureBioStreak(value: Int) {
        context.secureKeysStore.edit { it[SecureKeys.BIO_STREAK] = value }
    }
}
