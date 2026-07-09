package com.petika.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Ordered, idempotent, resumable vault-layout migrations. Each step does exactly
 * one generation's changes and is safe to re-run on a vault already in the target
 * state. Restore, a normal app update over an existing vault, and a fresh install
 * all flow through the same registry via [runPending]; the [VaultSchema] marker is
 * advanced after each step so an interrupted upgrade continues where it left off.
 *
 * Rules for future steps: never delete user data (move/rename/rewrite only);
 * additive-safe (idempotent); ship each with a fixture test.
 */
object VaultMigrations {

    /** Current vault-layout generation. Bump when adding a step. */
    const val CURRENT_SCHEMA = 2

    interface Step {
        val from: Int
        suspend fun apply(context: Context)
    }

    private val STEPS: List<Step> = listOf(Step0to1Layout, Step1to2Notes)

    suspend fun runPending(context: Context) {
        var cur = VaultSchema.read(context)
        if (cur >= CURRENT_SCHEMA) return
        for (step in STEPS.sortedBy { it.from }) {
            if (step.from < cur || step.from >= CURRENT_SCHEMA) continue
            step.apply(context)
            cur = step.from + 1
            VaultSchema.write(context, cur)
        }
    }

    /** Step 0→1: the original loose-root-JSON + VoiceNotes/ relocation. */
    private object Step0to1Layout : Step {
        override val from = 0
        override suspend fun apply(context: Context) {
            VaultBootstrap.migrateLegacyLayout(context)
        }
    }

    /** Step 1→2: split the single `Notes/notes.json` into one `.md` file per note. */
    private object Step1to2Notes : Step {
        override val from = 1
        override suspend fun apply(context: Context) = migrateNotesToMarkdown(context)
    }

    /**
     * Notes migration (resumable): write each note as `<slug>-<shortId>.md` (skip if it
     * already exists), then — only after all are written — rename `notes.json` to
     * `notes.json.migrated` (kept as a rollback artifact, never deleted).
     */
    private suspend fun migrateNotesToMarkdown(context: Context) = withContext(Dispatchers.IO) {
        val folder = listOf(VaultBootstrap.NOTES_FOLDER)
        val notesDir = VaultJson.folder(context, folder) ?: return@withContext
        if (notesDir.findFile("notes.json") == null) return@withContext  // nothing to migrate

        val text = VaultJson.readIn(context, VaultBootstrap.NOTES_FOLDER, "notes.json")
        if (text.isNullOrBlank()) {
            VaultJson.renameAt(context, folder, "notes.json", "notes.json.migrated")
            return@withContext
        }

        val plan = runCatching { NotesMarkdown.migrationPlan(text) }.getOrDefault(emptyList())
        var allOk = true
        for ((fileName, content) in plan) {
            if (notesDir.findFile(fileName) != null) continue       // idempotent / resume
            runCatching {
                VaultJson.writeAtomicAt(context, folder, fileName, content, "text/markdown")
            }.onFailure { allOk = false }
        }
        if (allOk) VaultJson.renameAt(context, folder, "notes.json", "notes.json.migrated")
    }
}
