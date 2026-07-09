package com.petika.app.data

import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/**
 * TEST SUITE: schema versioning (P3-10).
 *
 * Every object-wrapped JSON file now carries a "version" field so a future v1.1
 * migration can shape-sniff by version instead of guessing. Parsers ignore the
 * field, so this only pins that serializers write it. (The three map-keyed files
 * — calendar/diary/health — stay unversioned by shape: their top level is a map
 * of date keys, where a reserved "version" key would collide with real data.)
 */
class SchemaVersionTest {

    @Test
    fun todo_serializerEmbedsVersion() {
        assertTrue(TodoRepo.serialize(listOf(TodoItem(id = "a", text = "x"))).contains("\"version\": 1"))
    }

    @Test
    fun links_serializerEmbedsVersion() {
        assertTrue(LinksRepo.serialize(listOf(SavedLink(id = "a", title = "t", url = "u"))).contains("\"version\": 1"))
    }

    @Test
    fun notes_serializerEmbedsVersion() {
        assertTrue(NotesRepo.serialize(listOf(Note(id = "a", title = "t", body = "b"))).contains("\"version\": 1"))
    }

    @Test
    fun reminders_serializerEmbedsVersion() {
        assertTrue(RemindersRepo.serialize(RemindersState()).contains("\"version\": 1"))
    }

    @Test
    fun memories_serializerEmbedsVersion() {
        assertTrue(MemoriesRepo.serialize(listOf(Memory(id = "a", title = "t", date = "2026-07-09"))).contains("\"version\": 1"))
    }

    @Test
    fun expenses_serializerEmbedsVersion() {
        assertTrue(ExpensesRepo.serialize(YearMonth.of(2026, 7), emptyList()).contains("\"version\": 1"))
    }

    /** Parsers must still read a versioned file back (the field is ignored, not required). */
    @Test
    fun todo_parserIgnoresVersionField() {
        val json = TodoRepo.serialize(listOf(TodoItem(id = "a", text = "buy milk", done = true)))
        val restored = TodoRepo.parse(json)
        assertTrue(restored.single().text == "buy milk" && restored.single().done)
    }
}
