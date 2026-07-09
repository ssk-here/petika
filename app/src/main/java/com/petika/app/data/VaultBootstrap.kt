package com.petika.app.data

import android.content.Context
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileOutputStream

/**
 * Owns the vault's folder structure — the philosophy layout:
 *
 *   Vault/
 *     Documents/  Photos/  Videos/          (user files)
 *     Memories/                             (memories.json + attachments)
 *     Voice/                                (all voice recordings)
 *     Notes/                                (notes.json)
 *     Expenses/                             (one JSON per month)
 *     Data/                                 (calendar/diary/health/todo/links/reminders JSON)
 *     Backups/                              (zips)
 *
 * These INTERNAL folders are created automatically on every app start (the
 * user is never asked) and cannot be renamed or deleted from the Vault UI.
 * All module JSON lives inside them so users can point any analysis tool at
 * the Data/ and Expenses/ folders and get reports.
 *
 * [ensure] also migrates older vaults: JSON files that used to sit loose in
 * the vault root move into their folders, and the legacy VoiceNotes/ folder
 * merges into Voice/.
 */
object VaultBootstrap {

    const val MEMORIES_FOLDER = "Memories"
    const val VOICE_FOLDER = "Voice"
    const val NOTES_FOLDER = "Notes"
    const val EXPENSES_FOLDER = "Expenses"
    const val DATA_FOLDER = "Data"
    const val BACKUPS_FOLDER = "Backups"

    private const val LEGACY_VOICE_FOLDER = "VoiceNotes"

    /**
     * Set once [ensure] has run for the current process. While false, repo loads
     * probe the legacy vault-root location as a fallback; once true they skip that
     * probe, since migration has moved everything into its folder (P2-16).
     */
    @Volatile
    var migrated: Boolean = false
        private set

    /** Internal folders (name → vault-index description). Undeletable in the Vault UI. */
    val INTERNAL_FOLDERS: Map<String, String> = linkedMapOf(
        "Documents" to "Identity documents, insurance, warranties, certificates",
        "Photos" to "Precious photos you never want to lose",
        "Videos" to "Important videos, safely kept",
        MEMORIES_FOLDER to "Your life's special moments",
        VOICE_FOLDER to "Voice recordings and quick captures",
        NOTES_FOLDER to "Your notes (notes.json)",
        EXPENSES_FOLDER to "Monthly expense JSON files — point any analysis tool here for spending reports",
        DATA_FOLDER to "Calendar, diary, health, todo, links and reminder data (JSON)",
        BACKUPS_FOLDER to "Backup zips created by Zip data"
    )

    /** Module JSON files that live in Data/. */
    val DATA_FILES: Set<String> = setOf(
        "calendar.json", "diary.json", "health.json",
        "todo.json", "links.json", "reminders.json"
    )

    fun isInternal(folderName: String?): Boolean = folderName in INTERNAL_FOLDERS

    /** Create missing internal folders, run pending layout migrations, seed descriptions. */
    suspend fun ensure(context: Context) {
        val root = VaultJson.vaultRoot(context) ?: return
        var createdAny = false
        withContext(Dispatchers.IO) {
            INTERNAL_FOLDERS.keys.forEach { name ->
                if (root.findFile(name) == null) {
                    root.createDirectory(name)
                    createdAny = true
                }
            }
        }
        // Legacy-layout move is Step 0→1; per-note markdown split is Step 1→2 (VaultMigrations).
        VaultMigrations.runPending(context)
        VaultIndex.seedMissingDescriptions(context, INTERNAL_FOLDERS, syncIfUnchanged = createdAny)
        migrated = true
    }

    /** Move root-level JSONs and VoiceNotes/ files into the new structure (copy + delete; never overwrites). */
    internal suspend fun migrateLegacyLayout(context: Context) =
        withContext(Dispatchers.IO) {
            val root = VaultJson.vaultRoot(context) ?: return@withContext
            val resolver = context.contentResolver

            fun folder(name: String): DocumentFile? =
                root.findFile(name)?.takeIf { it.isDirectory }

            // Copy to a temp name, fsync, rename to the final name only on success,
            // THEN delete the source. An interrupted copy leaves only a `.migrating-*`
            // temp (cleaned next run) — never a partial file at the final name that
            // would block re-migration of the still-complete legacy source (P0-4).
            fun moveFile(file: DocumentFile, target: DocumentFile) {
                val name = file.name ?: return
                if (target.findFile(name) != null) return          // already migrated
                val tmpName = ".migrating-$name"
                target.findFile(tmpName)?.delete()                 // drop a stale partial
                val mime =
                    if (name.endsWith(".json")) "application/json"
                    else resolver.getType(file.uri) ?: "application/octet-stream"
                val dest = target.createFile(mime, tmpName) ?: return
                val copied = runCatching {
                    resolver.openInputStream(file.uri)?.use { input ->
                        resolver.openFileDescriptor(dest.uri, "rwt")?.use { pfd ->
                            FileOutputStream(pfd.fileDescriptor).use { out ->
                                input.copyTo(out)
                                out.flush()
                                runCatching { pfd.fileDescriptor.sync() }
                            }
                        }
                    }
                    true
                }.getOrDefault(false)
                val renamed = copied && runCatching {
                    DocumentsContract.renameDocument(resolver, dest.uri, name) != null
                }.getOrDefault(false)
                if (renamed) file.delete() else dest.delete()      // commit or roll back
            }

            val notes = folder(NOTES_FOLDER)
            val expenses = folder(EXPENSES_FOLDER)
            val data = folder(DATA_FOLDER)
            val voice = folder(VOICE_FOLDER)

            root.listFiles().filter { !it.isDirectory }.forEach { f ->
                val name = f.name ?: return@forEach
                when {
                    name == "notes.json" -> notes?.let { moveFile(f, it) }
                    name.startsWith("expenses-") && name.endsWith(".json") ->
                        expenses?.let { moveFile(f, it) }
                    name in DATA_FILES -> data?.let { moveFile(f, it) }
                }
            }

            root.findFile(LEGACY_VOICE_FOLDER)?.takeIf { it.isDirectory }?.let { legacy ->
                voice?.let { v -> legacy.listFiles().forEach { moveFile(it, v) } }
                if (legacy.listFiles().isEmpty()) legacy.delete()
            }
        }
}
