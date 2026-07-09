package com.petika.app.data

import java.text.BreakIterator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: channel lazy-load state holder + "Read more" cut points.
 */
class ChannelPagingTest {

    private fun msg(id: String) = ChannelMessage(id = id, ts = id, text = id)

    @Test
    fun pager_loadsNewestFirstThenPrependsOlder() {
        val pager = ChannelPagerState(listOf("0001.json", "0002.json", "0003.json"))

        assertEquals("0003.json", pager.nextFileToLoad())          // newest first
        pager.onLoaded("0003.json", listOf(msg("c1"), msg("c2")))
        assertEquals("0002.json", pager.nextFileToLoad())          // then previous
        pager.onLoaded("0002.json", listOf(msg("b1")))

        // In-memory order is oldest -> newest; older chunk prepended, newest untouched.
        assertEquals(listOf("b1", "c1", "c2"), pager.messages().map { it.id })
    }

    @Test
    fun pager_exhaustsAtBeginning() {
        val pager = ChannelPagerState(listOf("0001.json"))
        assertTrue(pager.hasOlder())
        pager.onLoaded("0001.json", listOf(msg("a")))
        assertFalse(pager.hasOlder())
        assertEquals(null, pager.nextFileToLoad())
    }

    @Test
    fun pager_appendLiveAddsToNewestChunk() {
        val pager = ChannelPagerState(listOf("0001.json"))
        pager.onLoaded("0001.json", listOf(msg("a")))
        pager.appendLive("0001.json", msg("b"))
        assertEquals(listOf("a", "b"), pager.messages().map { it.id })
    }

    @Test
    fun pager_emptyChannelHasNothing() {
        val pager = ChannelPagerState(emptyList())
        assertFalse(pager.hasOlder())
        assertTrue(pager.messages().isEmpty())
    }

    // ---------- Read more (characters built from code points to avoid source-encoding ambiguity) ----------

    @Test
    fun readMore_neverSplitsSurrogatePair() {
        val emoji = String(Character.toChars(0x1F600)) // grinning face, a surrogate pair
        val text = "aaaaa" + emoji + "bbbbb"
        val cut = ReadMore.nextCutIndex(text, fromChar = 0, incrementBytes = 5)
        // The byte-accurate walk lands on the emoji start (index 5) — never index 6 (the low surrogate).
        assertTrue(cut != 6)
        val bi = BreakIterator.getCharacterInstance().apply { setText(text) }
        assertTrue(bi.isBoundary(cut))
    }

    @Test
    fun readMore_snapsPastCombiningGrapheme() {
        // 'e' + U+0301 (combining acute) is ONE grapheme cluster, built from code points.
        val cluster = "e" + 0x0301.toChar()
        val text = "xxxxx" + cluster + "yyyyy"
        // 5 bytes of x + 1 byte of 'e' = 6 >= 6, so the walk stops mid-cluster (index 6); must snap to 7.
        val cut = ReadMore.nextCutIndex(text, fromChar = 0, incrementBytes = 6)
        assertEquals(7, cut)
        val bi = BreakIterator.getCharacterInstance().apply { setText(text) }
        assertTrue(bi.isBoundary(cut))
        assertTrue(text.substring(0, cut).endsWith(cluster)) // whole grapheme included
    }

    @Test
    fun readMore_remainderWithinIncrementReturnsEnd() {
        val text = "short"
        assertEquals(text.length, ReadMore.nextCutIndex(text, 0, 1_048_576))
    }
}
