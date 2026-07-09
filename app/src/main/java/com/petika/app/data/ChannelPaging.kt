package com.petika.app.data

import java.text.BreakIterator

/** A chunk that has been loaded into memory for display. */
data class LoadedChunk(val file: String, val messages: List<ChannelMessage>)

/**
 * Pure lazy-load state for a channel view (no UI, no I/O). Opening a channel loads
 * only the newest chunk; scrolling up loads previous chunks and prepends them. This
 * holder decides *which* file to load next and maintains ordered in-memory state so
 * the screen can drive `Dispatchers.IO` loads and preserve scroll position. Unit-tested.
 */
class ChannelPagerState(chunkFilesOldestToNewest: List<String>) {

    private val files = chunkFilesOldestToNewest
    // Index of the next (older) chunk to load; starts at the newest and walks backwards.
    private var nextIndex = files.size - 1
    private val _loaded = ArrayDeque<LoadedChunk>()

    /** Loaded chunks, oldest-first (the render order for a top-to-bottom list). */
    val loaded: List<LoadedChunk> get() = _loaded.toList()

    /** All loaded messages, oldest → newest. */
    fun messages(): List<ChannelMessage> = _loaded.flatMap { it.messages }

    fun hasOlder(): Boolean = nextIndex >= 0

    /** The file to hand to the I/O layer for the next older load, or null at the beginning. */
    fun nextFileToLoad(): String? = if (hasOlder()) files[nextIndex] else null

    /** Record the result of loading [file]: prepend it (older goes on top) and advance the cursor. */
    fun onLoaded(file: String, messages: List<ChannelMessage>) {
        _loaded.addFirst(LoadedChunk(file, messages))
        nextIndex--
    }

    /** A new sent/received message appends to the newest loaded chunk (or a fresh tail). */
    fun appendLive(file: String, message: ChannelMessage) {
        val last = _loaded.lastOrNull()
        if (last != null && last.file == file) {
            _loaded[_loaded.size - 1] = last.copy(messages = last.messages + message)
        } else {
            _loaded.addLast(LoadedChunk(file, listOf(message)))
        }
    }
}

/**
 * Progressive rendering for a single oversized message ("Read more") — a DISPLAY rule
 * only; storage keeps the message whole. Reveals ~[RENDER_INCREMENT_BYTES] more each tap,
 * always cutting on a grapheme-cluster boundary so a surrogate pair or combining sequence
 * is never split. Pure and unit-tested.
 */
object ReadMore {

    const val RENDER_INCREMENT_BYTES = 1_048_576 // 1 MB per reveal (tunable)

    /**
     * The character index that reveals roughly [incrementBytes] more UTF-8 bytes past
     * [fromChar], snapped forward to the nearest grapheme boundary. Returns text.length
     * when the remainder fits within the increment.
     */
    fun nextCutIndex(text: String, fromChar: Int, incrementBytes: Int = RENDER_INCREMENT_BYTES): Int {
        if (fromChar >= text.length) return text.length
        var i = fromChar
        var bytes = 0
        while (i < text.length && bytes < incrementBytes) {
            val cp = text.codePointAt(i)
            bytes += utf8Length(cp)
            i += Character.charCount(cp)
        }
        if (i >= text.length) return text.length
        val bi = BreakIterator.getCharacterInstance()
        bi.setText(text)
        val cut = if (bi.isBoundary(i)) i else bi.following(i)
        return (if (cut == BreakIterator.DONE) text.length else cut).coerceIn(fromChar, text.length)
    }

    private fun utf8Length(codePoint: Int): Int = when {
        codePoint < 0x80 -> 1
        codePoint < 0x800 -> 2
        codePoint < 0x10000 -> 3
        else -> 4
    }
}
