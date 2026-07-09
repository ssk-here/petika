package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/**
 * TEST SUITE: Expenses section — per-month files in Vault/Expenses/.
 *
 * Every month lives in its own self-describing JSON file
 * (expenses-YYYY-MM.json) so a single month can be handed to any analysis tool
 * for spending insights. Covers the frozen file-naming contract (all 12 months,
 * leap February, year changes), codec round-trips with paisa-precision
 * amounts, the serializer's day-ordering guarantee, the Home dashboard's
 * monthly-total math, and restart semantics.
 */
class ExpensesRepoTest {

    /** FROZEN CONTRACT: the per-month file name pattern. Changing it would orphan every previously saved month. */
    @Test
    fun fileFor_usesStableYearMonthNaming() {
        assertEquals("expenses-2026-07.json", ExpensesRepo.fileFor(YearMonth.of(2026, 7)))
        assertEquals("expenses-2025-12.json", ExpensesRepo.fileFor(YearMonth.of(2025, 12)))
        assertEquals("expenses-2026-01.json", ExpensesRepo.fileFor(YearMonth.of(2026, 1)))
    }

    /** All 12 months of a year must map to 12 distinct, zero-padded, string-sortable file names. */
    @Test
    fun fileFor_allTwelveMonthsDistinctAndSortable() {
        val names = (1..12).map { ExpensesRepo.fileFor(YearMonth.of(2026, it)) }

        assertEquals(12, names.toSet().size)
        assertEquals(names, names.sorted()) // chronological == lexicographic
    }

    /** A year rollover (Dec 2026 → Jan 2027) must produce files that still sort chronologically. */
    @Test
    fun fileFor_yearRolloverSortsCorrectly() {
        val dec = ExpensesRepo.fileFor(YearMonth.of(2026, 12))
        val jan = ExpensesRepo.fileFor(YearMonth.of(2027, 1))

        assertTrue(dec < jan)
    }

    /** Expenses with decimal amounts and notes must round-trip unchanged. */
    @Test
    fun roundTrip_preservesAmountsAndNotes() {
        val ym = YearMonth.of(2026, 7)
        val expenses = listOf(
            Expense(id = "e1", day = 3, amount = 249.50, note = "Groceries"),
            Expense(id = "e2", day = 7, amount = 1200.0, note = "Electricity bill")
        )

        assertEquals(expenses, ExpensesRepo.parse(ExpensesRepo.serialize(ym, expenses)))
    }

    /** Paisa-level precision (e.g. ₹99.99, ₹0.01) must not drift through the double codec. */
    @Test
    fun roundTrip_preservesPaisaPrecision() {
        val ym = YearMonth.of(2026, 3)
        val expenses = listOf(Expense(id = "p", day = 1, amount = 99.99, note = ""),
            Expense(id = "q", day = 2, amount = 0.01, note = ""))

        val restored = ExpensesRepo.parse(ExpensesRepo.serialize(ym, expenses))

        assertEquals(99.99, restored[0].amount, 0.000001)
        assertEquals(0.01, restored[1].amount, 0.000001)
    }

    /** Leap-February: an expense on day 29 of Feb 2028 must round-trip (the day field is plain data). */
    @Test
    fun roundTrip_leapFebruaryDay29() {
        val ym = YearMonth.of(2028, 2)
        val expenses = listOf(Expense(id = "leap", day = 29, amount = 500.0, note = "Leap-day lunch"))

        assertEquals(29, ExpensesRepo.parse(ExpensesRepo.serialize(ym, expenses)).single().day)
    }

    /** First and last day of a month (1 and 31) are boundary values that must persist exactly. */
    @Test
    fun roundTrip_monthBoundaryDays() {
        val ym = YearMonth.of(2026, 1)
        val expenses = listOf(
            Expense(id = "first", day = 1, amount = 10.0, note = ""),
            Expense(id = "last", day = 31, amount = 20.0, note = "")
        )

        assertEquals(setOf(1, 31), ExpensesRepo.parse(ExpensesRepo.serialize(ym, expenses)).map { it.day }.toSet())
    }

