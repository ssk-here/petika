package com.petika.app.data

import android.content.Context
import java.time.YearMonth

/**
 * Coordinates the singleton StateFlow repos. Reloading them all from the current
 * vault is used after a vault switch (P2-14, so the old vault's data doesn't
 * linger) and after an in-app restore (P1-1).
 */
object Repos {

    suspend fun reloadAll(context: Context) {
        CalendarRepo.load(context)
        RemindersRepo.load(context)
        TodoRepo.load(context)
        LinksRepo.load(context)
        HealthRepo.load(context)
        DiaryRepo.load(context)
        NotesRepo.load(context)
        MemoriesRepo.load(context)
        ExpensesRepo.loadMonth(context, YearMonth.now())
        VaultIndex.load(context)
    }
}
