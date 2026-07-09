package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * FEATURE UNDER TEST: Vault path survival across version updates.
 *
 * The vault folder URI is stored in Jetpack DataStore. Android keeps an app's
 * DataStore files across APK updates — BUT only if the app keeps reading the
 * SAME preferences file and the SAME key. If a future refactor renamed either
 * literal, every updated install would "forget" its vault folder and wrongly
 * re-prompt the user (the exact bug this suite exists to prevent).
 *
 * These tests pin the two literals as a frozen persistence contract. If one of
 * them fails after a code change, the change breaks update persistence and
 * must either be reverted or shipped together with a data migration.
 */
class SettingsStoreContractTest {

    /** The DataStore file name must never change: "settings" → settings.preferences_pb on disk. */
    @Test
    fun dataStoreFileName_isFrozen() {
        assertEquals("settings", DATASTORE_NAME)
    }

    /** The preference key holding the vault folder URI must never change. */
    @Test
    fun vaultUriKey_isFrozen() {
        assertEquals("vault_uri", VAULT_URI_KEY)
    }

    /** The section-order key is now part of the contract (A-2) — a rename loses layouts. */
    @Test
    fun sectionOrderKey_isFrozen() {
        assertEquals("section_order", SECTION_ORDER_KEY)
    }

    /** Secure key material lives in its own DataStore file (B-8); its name is a contract too. */
    @Test
    fun secureKeysFileName_isFrozen() {
        assertEquals("secure_keys", SECURE_KEYS_NAME)
    }
}
