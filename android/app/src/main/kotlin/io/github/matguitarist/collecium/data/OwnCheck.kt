package io.github.matguitarist.collecium.data

import io.github.matguitarist.collecium.catalog.TitleKey

/** The answer to "do I already own this?" for one box. Nothing is added by asking. */
data class OwnCheck(
    val code: String, val state: State, val title: String? = null, val platform: String? = null, val cover: String? = null,
    val itemId: String? = null,
    /** Yours of this very item. */
    val copies: List<CopyDetail> = emptyList(),
    /** Yours of the same game on another platform, or in another edition. */
    val others: List<ShelfCopy> = emptyList(),
    /** Set by the person's own tap, and what Undo takes back. */
    val taken: Taken? = null,
    val isWanted: Boolean = false,
    val kind: ItemKind? = null, val author: String? = null,
) {
    enum class State { Looking, Owned, Wanted, OtherVersion, NotOwned, Unknown, Offline, LimitReached }

    companion object {
        fun of(code: String, item: ItemDetail, shelf: List<ShelfCopy>): OwnCheck {
            val owned = item.copies.filter { it.status == CopyStatus.Owned }
            val others = others(item.title, shelf, item.kind, item.author).filter { it.itemId != item.id }
            // One that was sold is neither.
            val isWanted = item.copies.any { it.status == CopyStatus.Wanted }
            val state = when {
                owned.isNotEmpty() -> State.Owned
                others.isNotEmpty() -> State.OtherVersion
                isWanted -> State.Wanted
                else -> State.NotOwned
            }
            return OwnCheck(code, state, item.title, item.platform, item.cover, item.id, owned, others, isWanted = isWanted, kind = item.kind, author = item.author)
        }

        /** When only a shop's name for it is known: it may still be one that's here. */
        fun unknown(code: String, name: String?, title: String?, shelf: List<ShelfCopy>, kind: ItemKind = ItemKind.Game): OwnCheck {
            val others = title?.let { others(it, shelf, kind) }.orEmpty()
            return OwnCheck(code, if (others.isEmpty()) State.Unknown else State.OtherVersion, title = name, others = others, kind = kind)
        }

        /** A game isn't another version of the book or movie it's from, nor is one by someone else. */
        internal fun others(title: String, shelf: List<ShelfCopy>, kind: ItemKind = ItemKind.Game, author: String? = null): List<ShelfCopy> {
            val key = editionless(title).ifEmpty { return emptyList() }
            fun isBy(copy: ShelfCopy) = author == null || copy.author == null || TitleKey.of(author) == TitleKey.of(copy.author)
            return shelf.filter {
                it.status == CopyStatus.Owned && it.kind.type == kind.type && editionless(it.title) == key && isBy(it)
            }.distinctBy { it.itemId }
        }

        /** The title's key without the edition it says it is: "Paper Harbor: Gold Edition" is Paper Harbor. */
        internal fun editionless(title: String): String {
            val words = title.split(' ').filter { it.isNotEmpty() }
            val last = words.indexOfLast { it.trim { char -> !char.isLetterOrDigit() }.lowercase() in setOf("edition", "édition") }
            if (last < 1) return TitleKey.bare(title)
            // From the dash, colon or bracket that opens it, else the words that usually come before.
            val opening = (last downTo 1).firstOrNull { words[it - 1].endsWith(':') || words[it - 1] in setOf("-", "–") || words[it].first() in "([" }
            var from = opening ?: last
            if (opening == null) while (from > 1 && words[from - 1].lowercase().trim { !it.isLetter() } in editionWords) from--
            return TitleKey.bare(words.take(from).joinToString(" "))
        }

        private val editionWords = setOf(
            "standard", "deluxe", "gold", "special", "limited", "complete", "definitive", "ultimate", "collector's", "collectors", "collector’s",
            "legendary", "premium", "anniversary", "enhanced", "launch", "day", "one", "game", "of", "the", "year", "goty", "digital", "royal",
        )
    }
}

/** A copy the person added from a check, or moved from the wishlist. */
data class Taken(val copy: String, val status: CopyStatus, val wasWanted: Boolean)
