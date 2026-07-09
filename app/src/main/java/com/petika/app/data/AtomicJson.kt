package com.petika.app.data

/**
 * A flat directory of named files, abstracted so the crash-safe write / read /
 * quarantine logic can be unit-tested without the Storage Access Framework.
 * The SAF-backed implementation lives in [VaultJson]; tests use an in-memory map.
 */
interface FileArea {
    fun exists(name: String): Boolean
    fun read(name: String): String?

    /** Create-or-truncate write of the WHOLE content, flushed durably to storage. */
    fun writeWhole(name: String, content: String)

    fun delete(name: String)

    /** Rename [from] → [to]. Returns false if it couldn't (e.g. the target already exists). */
    fun rename(from: String, to: String): Boolean

    fun list(): List<String>
}

/**
 * Crash-safe JSON persistence primitives (P0-1, P0-2, P0-4).
 *
 * The persistence model is full-file rewrite per save. A plain truncate-then-write
 * is NOT crash-atomic: process death or power loss mid-write leaves an empty or
 * partial file, destroying that section's whole history. These helpers close that:
 *
 *  - [writeAtomic] writes to `name.tmp` (durably flushed) and only then replaces
 *    `name`. A crash leaves EITHER the old `name` intact OR `name.tmp` holding the
 *    full new content — never a half-written `name`.
 *  - [readRecovering] promotes a leftover `name.tmp` when `name` is missing (a crash
 *    in the tiny window between deleting the old file and renaming the temp).
 *  - [loadOrQuarantine] never overwrites an unparseable file: it renames the bytes
 *    aside as `name.corrupt-<stamp>` and starts from empty, so a one-off corruption
 *    can be recovered by hand instead of being cemented by the next save.
 */
object AtomicJson {

    const val TMP_SUFFIX = ".tmp"
    const val CORRUPT_INFIX = ".corrupt-"

    /** True for the sidecar files this layer creates, so listings/backups can skip them. */
    fun isSidecar(name: String): Boolean =
        name.endsWith(TMP_SUFFIX) || name.contains(CORRUPT_INFIX)

    fun writeAtomic(area: FileArea, name: String, content: String) {
        val tmp = name + TMP_SUFFIX
        area.writeWhole(tmp, content)                 // full new content safely on disk
        if (area.rename(tmp, name)) return             // provider replaced in place
        // Provider won't rename onto an existing target: drop the old file, then rename.
        area.delete(name)
        if (area.rename(tmp, name)) return
        // Rename unsupported entirely: last-resort direct write (tmp is still the backstop).
        area.writeWhole(name, content)
        area.delete(tmp)
    }

    fun readRecovering(area: FileArea, name: String): String? {
        val tmp = name + TMP_SUFFIX
        val hasReal = area.exists(name)
        val hasTmp = area.exists(tmp)
        if (!hasReal && hasTmp) {
            // Crash between delete(name) and rename(tmp,name): finish the swap.
            area.rename(tmp, name)
            return area.read(name) ?: area.read(tmp)
        }
        if (hasReal && hasTmp) area.delete(tmp)        // stale partial from an aborted write
        return area.read(name)
    }

    data class LoadResult<T>(
        val value: T,
        val quarantined: Boolean = false,
        val corruptFile: String? = null
    )

    /**
     * Read [name] (recovering an interrupted write) and [parse] it. On a parse
     * failure the raw bytes are moved to `name.corrupt-<stamp>` and [empty] is
     * returned — the original is never silently destroyed.
     */
    fun <T> loadOrQuarantine(
        area: FileArea,
        name: String,
        empty: T,
        stamp: String,
        parse: (String) -> T
    ): LoadResult<T> {
        val text = readRecovering(area, name)
        if (text.isNullOrBlank()) return LoadResult(empty)
        return try {
            LoadResult(parse(text))
        } catch (e: Exception) {
            val corrupt = name + CORRUPT_INFIX + stamp
            if (!area.rename(name, corrupt)) {
                // Rename unsupported: copy the bytes aside first, THEN clear the name so
                // the next save can't overwrite the only copy of the corrupt data.
                area.writeWhole(corrupt, text)
                area.delete(name)
            }
            LoadResult(empty, quarantined = true, corruptFile = corrupt)
        }
    }
}
