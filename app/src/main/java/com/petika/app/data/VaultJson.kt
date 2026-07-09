package com.petika.app.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * Reads/writes the small JSON files stored in the user's chosen vault folder.
 *
 * All access is crash-safe and serialized:
 *  - writes go through [AtomicJson.writeAtomic] (temp-file + rename), so a crash
 *    can never leave a half-written file (P0-1);
 *  - loads go through [AtomicJson.loadOrQuarantine], so an unparseable file is set
 *    aside rather than silently reset-then-overwritten (P0-2);
 *  - every file path has its own [Mutex], so two writers (e.g. Home quick-capture
 *    and an open section screen, or a broadcast receiver and the UI) can't interleave
 *    a read-modify-write and lose one of the mutations (P0-3).
 */
object VaultJson {

    private val STAMP = DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss")

    private val locks = ConcurrentHashMap<String, Mutex>()
    private fun lockFor(key: String): Mutex = locks.getOrPut(key) { Mutex() }
    private fun stamp() = LocalDateTime.now().format(STAMP)

    // Held exclusively by a backup while it streams the vault, and by every write
    // for its (brief) duration, so a backup captures a point-in-time snapshot rather
    // than files mid-mutation across sections (P0-6).
    private val backupGate = Mutex()

    /** Run [block] with all vault writes paused — used by the backup streamer. */
    suspend fun <T> withBackupLock(block: suspend () -> T): T = backupGate.withLock { block() }

    suspend fun vaultRoot(context: Context): DocumentFile? {
        val uriStr = SettingsStore(context).vaultUri.first() ?: return null
        return DocumentFile.fromTreeUri(context, Uri.parse(uriStr))
    }

    /** Find (or create) a top-level folder inside the vault, e.g. "Memories". */
    suspend fun subFolder(context: Context, name: String): DocumentFile? {
        val root = vaultRoot(context) ?: return null
        return root.findFile(name)?.takeIf { it.isDirectory } ?: root.createDirectory(name)
    }

    // ---------- root-level files (vault-index.json etc.) ----------

    suspend fun read(context: Context, fileName: String): String? =
        lockFor(fileName).withLock {
            val root = vaultRoot(context) ?: return@withLock null
            AtomicJson.readRecovering(SafArea(context, root), fileName)
        }

    suspend fun write(context: Context, fileName: String, content: String) {
        backupGate.withLock {
            lockFor(fileName).withLock {
                val root = vaultRoot(context) ?: return@withLock
                AtomicJson.writeAtomic(SafArea(context, root), fileName, content)
            }
        }
    }

    // ---------- files inside an internal folder (Data/, Notes/, Expenses/…) ----------

    suspend fun readIn(context: Context, folderName: String, fileName: String): String? =
        lockFor("$folderName/$fileName").withLock {
            val dir = subFolder(context, folderName) ?: return@withLock null
            AtomicJson.readRecovering(SafArea(context, dir), fileName)
        }

    suspend fun writeIn(context: Context, folderName: String, fileName: String, content: String) {
        backupGate.withLock {
            lockFor("$folderName/$fileName").withLock {
                val dir = subFolder(context, folderName) ?: return@withLock
                AtomicJson.writeAtomic(SafArea(context, dir), fileName, content)
            }
        }
    }

    /**
     * Crash-safe, quarantine-aware load for repos. Reads [fileName] from [folderName]
     * (falling back to the legacy vault-root location for pre-migration vaults),
     * parses it, and on a parse failure moves the bytes aside and returns [empty]
     * while recording a [QuarantineLog] notice tagged [section].
     */
    suspend fun <T> loadIn(
        context: Context,
        folderName: String,
        fileName: String,
        section: String,
        empty: T,
        parse: (String) -> T
    ): T = lockFor("$folderName/$fileName").withLock {
        val dir = subFolder(context, folderName) ?: return@withLock empty
        val folderArea = SafArea(context, dir)
        // Pre-migration vaults kept these files loose in the root. Once migration has
        // run this process (P2-16) the probe is skipped — the folder is authoritative.
        val area = when {
            folderArea.exists(fileName) || folderArea.exists(fileName + AtomicJson.TMP_SUFFIX) -> folderArea
            VaultBootstrap.migrated -> folderArea
            else -> vaultRoot(context)?.let { SafArea(context, it) } ?: folderArea
        }
        val result = AtomicJson.loadOrQuarantine(area, fileName, empty, stamp(), parse)
        if (result.quarantined) QuarantineLog.record(section, fileName, result.corruptFile)
        result.value
    }

    // ---------- nested folders (Notes/*.md, Channels/<id>/*.json) ----------

    /** Navigate to (creating if needed) a nested folder under the vault, e.g. ["Channels","abc"]. */
    suspend fun folder(context: Context, path: List<String>): DocumentFile? {
        var dir = vaultRoot(context) ?: return null
        for (seg in path) {
            dir = dir.findFile(seg)?.takeIf { it.isDirectory } ?: dir.createDirectory(seg) ?: return null
        }
        return dir
    }

