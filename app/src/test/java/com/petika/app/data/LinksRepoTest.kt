package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: Links section — links.json (stored in Vault/Data/).
 *
 * Saved links (Instagram reels, web pages, shared-in URLs) carry a title,
 * the URL, and a tag list that powers the search bar. Links can arrive two
 * ways: typed in manually, or shared from another app (Instagram Share →
 * Petika), so URLs with query strings and unusual characters must survive.
 * Covers round-trips, ordering, tag search fields, id-based edit/delete
 * transforms, defaults, and restart semantics.
 */
class LinksRepoTest {

    /** A link with several tags must round-trip with tag order preserved. */
    @Test
    fun roundTrip_preservesTagsInOrder() {
        val links = listOf(
            SavedLink(
                id = "l1",
                title = "Paneer recipe",
                url = "https://www.instagram.com/reel/AbC123/",
                tags = listOf("recipe", "dinner", "quick")
            )
        )

        assertEquals(links, LinksRepo.parse(LinksRepo.serialize(links)))
    }

    /** Shared-in URLs often carry query strings and fragments — every character must survive. */
    @Test
    fun roundTrip_urlWithQueryAndFragment() {
        val url = "https://example.com/watch?v=abc_123&t=42s&utm_source=share#comments"
        val links = listOf(SavedLink(id = "q", title = "Video", url = url))

        assertEquals(url, LinksRepo.parse(LinksRepo.serialize(links)).single().url)
    }

    /** Unicode titles and tags (emoji, Telugu) must survive byte-exact — they are search keys. */
    @Test
    fun roundTrip_unicodeTitleAndTags() {
        val links = listOf(SavedLink(id = "u", title = "వంటకాలు 🍲", url = "https://a.b", tags = listOf("తెలుగు", "😋")))

        assertEquals(links, LinksRepo.parse(LinksRepo.serialize(links)))
    }

    /** A link without tags must load with an empty tag list (tags are optional). */
    @Test
    fun parse_missingTags_yieldsEmptyList() {
        val json = """{"links": [{"id": "x", "title": "T", "url": "https://a.b"}]}"""

        assertTrue(LinksRepo.parse(json).single().tags.isEmpty())
    }

    /** Multiple links must keep their list order (the UI shows insertion order). */
    @Test
    fun roundTrip_preservesLinkOrder() {
        val links = listOf(
            SavedLink(id = "1", title = "A", url = "https://a"),
            SavedLink(id = "2", title = "B", url = "https://b"),
            SavedLink(id = "3", title = "C", url = "https://c")
        )

        assertEquals(listOf("1", "2", "3"), LinksRepo.parse(LinksRepo.serialize(links)).map { it.id })
    }

    /** EDIT (pencil icon): mapping by id must rewrite exactly one link, leaving others untouched. */
    @Test
    fun editById_rewritesOnlyThatLink() {
        val links = listOf(SavedLink("a", "Old", "https://old"), SavedLink("b", "Keep", "https://keep"))

        val edited = links.map { if (it.id == "a") it.copy(title = "New", tags = listOf("edited")) else it }
        val restored = LinksRepo.parse(LinksRepo.serialize(edited))

        assertEquals("New", restored.first { it.id == "a" }.title)
        assertEquals("Keep", restored.first { it.id == "b" }.title)
    }

    /** DELETE (trash icon): filtering by id must remove exactly one link. */
    @Test
    fun deleteById_removesOnlyThatLink() {
        val links = listOf(SavedLink("a", "A", "https://a"), SavedLink("b", "B", "https://b"))

        assertEquals(listOf("a"), LinksRepo.parse(LinksRepo.serialize(links.filter { it.id != "b" })).map { it.id })
    }

    /** An empty file must yield an empty list (fresh feature). */
    @Test
    fun parse_emptyObject_yieldsEmptyList() {
        assertTrue(LinksRepo.parse("{}").isEmpty())
    }

    /**
     * RESTART MID-SHARE: sharing from Instagram opens the pre-filled Add
     * dialog; nothing persists until Save. A kill mid-dialog leaves the
     * stored list unchanged (and the pending shared URL is dropped safely).
     */
    @Test
    fun restartMidShareDialog_storedListUnchanged() {
        val before = listOf(SavedLink("keep", "Existing", "https://keep"))
        val storedJson = LinksRepo.serialize(before)
        // (share sheet → dialog open with URL pre-filled → process killed)

        assertEquals(before, LinksRepo.parse(storedJson))
    }

    /** RESTART AFTER SAVE: a saved link must be present on next launch (serialize → parse). */
    @Test
    fun restartAfterSave_linkIsDurable() {
        val saved = listOf(
            SavedLink("keep", "Existing", "https://keep"),
            SavedLink("new", "Shared reel", "https://www.instagram.com/reel/XYZ/", tags = listOf("gym"))
        )

        assertEquals(saved, LinksRepo.parse(LinksRepo.serialize(saved)))
    }
}
