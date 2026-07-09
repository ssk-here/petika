package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: versioned backup filenames + restore version gate (R-1b, R-2b.3).
 */
class BackupVersioningTest {

    @Test
    fun parse_versionedName_extractsVersionAndDate() {
        val info = BackupManager.parseBackupInfo("petika-backup-v3-2026-07-09_14-30.zip", 123L)
        assertEquals(3, info.versionCode)
        assertEquals(2026, info.date!!.year)
        assertEquals(30, info.date!!.minute)
        assertEquals(123L, info.sizeBytes)
    }

    @Test
    fun parse_legacyNameWithoutVersion_versionNull() {
        val info = BackupManager.parseBackupInfo("petika-backup-2026-07-09_14-30.zip", 0L)
        assertNull(info.versionCode)
        assertEquals(2026, info.date!!.year)
    }

    @Test
    fun parse_garbageName_dateNull() {
        assertNull(BackupManager.parseBackupInfo("holiday-photos.zip", 0L).date)
    }

    @Test
    fun parse_impossibleDate_rejectedByStrictResolver() {
        // 30 Feb never exists — STRICT parsing must reject it, not shift to 28 Feb.
        assertNull(BackupManager.parseBackupInfo("petika-backup-v1-2026-02-30_10-00.zip", 0L).date)
    }

    @Test
    fun versionGate_olderOrEqual_allowed() {
        assertFalse(BackupManager.versionGateBlocks(1, installedVersionCode = 2))
        assertFalse(BackupManager.versionGateBlocks(2, installedVersionCode = 2))
    }

    @Test
    fun versionGate_newer_blocked() {
        assertTrue(BackupManager.versionGateBlocks(5, installedVersionCode = 2))
    }

    @Test
    fun versionGate_legacyNullVersion_allowed() {
        // A version-less (legacy) zip is treated as v1-era → restorable.
        assertFalse(BackupManager.versionGateBlocks(null, installedVersionCode = 2))
    }
}