    /** Navigate to a nested folder WITHOUT creating anything; null if any segment is missing. */
    suspend fun existingFolder(context: Context, path: List<String>): DocumentFile? {
        var dir = vaultRoot(context) ?: return null
        for (seg in path) dir = dir.findFile(seg)?.takeIf { it.isDirectory } ?: return null
        return dir
    }

    private fun keyOf(path: List<String>, fileName: String) = path.joinToString("/") + "/" + fileName

    /** File names (non-directory, sidecars excluded) inside a nested folder. */
    suspend fun listAt(context: Context, path: List<String>): List<String> {
        val dir = folder(context, path) ?: return emptyList()
        return dir.listFiles()
            .filter { !it.isDirectory }
            .mapNotNull { it.name }
            .filterNot { AtomicJson.isSidecar(it) }
    }

    suspend fun readAt(context: Context, path: List<String>, fileName: String): String? =
        lockFor(keyOf(path, fileName)).withLock {
            val dir = folder(context, path) ?: return@withLock null
            AtomicJson.readRecovering(SafArea(context, dir), fileName)
        }

    suspend fun writeAtomicAt(
        context: Context,
        path: List<String>,
        fileName: String,
        content: String,
        mime: String = "application/json"
    ) {
        backupGate.withLock {
            lockFor(keyOf(path, fileName)).withLock {
                val dir = folder(context, path) ?: return@withLock
                AtomicJson.writeAtomic(SafArea(context, dir, mime), fileName, content)
            }
        }
    }

    suspend fun <T> loadAt(
        context: Context,
        path: List<String>,
        fileName: String,
        section: String,
        empty: T,
        parse: (String) -> T
    ): T = lockFor(keyOf(path, fileName)).withLock {
        val dir = folder(context, path) ?: return@withLock empty
        val result = AtomicJson.loadOrQuarantine(SafArea(context, dir), fileName, empty, stamp(), parse)
        if (result.quarantined) QuarantineLog.record(section, fileName, result.corruptFile)
        result.value
    }

    suspend fun deleteAt(context: Context, path: List<String>, fileName: String) {
        backupGate.withLock {
            lockFor(keyOf(path, fileName)).withLock {
                folder(context, path)?.findFile(fileName)?.delete()
            }
        }
    }

    suspend fun renameAt(context: Context, path: List<String>, from: String, to: String): Boolean =
        backupGate.withLock {
            lockFor(keyOf(path, from)).withLock {
                val dir = folder(context, path) ?: return@withLock false
                if (dir.findFile(from) == null || dir.findFile(to) != null) return@withLock false
                runCatching {
                    DocumentsContract.renameDocument(context.contentResolver, dir.findFile(from)!!.uri, to) != null
                }.getOrDefault(false)
            }
        }

    /** Delete a nested folder and everything in it. */
    suspend fun deleteFolder(context: Context, path: List<String>) {
        backupGate.withLock { folder(context, path)?.delete() }
    }

    /**
     * SAF-backed [FileArea] over one DocumentFile directory. Uses a durable write
     * (flush + fsync) so [AtomicJson.writeAtomic]'s temp file is really on disk
     * before the rename that commits it.
     */
    private class SafArea(
        private val context: Context,
        private val dir: DocumentFile,
        private val defaultMime: String = "application/json"
    ) : FileArea {

        private val resolver = context.contentResolver

        override fun exists(name: String): Boolean = dir.findFile(name) != null

        override fun read(name: String): String? {
            val f = dir.findFile(name) ?: return null
            return runCatching {
                resolver.openInputStream(f.uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull()
        }

        override fun writeWhole(name: String, content: String) {
            val f = dir.findFile(name) ?: dir.createFile(defaultMime, name) ?: return
            runCatching {
                val bytes = content.toByteArray(Charsets.UTF_8)
                // "rwt" truncates; FileOutputStream lets us fsync for real durability.
                resolver.openFileDescriptor(f.uri, "rwt")?.use { pfd ->
                    FileOutputStream(pfd.fileDescriptor).use { out ->
                        out.write(bytes)
                        out.flush()
                        runCatching { pfd.fileDescriptor.sync() }
                    }
                } ?: resolver.openOutputStream(f.uri, "wt")?.use { it.write(bytes) }
            }
        }

        override fun delete(name: String) {
            dir.findFile(name)?.delete()
        }

        override fun rename(from: String, to: String): Boolean {
            val f = dir.findFile(from) ?: return false
            if (dir.findFile(to) != null) return false          // SAF won't overwrite
            return runCatching {
                DocumentsContract.renameDocument(resolver, f.uri, to) != null
            }.getOrDefault(false)
        }

        override fun list(): List<String> = dir.listFiles().mapNotNull { it.name }
    }
}
