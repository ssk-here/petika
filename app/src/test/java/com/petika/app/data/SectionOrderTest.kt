package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: sidebar section order (A-2/A-3) — the pure resolveOrder rules.
 */
class SectionOrderTest {

    @Test
    fun resolveOrder_emptyStored_returnsDefault() {
        assertEquals(Section.DEFAULT_ORDER, Section.resolveOrder(emptyList()))
    }

    /** Rule 1: unknown IDs in the stored list are dropped. */
    @Test
    fun resolveOrder_dropsUnknownIds() {
        val stored = listOf("home", "ghost", "calendar", "memories")
        assertTrue("no unknown ids survive", Section.resolveOrder(stored).none { it == "ghost" })
    }

    /** Rule 2: a known section missing from stored is inserted at its DEFAULT position, not appended. */
    @Test
    fun resolveOrder_insertsMissingAtDefaultPosition() {
        // Stored omits "calendar" (default index 2, between memories and reminders).
        val stored = Section.DEFAULT_ORDER.filter { it != "calendar" }
        val resolved = Section.resolveOrder(stored)
        assertEquals(
            "calendar returns to its default slot after memories",
            "memories", resolved[resolved.indexOf("calendar") - 1]
        )
        assertEquals("reminders", resolved[resolved.indexOf("calendar") + 1])
    }

    /** Rule 3: pins are enforced no matter where stored puts them. */
    @Test
    fun resolveOrder_enforcesPins() {
        val stored = listOf("calendar", "settings", "home", "about", "notes")
        val resolved = Section.resolveOrder(stored)
        assertEquals("home", resolved.first())
        assertEquals(listOf("settings", "about"), resolved.takeLast(2))
    }

    /** A user's reordering of the middle is preserved. */
    @Test
    fun resolveOrder_preservesMiddleReordering() {
        val stored = listOf("home", "notes", "calendar", "memories", "settings", "about")
        val resolved = Section.resolveOrder(stored)
        // Among the three moved, the stored relative order holds.
        val idx = { id: String -> resolved.indexOf(id) }
        assertTrue(idx("notes") < idx("calendar"))
        assertTrue(idx("calendar") < idx("memories"))
    }

    @Test
    fun resolveOrder_alwaysReturnsAllSections() {
        assertEquals(Section.DEFAULT_ORDER.toSet(), Section.resolveOrder(listOf("home")).toSet())
    }

    @Test
    fun encodeDecode_roundTrips() {
        val ids = listOf("home", "notes", "calendar", "settings", "about")
        assertEquals(ids, Section.decodeOrder(Section.encodeOrder(ids)))
    }

    @Test
    fun decodeOrder_blankIsEmpty() {
        assertTrue(Section.decodeOrder(null).isEmpty())
        assertTrue(Section.decodeOrder("").isEmpty())
    }
}
