package io.github.matguitarist.collecium.data

/** A copy on the wishlist, and what's already owned of it. */
data class Wish(
    val copy: ShelfCopy, val isOwned: Boolean,
    /** Yours of the same game on another platform, or in another edition. */
    val other: ShelfCopy?,
) {
    companion object {
        /** The wishlist of a [shelf], in its order. */
        fun of(shelf: List<ShelfCopy>): List<Wish> = shelf.filter { it.status == CopyStatus.Wanted }.map { copy ->
            val isOwned = shelf.any { it.status == CopyStatus.Owned && it.itemId == copy.itemId }
            Wish(copy, isOwned, if (isOwned) null else OwnCheck.others(copy.title, shelf, copy.kind, copy.author).firstOrNull())
        }
    }
}
