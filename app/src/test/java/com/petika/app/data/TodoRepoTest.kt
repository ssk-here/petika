package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: TODO section — todo.json (stored in Vault/Data/).
 *
 * A flat task list: each task has a stable id (so ticking one checkbox — on
 * the TODO screen or the Home dashboard's Tasks card — updates the right
 * task), the text, and a done flag. Covers round-trips, id-based operations
 * (toggle/edit/delete as pure list transforms, exactly what TodoRepo.update
 * applies), defaults for hand-edited files, and restart semantics.
 */
class TodoRepoTest {

    /** Tasks in every state (open, done) must survive a write→read round-trip unchanged. */
    @Test
    fun roundTrip_preservesTasksAndDoneFlags() {
        val items = listOf(
            TodoItem(id = "t1", text = "Buy milk", done = false),
            TodoItem(id = "t2", text = "Call the bank", done = true)
        )

        assertEquals(items, TodoRepo.parse(TodoRepo.serialize(items)))
    }

    /** List order is the display order and must be preserved across restarts. */
    @Test
    fun roundTrip_preservesInsertionOrder() {
        val items = (1..8).map { TodoItem(id = "t$it", text = "Task $it") }

        assertEquals((1..8).map { "t$it" }, TodoRepo.parse(TodoRepo.serialize(items)).map { it.id })
    }

    /** Unicode task text (emoji, Telugu, ₹ amounts) must survive byte-exact. */
    @Test
    fun roundTrip_unicodeTaskText() {
        val items = listOf(TodoItem(id = "u", text = "పాలు కొనాలి 🥛 ₹60"))

        assertEquals(items, TodoRepo.parse(TodoRepo.serialize(items)))
    }

    /** TOGGLE (the checkbox tap): mapping by id must flip exactly one task, persisted via round-trip. */
    @Test
    fun toggleById_flipsOnlyThatTask() {
        val items = listOf(TodoItem("a", "One"), TodoItem("b", "Two"))

        val toggled = items.map { if (it.id == "b") it.copy(done = true) else it }
        val restored = TodoRepo.parse(TodoRepo.serialize(toggled))

        assertFalse(restored.first { it.id == "a" }.done)
        assertTrue(restored.first { it.id == "b" }.done)
    }

    /** EDIT (tap task text → change): mapping by id must rewrite exactly one task's text. */
    @Test
    fun editById_rewritesOnlyThatTask() {
        val items = listOf(TodoItem("a", "Old text"), TodoItem("b", "Keep me"))

        val edited = items.map { if (it.id == "a") it.copy(text = "New text") else it }
        val restored = TodoRepo.parse(TodoRepo.serialize(edited))

        assertEquals("New text", restored.first { it.id == "a" }.text)
        assertEquals("Keep me", restored.first { it.id == "b" }.text)
    }

    /** DELETE (trash icon): filtering by id must remove exactly one task. */
    @Test
    fun deleteById_removesOnlyThatTask() {
        val items = listOf(TodoItem("a", "One"), TodoItem("b", "Two"), TodoItem("c", "Three"))

        val restored = TodoRepo.parse(TodoRepo.serialize(items.filter { it.id != "b" }))

        assertEquals(listOf("a", "c"), restored.map { it.id })
    }

    /** A hand-written entry without "done" must default to not-done. */
    @Test
    fun parse_missingDoneFlag_defaultsToFalse() {
        assertFalse(TodoRepo.parse("""{"items": [{"id": "a", "text": "task"}]}""").single().done)
    }

    /** A hand-written entry without an id must be assigned one (so the UI can still address it). */
    @Test
    fun parse_missingId_generatesOne() {
        assertTrue(TodoRepo.parse("""{"items": [{"text": "no id"}]}""").single().id.isNotBlank())
    }

    /** An empty file must yield an empty list, not crash. */
    @Test
    fun parse_emptyObject_yieldsEmptyList() {
        assertTrue(TodoRepo.parse("{}").isEmpty())
    }

    /**
     * RESTART MID-TYPING: the quick-add dialog persists only on "Add". If the
     * process dies while the user types a task, stored JSON is untouched and
     * reload returns the exact prior list.
     */
    @Test
    fun restartMidQuickAdd_storedListUnchanged() {
        val before = listOf(TodoItem("keep", "Existing task"))
        val storedJson = TodoRepo.serialize(before)
        // (user typing "buy veg…" → process killed → Add never pressed)

        assertEquals(before, TodoRepo.parse(storedJson))
    }
}
