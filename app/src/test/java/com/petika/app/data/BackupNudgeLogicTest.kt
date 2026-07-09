package com.petika.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: backup-nudge decision (B-6a) — pure function, all branches.
 */
class BackupNudgeLogicTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 100L * day

    @Test
    fun disabled_neverNudges() {
        assertFalse(BackupNudgeLogic.shouldNudge(false, lastBackupAt = 0L, lastNudgeAt = 0L, now = now))
    }

    @Test
    fun neverBackedUp_nudges() {
        assertTrue(BackupNudgeLogic.shouldNudge(true, lastBackupAt = null, lastNudgeAt = 0L, now = now))
    }

    @Test
    fun recentBackup_doesNotNudge() {
        assertFalse(
            BackupNudgeLogic.shouldNudge(true, lastBackupAt = now - 5 * day, lastNudgeAt = 0L, now = now)
        )
    }

    @Test
    fun staleBackup_nudges() {
        assertTrue(
            BackupNudgeLogic.shouldNudge(true, lastBackupAt = now - 40 * day, lastNudgeAt = 0L, now = now)
        )
    }

    @Test
    fun staleBackupButNudgedRecently_doesNotRepeat() {
        assertFalse(
            BackupNudgeLogic.shouldNudge(true, lastBackupAt = now - 40 * day, lastNudgeAt = now - 2 * day, now = now)
        )
    }

    @Test
    fun staleBackupAndNudgeGapElapsed_nudgesAgain() {
        assertTrue(
            BackupNudgeLogic.shouldNudge(true, lastBackupAt = now - 40 * day, lastNudgeAt = now - 8 * day, now = now)
        )
    }
}
