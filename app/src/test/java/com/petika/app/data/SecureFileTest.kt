package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * TEST SUITE: Secure section — the self-contained secure.txt (v2) format.
 *
 * v2 fixes the "uninstall kills your secrets" flaw: the PBKDF2 salt and the
 * password-wrapped data key live INSIDE the file, so it is portable — copy it
 * (or restore a backup) to any phone and the password alone unlocks it. It
 * also carries the user's plaintext password hint (max 3000 chars, shown on
 * the lock screen). These tests pin the codec and the legacy-detection rule
 * that triggers migration of v1 files.
 */
class SecureFileTest {

    private val sample = SecureFile.Content(
        salt = "c2FsdA==",
        wrappedKey = "d3JhcHBlZA==",
        hint = "The usual one, uppercase first letter",
        data = "aXZjaXBoZXJ0ZXh0"
    )

    /** All four fields must survive a write→read round-trip unchanged. */
    @Test
    fun roundTrip_preservesAllFields() {
        assertEquals(sample, SecureFile.parse(SecureFile.serialize(sample)))
    }

    /** A hint at exactly the 3000-character limit must round-trip intact. */
    @Test
    fun roundTrip_hintAtMaxLength() {
        val maxHint = "h".repeat(SecureFile.HINT_MAX_CHARS)

        val restored = SecureFile.parse(SecureFile.serialize(sample.copy(hint = maxHint)))!!

        assertEquals(SecureFile.HINT_MAX_CHARS, restored.hint.length)
    }

    /** An over-long hint (hand-edited file) must be truncated to the limit, never crash. */
    @Test
    fun parse_overlongHint_isTruncated() {
        val content = sample.copy(hint = "x".repeat(SecureFile.HINT_MAX_CHARS + 500))

        val restored = SecureFile.parse(SecureFile.serialize(content))!!

        assertEquals(SecureFile.HINT_MAX_CHARS, restored.hint.length)
    }

    /** A missing hint must default to empty — the hint is optional. */
    @Test
    fun parse_missingHint_defaultsToEmpty() {
        val json = """{"version": 2, "salt": "cw==", "wrappedKey": "dw==", "data": "ZA=="}"""

        assertEquals("", SecureFile.parse(json)!!.hint)
    }

    /** Unicode hints (Telugu, emoji) must survive byte-exact. */
    @Test
    fun roundTrip_unicodeHint() {
        val restored = SecureFile.parse(SecureFile.serialize(sample.copy(hint = "మా ఊరి పేరు 🏡")))!!

        assertEquals("మా ఊరి పేరు 🏡", restored.hint)
    }

    /** LEGACY DETECTION: a v1 file (bare Base64 payload) must parse as null → triggers migration on unlock. */
    @Test
    fun parse_legacyBareBase64_returnsNull() {
        assertNull(SecureFile.parse("aXZjaXBoZXJ0ZXh0YmFzZTY0..."))
    }

    /** Blank/absent content must parse as null → the setup screen is shown. */
    @Test
    fun parse_blankOrNull_returnsNull() {
        assertNull(SecureFile.parse(null))
        assertNull(SecureFile.parse(""))
        assertNull(SecureFile.parse("   "))
    }

    /** A future/lower version number without v2 fields must not be misread as v2. */
    @Test
    fun parse_versionBelowTwo_returnsNull() {
        assertNull(SecureFile.parse("""{"version": 1, "data": "ZA=="}"""))
    }
}
