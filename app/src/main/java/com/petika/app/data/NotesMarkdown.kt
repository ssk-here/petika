package com.petika.app.data

import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Pure codec for the one-file-per-note format: a JSON frontmatter block (a JSON
 * object IS valid YAML, so Obsidian/markdown tools can read it) followed by the
 * verbatim body.
 *
 *   ---
 *   {"version":1,"id":"…","title":"…","color":"#C8E6C9","updated":"2026-07-09"}
 *   ---
 *   the body text, exactly as typed
 *
 * `title` lives in the frontmatter (not just the slugged filename) so it round-trips
 * losslessly — the slug is cosmetic. All logic here is pure and unit-tested.
 */
object NotesMarkdown {

    const val EXT = ".md"
    private const val SLUG_MAX = 40

    // Strict-JSON frontmatter fenced by --- lines; body is everything after.
    private val FRONTMATTER = Regex("^---\\r?\\n(.*?)\\r?\\n---\\r?\\n?(.*)$", RegexOption.DOT_MATCHES_ALL)

    /** Lowercase, hyphenate ASCII alphanumerics, cap length; "note" when nothing usable remains. */
    fun slug(title: String): String {
        val s = title.lowercase(Locale.ROOT)
            .map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }
            .joinToString("")
            .replace(Regex("-+"), "-")
            .trim('-')
            .take(SLUG_MAX)
            .trim('-')
        return s.ifEmpty { "note" }
    }

    fun fileName(note: Note): String = "${slug(note.title)}-${note.id.take(8)}$EXT"

    fun serialize(note: Note): String {
        val fm = JSONObject()
            .put("version", 1)
            .put("id", note.id)
            .put("title", note.title)
            .put("color", note.color)
            .put("updated", note.updated)
        note.voiceFile?.let {
            fm.put("voiceFile", it)
            fm.put("voiceName", note.voiceName)
        }
        return "---\n$fm\n---\n${note.body}"
    }

    /**
     * Parse a .md file into a [Note]. Malformed/absent frontmatter → the whole file
     * becomes the body with a fresh id (graceful recovery — never throws, never loses
     * the body). [fallbackUpdated] is the file's last-modified date when available.
     */
    fun parse(
        content: String,
        fallbackId: String = UUID.randomUUID().toString(),
        fallbackUpdated: String,
        defaultColor: String
    ): Note {
        val m = FRONTMATTER.find(content)
        if (m != null) {
            val fmText = m.groupValues[1]
            val body = m.groupValues[2]
            val fm = runCatching { JSONObject(fmText) }.getOrNull()
            if (fm != null) {
                return Note(
                    id = fm.optString("id").ifBlank { fallbackId },
                    title = fm.optString("title"),
                    body = body,
                    color = fm.optString("color").ifBlank { defaultColor },
                    updated = fm.optString("updated").ifBlank { fallbackUpdated },
                    voiceFile = fm.optString("voiceFile").ifBlank { null },
                    voiceName = fm.optString("voiceName", "Voice note")
                )
            }
        }
        // No/invalid frontmatter — treat everything as the body.
        return Note(
            id = fallbackId,
            title = "",
            body = content,
            color = defaultColor,
            updated = fallbackUpdated
        )
    }

    /** Pure migration plan: legacy `notes.json` → list of (fileName, fileContent) .md files. */
    fun migrationPlan(notesJson: String): List<Pair<String, String>> =
        NotesRepo.parseLegacy(notesJson).map { fileName(it) to serialize(it) }
}
