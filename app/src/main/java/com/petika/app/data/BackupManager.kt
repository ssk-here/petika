package com.petika.app.data

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Zips all vault data (every JSON file + all Vault folders) into
 * Backups/petika-backup-<date>_<hour>-<minute>.zip inside the vault.
 * secure.txt IS included since v2: the file is self-contained (salt + wrapped
 * key travel inside it), so it stays encrypted in the zip and can only be
 * opened with the user's Secure password — safe to back up, restorable on a
 * new phone.
 */
object BackupManager {

    const val BACKUP_DIR = "Backups"
    private const val SAFETY_MARGIN_BYTES = 10L * 1024 * 1024 // 10 MB

    /** Folders excluded from a "JSON + Documents only" backup (they barely compress). */
    private val MEDIA_FOLDERS = setOf("Photos", "Videos", VaultBootstrap.MEMORIES_FOLDER)

    // STRICT + 'uuuu' so impossible dates (e.g. 29 Feb in a non-leap year in a
    // hand-renamed file) are rejected instead of silently shifted to 28 Feb.
    private val STAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm")
        .withResolverStyle(ResolverStyle.STRICT)

    /** The current vault-JSON schema generation (R-1c / R-2h). Bump when the layout changes. */
    const val CURRENT_SCHEMA = 1

    const val MANIFEST_FILE = "backup-manifest.json"

    // Matches both the versioned name (petika-backup-v1-2026-07-09_14-30.zip) and the
    // legacy un-versioned name (petika-backup-2026-07-09_14-30.zip → versionCode null).
    private val NAME_RE = Regex("""petika-backup-(?:v(\d+)-)?(\d{4}-\d{2}-\d{2}_\d{2}-\d{2})(?:\.zip)?""")

    private val _inProgress = MutableStateFlow(false)
    val inProgress: StateFlow<Boolean> = _inProgress.asStateFlow()

    /** Parsed metadata from a backup file name (R-1b). versionCode null = legacy/v1-era. */
    data class BackupInfo(
        val fileName: String,
        val versionCode: Int?,
        val date: LocalDateTime?,
        val sizeBytes: Long
    )

    fun parseBackupInfo(fileName: String, sizeBytes: Long): BackupInfo {
        val m = NAME_RE.matchEntire(fileName)
        val version = m?.groupValues?.getOrNull(1)?.toIntOrNull()
        val date = m?.groupValues?.getOrNull(2)
            ?.let { runCatching { LocalDateTime.parse(it, STAMP) }.getOrNull() }
        return BackupInfo(fileName, version, date, sizeBytes)
    }

    /** Existing backups, newest first — sorted by parsed DATE (the v-prefix breaks name sorting, R-1b). */
    suspend fun listBackups(context: Context): List<Pair<String, Long>> {
        val root = VaultJson.vaultRoot(context) ?: return emptyList()
        val dir = root.findFile(BACKUP_DIR) ?: return emptyList()
        return dir.listFiles()
            .filter { !it.isDirectory && it.name?.endsWith(".zip") == true }
            .map { (it.name ?: "") to it.length() }
            .sortedByDescending { parseBackupInfo(it.first, it.second).date ?: LocalDateTime.MIN }
    }

