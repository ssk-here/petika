package com.petika.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FEATURE UNDER TEST: Mandatory vault-folder onboarding gate.
 *
 * The app cannot run without a vault folder — every section stores its JSON
 * there. [VaultGate.needsSetup] is the single decision point for whether the
 * blocking "Choose vault folder" screen is shown on launch.
 *
 * The most important guarantee tested here is UPDATE PERSISTENCE: when the
 * user updates the app to a new version, the vault URI stored in DataStore and
 * the persisted storage permission both survive, so the gate must let the user
 * straight in — never prompt again after an update.
 */
class VaultGateTest {

    /** Fresh install: no stored folder → the setup screen MUST be shown. */
    @Test
    fun freshInstall_requiresSetup() {
        assertTrue(VaultGate.needsSetup(storedUri = null, treeAccessible = false))
    }

    /**
     * CRITICAL — version update: the previously chosen folder is still stored
     * and still accessible, so the user must NOT be prompted again.
     * (DataStore contents and persisted SAF permissions survive APK updates;
     * this test pins the gate's behavior for that state.)
     */
    @Test
    fun afterVersionUpdate_existingAccessibleVault_doesNotPromptAgain() {
        assertFalse(
            VaultGate.needsSetup(
                storedUri = "content://com.android.externalstorage.documents/tree/primary%3ADocuments",
                treeAccessible = true
            )
        )
    }

    /** The folder was deleted or its permission revoked → data can no longer be saved, so setup must be requested again. */
    @Test
    fun storedButUnreachableVault_requiresSetupAgain() {
        assertTrue(
            VaultGate.needsSetup(
                storedUri = "content://com.android.externalstorage.documents/tree/primary%3ADeleted",
                treeAccessible = false
            )
        )
    }
}