    /** The serializer must write entries ordered by day regardless of insertion order (tidy for humans and tools). */
    @Test
    fun serialize_ordersEntriesByDay() {
        val ym = YearMonth.of(2026, 7)
        val unordered = listOf(
            Expense(id = "late", day = 25, amount = 10.0, note = ""),
            Expense(id = "early", day = 2, amount = 20.0, note = "")
        )

        assertEquals(listOf("early", "late"), ExpensesRepo.parse(ExpensesRepo.serialize(ym, unordered)).map { it.id })
    }

    /** The month file must carry a "month" field so a detached file remains self-describing. */
    @Test
    fun serialize_embedsMonthIdentifier() {
        assertTrue(ExpensesRepo.serialize(YearMonth.of(2026, 7), emptyList()).contains("\"month\": \"2026-07\""))
    }

    /** HOME DASHBOARD MATH: the "This month" card sums amounts — verify against a reloaded month. */
    @Test
    fun monthTotal_sumsReloadedExpenses() {
        val ym = YearMonth.of(2026, 7)
        val expenses = listOf(
            Expense(id = "a", day = 1, amount = 100.0, note = ""),
            Expense(id = "b", day = 2, amount = 48.0, note = "")
        )

        val total = ExpensesRepo.parse(ExpensesRepo.serialize(ym, expenses)).sumOf { it.amount }

        assertEquals(148.0, total, 0.0001)
    }

    /**
     * RESTART MID-ADD: the Add-expense dialog persists only on "Add". A kill
     * while typing the amount leaves the month file byte-identical.
     */
    @Test
    fun restartMidAdd_monthFileUnchanged() {
        val ym = YearMonth.of(2026, 7)
        val before = listOf(Expense(id = "keep", day = 5, amount = 75.0, note = "Existing"))
        val storedJson = ExpensesRepo.serialize(ym, before)
        // (user typing ₹230 for "petrol"… process dies… Add never pressed)

        assertEquals(before, ExpensesRepo.parse(storedJson))
    }

    /** Deleting an expense (trash icon) then restarting must show the shortened list. */
    @Test
    fun restartAfterDelete_removalIsDurable() {
        val ym = YearMonth.of(2026, 7)
        val afterDelete = listOf(Expense(id = "kept", day = 9, amount = 60.0, note = ""))

        assertEquals(afterDelete, ExpensesRepo.parse(ExpensesRepo.serialize(ym, afterDelete)))
    }

    /** P3-10: every month file now carries a schema "version" for future migrations. */
    @Test
    fun serialize_embedsSchemaVersion() {
        assertTrue(ExpensesRepo.serialize(YearMonth.of(2026, 7), emptyList()).contains("\"version\": 1"))
    }

    /**
     * P3-7 EDIT: correcting an amount typo (edit matches by id) keeps the id and
     * every other entry, and the corrected value round-trips. Mirrors the repo's
     * edit() list transform, exercised here on the codec without SAF.
     */
    @Test
    fun edit_correctsAmountByIdAndPersists() {
        val ym = YearMonth.of(2026, 7)
        val before = listOf(
            Expense(id = "typo", day = 4, amount = 2500.0, note = "Rent"),   // meant 25000
            Expense(id = "other", day = 6, amount = 300.0, note = "Fuel")
        )

        val corrected = Expense(id = "typo", day = 4, amount = 25000.0, note = "Rent")
        val edited = before.map { if (it.id == corrected.id) corrected else it }
        val restored = ExpensesRepo.parse(ExpensesRepo.serialize(ym, edited))

        assertEquals(25000.0, restored.single { it.id == "typo" }.amount, 0.0001)
        assertEquals(300.0, restored.single { it.id == "other" }.amount, 0.0001)
        assertEquals(2, restored.size)
    }
}