    /** Epoch ms of the newest backup, or null if none — used by the backup nudge (B-6). */
    suspend fun newestBackupMillis(context: Context): Long? {
        val newest = listBackups(context).firstOrNull() ?: return null
        return parseBackupInfo(newest.first, newest.second).date
            ?.atZone(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
    }

    /** "petika-backup-v1-2026-07-07_21-45.zip" → "7 Jul 2026, 21:45" (null if unparseable). */
    fun parseBackupDate(fileName: String): String? =
        parseBackupInfo(fileName, 0).date
            ?.format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))

    private fun appVersionCode(context: Context): Int = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
    }.getOrDefault(1)

    private fun appVersionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
    }.getOrDefault("1.0")

    /** Human-readable filesystem path of the vault (best effort from the SAF URI). */
    suspend fun prettyVaultPath(context: Context, sub: String = ""): String {
        val uriStr = SettingsStore(context).vaultUri.first() ?: return "(vault not set up)"
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(Uri.parse(uriStr))
            val base =
                if (docId.startsWith("primary:"))
                    "Internal storage/" + docId.removePrefix("primary:")
                else docId.replace(':', '/')
            if (sub.isEmpty()) base else "$base/$sub"
        }.getOrDefault(uriStr)
    }

    /** Whether a folder/file is skipped for this backup mode (Backups always; media when excluded). */
    private fun skipDir(name: String, atRoot: Boolean, includeMedia: Boolean): Boolean =
        (atRoot && name == BACKUP_DIR) || (!includeMedia && name in MEDIA_FOLDERS)

    /** Estimated uncompressed size of the backup; the zip is ≈ this for media-heavy vaults. */
    suspend fun estimateBackupBytes(context: Context, includeMedia: Boolean = true): Long =
        withContext(Dispatchers.IO) {
            val root = VaultJson.vaultRoot(context) ?: return@withContext 0L
            estimateSize(root, atRoot = true, includeMedia = includeMedia)
        }

    /** On success returns the backup's display path. */
    suspend fun createBackup(
        context: Context,
        includeMedia: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        val root = VaultJson.vaultRoot(context)
            ?: return@withContext Result.failure(Exception("Set up the Vault first."))

        if (!_inProgress.compareAndSet(false, true)) {
            return@withContext Result.failure(Exception("A backup is already in progress."))
        }
        try {
            val fileName =
                "petika-backup-v${appVersionCode(context)}-" + LocalDateTime.now().format(STAMP) + ".zip"
            val backupsDir = root.findFile(BACKUP_DIR)
                ?: root.createDirectory(BACKUP_DIR)
                ?: return@withContext Result.failure(Exception("Could not create the Backups folder."))

            if (backupsDir.findFile(fileName) != null) {
                return@withContext Result.failure(
                    Exception("A backup was already created this minute. Please wait a minute and try again.")
                )
            }

            // The zip ≈ uncompressed size (media barely compresses), so guard on that + margin.
            val dataSize = estimateSize(root, atRoot = true, includeMedia = includeMedia)
            val free = runCatching {
                StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
            }.getOrDefault(Long.MAX_VALUE)
            if (free < dataSize + SAFETY_MARGIN_BYTES) {
                return@withContext Result.failure(
                    Exception(
                        "Not enough storage space: backup needs about " +
                            "${(dataSize + SAFETY_MARGIN_BYTES) / (1024 * 1024)} MB free."
                    )
                )
            }

            val zipDoc = backupsDir.createFile("application/zip", fileName)
                ?: return@withContext Result.failure(Exception("Could not create the zip file."))
            val resolver = context.contentResolver

            // Pause writes for the stream so the zip is a single point in time (P0-6).
            VaultJson.withBackupLock {
                resolver.openOutputStream(zipDoc.uri)?.use { out ->
                    ZipOutputStream(out).use { zos ->
                        // Truth about the backup lives in the payload, not the filename (R-1c).
                        val manifest = org.json.JSONObject()
                            .put("app_versionCode", appVersionCode(context))
                            .put("app_versionName", appVersionName(context))
                            .put("created", LocalDateTime.now().toString())
                            .put("schema", VaultMigrations.CURRENT_SCHEMA)
                            .toString(2)
                        zos.putNextEntry(ZipEntry(MANIFEST_FILE))
                        zos.write(manifest.toByteArray(Charsets.UTF_8))
                        zos.closeEntry()

                        fun addDir(dir: DocumentFile, prefix: String, atRoot: Boolean) {
                            dir.listFiles().forEach { f ->
                                val name = f.name ?: return@forEach
                                if (f.isDirectory) {
                                    if (skipDir(name, atRoot, includeMedia)) return@forEach
                                    addDir(f, "$prefix$name/", atRoot = false)
                                } else {
                                    // Skip the crash-safety sidecars — they're transient.
                                    if (AtomicJson.isSidecar(name)) return@forEach
                                    zos.putNextEntry(ZipEntry(prefix + name))
                                    resolver.openInputStream(f.uri)?.use { it.copyTo(zos) }
                                    zos.closeEntry()
                                }
                            }
                        }
                        addDir(root, "", atRoot = true)
                    }
                } ?: return@withBackupLock Result.failure<String>(Exception("Could not write the zip file."))
                Result.success(prettyVaultPath(context, "$BACKUP_DIR/$fileName"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _inProgress.value = false
        }
    }

    private fun estimateSize(dir: DocumentFile, atRoot: Boolean, includeMedia: Boolean): Long =
        dir.listFiles().sumOf { f ->
            val name = f.name ?: ""
            when {
                f.isDirectory && skipDir(name, atRoot, includeMedia) -> 0L
                f.isDirectory -> estimateSize(f, atRoot = false, includeMedia = includeMedia)
                AtomicJson.isSidecar(name) -> 0L
                else -> f.length()
            }
        }

    // ---------- restore (P1-1 / R-2) ----------

    /** Thrown when a zip was made by a newer app version — the UI offers an update path (R-2b.3). */
    class NewerBackupException(val zipVersionCode: Int) :
        Exception("This backup was made with a newer version of Petika.")

    /** Pure version gate (R-2b.3): a backup newer than the installed app is blocked. */
    fun versionGateBlocks(zipVersionCode: Int?, installedVersionCode: Int): Boolean =
        zipVersionCode != null && zipVersionCode > installedVersionCode

    /** Reject zip-slip: absolute paths, drive prefixes, or any ".." segment (R-2c). */
    private fun isSafeEntryPath(path: String): Boolean {
        if (path.startsWith("/") || path.startsWith("\\") || path.contains(":")) return false
        return path.split('/').none { it == ".." }
    }

    /** Read backup-manifest.json from the zip without extracting anything (R-2b.2). */
    private fun readManifest(context: Context, zipUri: Uri): org.json.JSONObject? = runCatching {
        context.contentResolver.openInputStream(zipUri)?.use { raw ->
            ZipInputStream(raw).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.substringAfterLast('/') == MANIFEST_FILE) {
                        return@runCatching org.json.JSONObject(zis.readBytes().toString(Charsets.UTF_8))
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        null
    }.getOrNull()

    /**
     * True if the vault already holds real content (any user file or module JSON,
     * ignoring the auto-created empty folders, the index and the Backups folder).
     * v1 restores only into an empty vault, so the UI blocks restore when this is true.
     */
    suspend fun vaultHasContent(context: Context): Boolean = withContext(Dispatchers.IO) {
        val root = VaultJson.vaultRoot(context) ?: return@withContext false
        fun hasFiles(dir: DocumentFile): Boolean =
            dir.listFiles().any { f ->
                val n = f.name ?: return@any false
                when {
                    f.isDirectory -> hasFiles(f)
                    AtomicJson.isSidecar(n) -> false
                    else -> true
                }
            }
        root.listFiles().any { f ->
            val n = f.name ?: return@any false
            when {
                f.isDirectory -> n != BACKUP_DIR && hasFiles(f)
                AtomicJson.isSidecar(n) || n == "vault-index.json" -> false
                else -> true
            }
        }
    }

    /**
     * Extract a backup zip into the vault (into an empty vault only — the caller
     * must have checked [vaultHasContent]). Writes pause during extraction (P0-6).
     * On success the caller re-runs bootstrap + repo reload.
     */
    suspend fun restoreBackup(
        context: Context,
        zipUri: Uri,
        destRoot: DocumentFile? = null
    ): Result<Int> =
        withContext(Dispatchers.IO) {
            val root = destRoot ?: VaultJson.vaultRoot(context)
                ?: return@withContext Result.failure(Exception("Set up the Vault first."))

            // Version gate (R-2b.3): a zip from a newer app can't be restored safely.
            val manifest = readManifest(context, zipUri)
            val zipVersion = if (manifest?.has("app_versionCode") == true)
                manifest.optInt("app_versionCode") else null
            if (versionGateBlocks(zipVersion, appVersionCode(context))) {
                return@withContext Result.failure(NewerBackupException(zipVersion!!))
            }

            if (!_inProgress.compareAndSet(false, true)) {
                return@withContext Result.failure(Exception("A backup or restore is already in progress."))
            }
            try {
                val resolver = context.contentResolver
                VaultJson.withBackupLock {
                    val input = resolver.openInputStream(zipUri)
                        ?: return@withBackupLock Result.failure<Int>(Exception("Could not open the zip file."))
                    var count = 0
                    input.use { raw ->
                        ZipInputStream(raw).use { zis ->
                            var entry = zis.nextEntry
                            while (entry != null) {
                                val path = entry.name.replace('\\', '/')
                                if (!entry.isDirectory && isSafeEntryPath(path)) {
                                    if (writeEntry(context, root, path, zis)) count++
                                }
                                zis.closeEntry()
                                entry = zis.nextEntry
                            }
                        }
                    }
                    if (count == 0) {
                        Result.failure(Exception("This zip contained no restorable files."))
                    } else {
                        Result.success(count)
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                _inProgress.value = false
            }
        }

    /** Create any missing parent folders under [root] and return the leaf directory. */
    private fun ensurePath(root: DocumentFile, segments: List<String>): DocumentFile? {
        var dir = root
        for (seg in segments) {
            dir = dir.findFile(seg)?.takeIf { it.isDirectory }
                ?: dir.createDirectory(seg) ?: return null
        }
        return dir
    }

    private fun writeEntry(context: Context, root: DocumentFile, path: String, input: InputStream): Boolean {
        val parts = path.split('/').filter { it.isNotBlank() }
        if (parts.isEmpty()) return false
        val fileName = parts.last()
        // Metadata and backups-of-backups don't belong in the restored vault.
        if (fileName == MANIFEST_FILE || AtomicJson.isSidecar(fileName)) return false
        if (parts.first() == BACKUP_DIR) return false
        val dir = ensurePath(root, parts.dropLast(1)) ?: return false
        val mime = if (fileName.endsWith(".json")) "application/json" else "application/octet-stream"
        val target = dir.findFile(fileName) ?: dir.createFile(mime, fileName) ?: return false
        return runCatching {
            context.contentResolver.openOutputStream(target.uri, "wt")?.use { input.copyTo(it) }
            true
        }.getOrDefault(false)
    }
}
