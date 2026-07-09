package com.petika.app.data

/**
 * Decides whether the mandatory vault-folder setup screen must block the app.
 *
 * Rules:
 *  - Fresh install (no stored URI)            → setup required.
 *  - Stored URI present and folder writable   → setup NOT required. This is the
 *    critical version-update path: DataStore and the persisted SAF permission
 *    both survive APK updates, so an updated app must go straight in without
 *    re-prompting.
 *  - Stored URI present but folder unreachable (deleted, SD card removed,
 *    permission revoked)                       → setup required again, because
 *    every section would otherwise silently fail to save.
 */
object VaultGate {

    fun needsSetup(storedUri: String?, treeAccessible: Boolean): Boolean =
        storedUri == null || !treeAccessible
}
