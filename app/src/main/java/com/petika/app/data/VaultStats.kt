package com.petika.app.data

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Computes vault storage statistics for the sidebar's "Current size" section:
 * the total vault size, the size of every top-level folder (files in
 * subfolders count toward their top-level folder), and the N largest files.
 * Runs a full recursive SAF walk, so callers must invoke it on demand (drawer
 * open), never per-frame.
 */
object VaultStats {

    data class FolderSize(val name: String, val bytes: Long)
    data class FileSize(val name: String, val folder: String, val bytes: Long)
    data class Stats(
        val totalBytes: Long,
        val folders: List<FolderSize>,   // sorted largest first
        val topFiles: List<FileSize>     // largest first, max N
    )

    suspend fun compute(context: Context, topN: Int = 20): Stats? =
        withContext(Dispatchers.IO) {
            val root = VaultJson.vaultRoot(context) ?: return@withContext null
            val allFiles = mutableListOf<FileSize>()

            fun walk(dir: DocumentFile, topFolder: String): Long =
                dir.listFiles().sumOf { child ->
                    if (child.isDirectory) {
                        walk(child, topFolder)
                    } else {
                        val len = child.length()
                        allFiles += FileSize(child.name ?: "(unnamed)", topFolder, len)
                        len
                    }
                }

            var total = 0L
            val folders = mutableListOf<FolderSize>()
            root.listFiles().forEach { child ->
                if (child.isDirectory) {
                    val name = child.name ?: "(unnamed)"
                    val size = walk(child, name)
                    folders += FolderSize(name, size)
                    total += size
                } else {
                    val len = child.length()
                    allFiles += FileSize(child.name ?: "(unnamed)", "Vault root", len)
                    total += len
                }
            }

            Stats(
                totalBytes = total,
                folders = folders.sortedByDescending { it.bytes },
                topFiles = allFiles.sortedByDescending { it.bytes }.take(topN)
            )
        }

    fun format(bytes: Long): String = when {
        bytes >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1L shl 10 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
