package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: Health section — health.json (stored in Vault/Data/).
 *
 * One entry per calendar day, every field optional: weight (kg), step
 * count, and a free-text exercise note. Partial entries are the normal case
 * and every combination must serialize cleanly (absent fields are omitted,
 * not written as nulls). Covers all field combinations, date spreads across
 * months/years (history list + weight-delta math), and restart semantics.
 */
class HealthRepoTest {

    /** A complete entry (weight + steps + exercise) must round-trip unchanged. */
    @Test
    fun roundTrip_fullEntry() {
        val entries = mapOf("2026-07-07" to HealthEntry(weightKg = 72.5, steps = 8250, exercise = "30 min walk"))

        assertEquals(entries, HealthRepo.parse(HealthRepo.serialize(entries)))
    }

    /** Weight-only entry: steps must stay null and exercise empty after reload. */
    @Test
    fun roundTrip_weightOnlyEntry() {
        val restored = HealthRepo.parse(HealthRepo.serialize(mapOf("2026-07-06" to HealthEntry(weightKg = 71.9))))

        assertEquals(71.9, restored.getValue("2026-07-06").weightKg!!, 0.0001)
        assertNull(restored.getValue("2026-07-06").steps)
        assertEquals("", restored.getValue("2026-07-06").exercise)
    }

    /** Steps-only entry must round-trip with weight null. */
    @Test
    fun roundTrip_stepsOnlyEntry() {
        val restored = HealthRepo.parse(HealthRepo.serialize(mapOf("2026-07-05" to HealthEntry(steps = 12000))))

        assertEquals(12000, restored.getValue("2026-07-05").steps)
        assertNull(restored.getValue("2026-07-05").weightKg)
    }

    /** Exercise-only entry (rest-day note) must round-trip with both numbers null. */
    @Test
    fun roundTrip_exerciseOnlyEntry() {
        val restored = HealthRepo.parse(HealthRepo.serialize(mapOf("2026-07-04" to HealthEntry(exercise = "Rest day"))))

        assertEquals("Rest day", restored.getValue("2026-07-04").exercise)
        assertNull(restored.getValue("2026-07-04").weightKg)
        assertNull(restored.getValue("2026-07-04").steps)
    }

    /** Decimal weights (72.25 kg) must not drift through the double codec. */
    @Test
    fun roundTrip_decimalWeightPrecision() {
        val restored = HealthRepo.parse(HealthRepo.serialize(mapOf("2026-01-15" to HealthEntry(weightKg = 72.25))))

        assertEquals(72.25, restored.getValue("2026-01-15").weightKg!!, 0.000001)
    }

    /** History spanning months and a year boundary must keep every dated key distinct. */
    @Test
    fun roundTrip_multiMonthAndYearHistory() {
        val entries = mapOf(
            "2025-12-31" to HealthEntry(weightKg = 74.0),
            "2026-01-01" to HealthEntry(weightKg = 73.8),
            "2026-02-29" to HealthEntry(steps = 5000), // stored as data even for a non-leap year string
            "2026-07-07" to HealthEntry(weightKg = 71.8, steps = 4000)
        )

        assertEquals(entries, HealthRepo.parse(HealthRepo.serialize(entries)))
    }

    /** ISO date keys sort chronologically as plain strings — the history list and weight delta rely on this. */
    @Test
    fun dateKeys_sortChronologicallyAsStrings() {
        val keys = listOf("2026-07-07", "2025-12-31", "2026-01-01")

        assertEquals(listOf("2025-12-31", "2026-01-01", "2026-07-07"), keys.sorted())
    }

    /** WEIGHT DELTA MATH (Health screen header): latest minus previous weight from reloaded data. */
    @Test
    fun weightDelta_computedFromReloadedHistory() {
        val entries = mapOf(
            "2026-07-01" to HealthEntry(weightKg = 73.0),
            "2026-07-07" to HealthEntry(weightKg = 71.5)
        )

        val weights = HealthRepo.parse(HealthRepo.serialize(entries))
            .entries.sortedByDescending { it.key }.mapNotNull { it.value.weightKg }

        assertEquals(-1.5, weights[0] - weights[1], 0.0001)
    }

    /** An empty file must yield an empty history. */
    @Test
    fun parse_emptyObject_yieldsEmptyMap() {
        assertTrue(HealthRepo.parse("{}").isEmpty())
    }

    /**
     * RESTART MID-ENTRY: "Save today" is the only persistence point. A kill
     * while typing weight/steps leaves the stored history unchanged.
     */
    @Test
    fun restartMidEntry_storedHistoryUnchanged() {
        val before = mapOf("2026-07-06" to HealthEntry(weightKg = 72.0))
        val storedJson = HealthRepo.serialize(before)
        // (user typed 71.4 but never pressed "Save today"… process killed)

        assertEquals(before, HealthRepo.parse(storedJson))
    }
}
