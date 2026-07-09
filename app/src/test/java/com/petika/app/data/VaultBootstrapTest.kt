package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: Vault section — the philosophy folder-structure contract.
 *
 * The Petika philosophy prescribes a fixed, human-readable vault layout:
 * Documents / Photos / Videos / Memories / Voice / Notes / Expenses /
 * Backups (plus Data/ for cross-module JSON). VaultBootstrap creates these
 * on every launch, protects them from rename/delete in the Vault UI, and
 * migrates legacy vaults (loose root JSONs, VoiceNotes/) into the structure.
 * These tests freeze that contract — renaming a constant would silently
 * strand existing users' data.
 */
class VaultBootstrapTest {

    /** FROZEN CONTRACT: every folder the philosophy prescribes must exist in the internal set. */
    @Test
    fun internalFolders_containThePhilosophyLayout() {
        val philosophy = listOf(
            "Documents", "Photos", "Videos", "Memories",
            "Voice", "Notes", "Expenses", "Backups"
        )
        philosophy.forEach { name ->
            assertTrue("Philosophy folder '$name' missing", name in VaultBootstrap.INTERNAL_FOLDERS)
        }
        assertTrue(VaultBootstrap.DATA_FOLDER in VaultBootstrap.INTERNAL_FOLDERS)
    }

    /** FROZEN CONTRACT: the folder-name constants modules write into must never drift. */
    @Test
    fun folderConstants_areFrozen() {
        assertEquals("Memories", VaultBootstrap.MEMORIES_FOLDER)
        assertEquals("Voice", VaultBootstrap.VOICE_FOLDER)
        assertEquals("Notes", VaultBootstrap.NOTES_FOLDER)
        assertEquals("Expenses", VaultBootstrap.EXPENSES_FOLDER)
        assertEquals("Data", VaultBootstrap.DATA_FOLDER)
        assertEquals("Backups", VaultBootstrap.BACKUPS_FOLDER)
    }

    /** Every module JSON that belongs in Data/ must be listed so migration catches it. */
    @Test
    fun dataFiles_coverAllCrossModuleJson() {
        assertEquals(
            setOf(
                "calendar.json", "diary.json", "health.json",
                "todo.json", "links.json", "reminders.json"
            ),
            VaultBootstrap.DATA_FILES
        )
    }

    /** Every Data/ file name must end in .json — the "point any tool at this folder" promise. */
    @Test
    fun dataFiles_allJsonSuffixed() {
        VaultBootstrap.DATA_FILES.forEach { assertTrue("$it must be .json", it.endsWith(".json")) }
    }

    /** Internal folders are protected; user-created folders are not. */
    @Test
    fun isInternal_protectsSystemFoldersOnly() {
        assertTrue(VaultBootstrap.isInternal("Documents"))
        assertTrue(VaultBootstrap.isInternal("Memories"))
        assertTrue(VaultBootstrap.isInternal("Data"))
        assertFalse(VaultBootstrap.isInternal("My Tax Papers"))
        assertFalse(VaultBootstrap.isInternal(null))
    }

    /** Protection is case-sensitive by design — a user folder "documents" is their own, deletable. */
    @Test
    fun isInternal_isCaseSensitive() {
        assertFalse(VaultBootstrap.isInternal("documents"))
        assertFalse(VaultBootstrap.isInternal("DATA"))
    }

    /** Every internal folder must ship a non-blank description for vault-index.json. */
    @Test
    fun internalFolders_allHaveDescriptions() {
        VaultBootstrap.INTERNAL_FOLDERS.forEach { (name, desc) ->
            assertTrue("Folder '$name' has a blank description", desc.isNotBlank())
        }
    }

    /** Exactly nine internal folders — additions are deliberate design decisions, not accidents. */
    @Test
    fun internalFolders_countIsNine() {
        assertEquals(9, VaultBootstrap.INTERNAL_FOLDERS.size)
    }

    /** No internal folder name contains path separators or characters SAF providers reject. */
    @Test
    fun folderNames_areFilesystemSafe() {
        VaultBootstrap.INTERNAL_FOLDERS.keys.forEach { name ->
            assertFalse("'$name' contains illegal chars", name.any { it in "/\\:*?\"<>|" })
            assertTrue("'$name' must not be blank", name.isNotBlank())
        }
    }

    /** Expense month files (expenses-YYYY-MM.json) are matched by prefix, not listed in DATA_FILES. */
    @Test
    fun expenseFiles_areNotDataFiles() {
        assertFalse("expenses-2026-07.json" in VaultBootstrap.DATA_FILES)
        assertTrue("expenses-2026-07.json".startsWith("expenses-")) // the migration's prefix rule
    }
}
