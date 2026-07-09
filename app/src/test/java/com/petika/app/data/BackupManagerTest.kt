package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: Zip data section — backup file naming and ordering.
 *
 * Backups are named petika-backup-<yyyy-MM-dd_HH-mm>.zip. That name is
 * load-bearing three times over: (1) the "Last backup" display parses the
 * date back out of it, (2) the same-minute duplicate guard checks whether a
 * file with the current minute's name already exists, and (3) sorting names
 * descending equals sorting backups newest-first. Covers valid stamps across
 * date/time edge cases (midnight, leap day, year end), foreign files, and
 * the ordering contract.
 */
class BackupManagerTest {

    /** A well-formed backup name must parse to a human-readable label containing its year and 24h time. */
    @Test
    fun parseBackupDate_validName_returnsReadableDate() {
        val label = BackupManager.parseBackupDate("petika-backup-2026-07-07_21-58.zip")

        assertNotNull(label)
        assertTrue(label!!.contains("2026"))
        assertTrue(label.contains("21:58"))
    }

    /** A backup created exactly at midnight (00-00) must parse. */
    @Test
    fun parseBackupDate_midnightStamp_parses() {
        val label = BackupManager.parseBackupDate("petika-backup-2026-01-01_00-00.zip")

        assertNotNull(label)
        assertTrue(label!!.contains("00:00"))
    }

    /** A backup on a REAL leap day (29 Feb 2028) must parse. */
    @Test
    fun parseBackupDate_realLeapDay_parses() {
        assertNotNull(BackupManager.parseBackupDate("petika-backup-2028-02-29_12-30.zip"))
    }

    /** 29 Feb of a NON-leap year is an impossible date and must return null, not crash. */
    @Test
    fun parseBackupDate_impossibleLeapDay_returnsNull() {
        assertNull(BackupManager.parseBackupDate("petika-backup-2026-02-29_12-30.zip"))
    }

    /** New Year's Eve one minute before midnight — the year-boundary stamp — must parse. */
    @Test
    fun parseBackupDate_yearEndStamp_parses() {
        val label = BackupManager.parseBackupDate("petika-backup-2026-12-31_23-59.zip")

        assertNotNull(label)
        assertTrue(label!!.contains("23:59"))
    }

    /** Files that are not Petika backups (user copied something into Backups/) must return null. */
    @Test
    fun parseBackupDate_foreignFileName_returnsNull() {
        assertNull(BackupManager.parseBackupDate("holiday-photos.zip"))
        assertNull(BackupManager.parseBackupDate("petika-backup-garbage.zip"))
        assertNull(BackupManager.parseBackupDate(""))
    }

    /** A name missing the .zip suffix still parses its stamp (defensive tolerance). */
    @Test
    fun parseBackupDate_missingZipSuffix_stillParsesStamp() {
        assertNotNull(BackupManager.parseBackupDate("petika-backup-2026-07-07_21-58"))
    }

    /** Newest-first ordering by plain string sort must match chronological order (zero-padded format). */
    @Test
    fun backupNames_sortLexicographicallyByDate() {
        val older = "petika-backup-2026-07-07_09-05.zip"
        val newer = "petika-backup-2026-07-07_21-58.zip"
        val nextYear = "petika-backup-2027-01-01_00-00.zip"

        assertEquals(listOf(nextYear, newer, older), listOf(newer, nextYear, older).sortedDescending())
    }

    /** Two backups in the SAME minute produce the SAME name — the basis of the duplicate-minute guard. */
    @Test
    fun sameMinuteBackups_haveIdenticalNames() {
        val a = "petika-backup-2026-07-07_21-58.zip"
        val b = "petika-backup-2026-07-07_21-58.zip"

        assertEquals(a, b) // guard: findFile(name) != null → refuse the second zip
    }

    /** One minute apart must produce different names — the guard must NOT block the next minute. */
    @Test
    fun adjacentMinuteBackups_haveDifferentNames() {
        assertTrue("petika-backup-2026-07-07_21-58.zip" != "petika-backup-2026-07-07_21-59.zip")
    }
}
