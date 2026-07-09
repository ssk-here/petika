package com.petika.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: AtomicJson — the crash-safe storage core shared by EVERY repo.
 *
 * The repos persist by full-file rewrite through [VaultJson], which routes through
 * these primitives, so pinning them here covers the P0 data-loss guarantees for all
 * sections at once (the SAF wiring itself is exercised on-device):
 *   - P0-1 crash-safe write (temp file + rename; a failure leaves the old file intact)
 *   - P0-2 corrupt-file quarantine on load (never overwrite an unparseable file)
 *   - the tmp-recovery path for a crash between deleting the old file and renaming.
 */
class AtomicJsonTest {

    /** In-memory [FileArea] standing in for a SAF directory. */
    private class MemArea : FileArea {
        val files = linkedMapOf<String, String>()
        override fun exists(name: String) = files.containsKey(name)
        override fun read(name: String) = files[name]
        override fun writeWhole(name: String, content: String) { files[name] = content }
        override fun delete(name: String) { files.remove(name) }
        override fun rename(from: String, to: String): Boolean {
            if (!files.containsKey(from) || files.containsKey(to)) return false
            files[to] = files.remove(from)!!
            return true
        }
        override fun list() = files.keys.toList()
    }

    private val parseN: (String) -> Int = { JSONObject(it).getInt("n") }

    // ---------- P0-1: crash-safe write ----------

    @Test
    fun writeAtomic_writesContentAndLeavesNoTempBehind() {
        val area = MemArea()

        AtomicJson.writeAtomic(area, "data.json", "hello")

        assertEquals("hello", area.files["data.json"])
        assertFalse("temp file must be gone after a clean write", area.exists("data.json.tmp"))
    }

    @Test
    fun writeAtomic_replacesExistingContent() {
        val area = MemArea()
        area.files["data.json"] = "old"

        AtomicJson.writeAtomic(area, "data.json", "new")

        assertEquals("new", area.files["data.json"])
        assertFalse(area.exists("data.json.tmp"))
    }

    /** P0-1 acceptance: an injected failure mid-write leaves the previous file version intact. */
    @Test
    fun writeAtomic_failureAtRename_preservesPreviousVersion() {
        val backing = MemArea()
        backing.files["data.json"] = "OLD"
        // A FileArea whose rename dies mid-commit (power loss / process kill).
        val crashing = object : FileArea by backing {
            override fun rename(from: String, to: String): Boolean = throw RuntimeException("power loss")
        }

        runCatching { AtomicJson.writeAtomic(crashing, "data.json", "NEW") }

        assertEquals("OLD", backing.files["data.json"])          // previous version untouched
        assertEquals("NEW", backing.files["data.json.tmp"])      // new content safe in temp
        // On next read the real file is authoritative and the stale temp is dropped.
        assertEquals("OLD", AtomicJson.readRecovering(backing, "data.json"))
        assertFalse(backing.exists("data.json.tmp"))
    }

    // ---------- tmp-recovery: crash between delete(old) and rename(tmp) ----------

    @Test
    fun readRecovering_promotesOrphanTempWhenRealMissing() {
        val area = MemArea()
        area.files["data.json.tmp"] = "recovered"   // crash left only the temp

        val text = AtomicJson.readRecovering(area, "data.json")

        assertEquals("recovered", text)
        assertTrue("temp is promoted to the real name", area.exists("data.json"))
        assertFalse(area.exists("data.json.tmp"))
    }

    @Test
    fun readRecovering_dropsStaleTempWhenRealPresent() {
        val area = MemArea()
        area.files["data.json"] = "committed"
        area.files["data.json.tmp"] = "aborted-partial"

        val text = AtomicJson.readRecovering(area, "data.json")

        assertEquals("committed", text)
        assertFalse(area.exists("data.json.tmp"))
    }

    @Test
    fun readRecovering_missingFileReturnsNull() {
        assertNull(AtomicJson.readRecovering(MemArea(), "nope.json"))
    }

    // ---------- P0-2: corrupt-file quarantine ----------

    @Test
    fun loadOrQuarantine_validContentParsesWithoutQuarantine() {
        val area = MemArea()
        area.files["f.json"] = """{"n": 7}"""

        val r = AtomicJson.loadOrQuarantine(area, "f.json", -1, "STAMP", parseN)

        assertEquals(7, r.value)
        assertFalse(r.quarantined)
        assertNull(r.corruptFile)
    }

    /** P0-2 acceptance: garbage JSON is preserved under a .corrupt name, never overwritten. */
    @Test
    fun loadOrQuarantine_corruptContentIsSetAsideNotDestroyed() {
        val area = MemArea()
        area.files["f.json"] = "this is not json"

        val r = AtomicJson.loadOrQuarantine(area, "f.json", -1, "STAMP", parseN)

        assertEquals("falls back to empty state", -1, r.value)
        assertTrue(r.quarantined)
        assertEquals("f.json.corrupt-STAMP", r.corruptFile)
        assertFalse("the unreadable name is cleared for a fresh start", area.exists("f.json"))
        assertEquals("original bytes are recoverable by hand", "this is not json", area.files["f.json.corrupt-STAMP"])
    }

    @Test
    fun loadOrQuarantine_blankOrMissingReturnsEmptyQuietly() {
        val area = MemArea()
        area.files["f.json"] = "   "

        val r = AtomicJson.loadOrQuarantine(area, "f.json", 0, "STAMP", parseN)

        assertEquals(0, r.value)
        assertFalse(r.quarantined)
        assertEquals(0, AtomicJson.loadOrQuarantine(MemArea(), "absent.json", 0, "STAMP", parseN).value)
    }

    // ---------- sidecar detection (listings / backups skip these) ----------

    @Test
    fun isSidecar_flagsTempAndCorruptFiles() {
        assertTrue(AtomicJson.isSidecar("notes.json.tmp"))
        assertTrue(AtomicJson.isSidecar("calendar.json.corrupt-20260709-101112"))
        assertFalse(AtomicJson.isSidecar("calendar.json"))
        assertFalse(AtomicJson.isSidecar("photo.jpg"))
    }
}
