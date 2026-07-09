package com.petika.app.data

/**
 * Pure decision for the "remind me to back up" nudge (B-6a). No alarms — the app
 * checks this at launch and posts at most one nudge per week when the last backup
 * is over a month old. Kept pure so it's covered in the JVM suite (C-1).
 */
object BackupNudgeLogic {

    const val STALE_AFTER_MS = 30L * 24 * 60 * 60 * 1000   // ~1 month
    const val MIN_GAP_MS = 7L * 24 * 60 * 60 * 1000        // at most once a week

    /**
     * @param enabled the "Monthly" backup-nudge preference is on
     * @param lastBackupAt epoch ms of the newest backup, or null if none exists
     * @param lastNudgeAt epoch ms of the last nudge shown (0 if never)
     * @param now current epoch ms
     */
    fun shouldNudge(enabled: Boolean, lastBackupAt: Long?, lastNudgeAt: Long, now: Long): Boolean {
        if (!enabled) return false
        val stale = lastBackupAt == null || now - lastBackupAt > STALE_AFTER_MS
        val gapOk = now - lastNudgeAt > MIN_GAP_MS
        return stale && gapOk
    }
}
