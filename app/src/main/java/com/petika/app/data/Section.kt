package com.petika.app.data

/**
 * Stable string IDs for the drawer sections (A-1). Navigation state and the
 * saved order both key on these IDs, never on list indices — so reordering (or
 * adding a section in v1.1) can't change which screen is open or scramble a
 * user's saved order.
 */
enum class Section(val id: String) {
    HOME("home"),
    MEMORIES("memories"),
    CALENDAR("calendar"),
    REMINDERS("reminders"),
    TODO("todo"),
    EXPENSES("expenses"),
    LINKS("links"),
    NOTES("notes"),
    HEALTH("health"),
    DIARY("diary"),
    VAULT("vault"),
    SECURE("secure"),
    ZIP("zip"),
    SETTINGS("settings"),
    ABOUT("about");

    companion object {
        /** The default drawer order. */
        val DEFAULT_ORDER: List<String> = entries.map { it.id }

        /** Home is pinned first; Settings then About are pinned last (A-3). */
        const val PINNED_FIRST = "home"
        val PINNED_LAST = listOf("settings", "about")

        /** The freely-reorderable middle, in default order. */
        val REORDERABLE: List<String> =
            DEFAULT_ORDER.filter { it != PINNED_FIRST && it !in PINNED_LAST }

        fun byId(id: String?): Section? = entries.firstOrNull { it.id == id }

        /**
         * Resolve a stored order into the actual drawer order (A-2), pure & tested:
         *  1. Unknown IDs in [stored] are dropped.
         *  2. Known IDs missing from [stored] are inserted at their DEFAULT position
         *     (not appended) — so a v1.1 section lands where the default layout wants it.
         *  3. Pins are enforced regardless of [stored]: Home first, Settings+About last.
         */
        fun resolveOrder(stored: List<String>): List<String> {
            val middleSet = REORDERABLE.toSet()
            val storedMiddle = stored.filter { it in middleSet }.distinct().toMutableList()

            // Insert any middle section absent from the stored order at its default slot.
            REORDERABLE.filter { it !in storedMiddle }.forEach { missing ->
                val defIdx = REORDERABLE.indexOf(missing)
                val insertAt = storedMiddle.indexOfFirst { REORDERABLE.indexOf(it) > defIdx }
                if (insertAt < 0) storedMiddle.add(missing) else storedMiddle.add(insertAt, missing)
            }

            return buildList {
                add(PINNED_FIRST)
                addAll(storedMiddle)
                addAll(PINNED_LAST)
            }
        }

        /** Serialize/parse the order as a single comma-joined DataStore string (frozen contract). */
        fun encodeOrder(ids: List<String>): String = ids.joinToString(",")
        fun decodeOrder(stored: String?): List<String> =
            stored?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
    }
}
