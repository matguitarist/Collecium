package io.github.matguitarist.collecium.data

/** The collections there are: a type is one as soon as it's started, or something of it is owned. Each has its own page. */
object Started {
    /** A wish isn't a collection. */
    fun all(started: Set<CollectionType>, copies: List<ShelfCopy>): Set<CollectionType> =
        started + copies.filter { it.status == CopyStatus.Owned }.map { it.kind.type }

    /** The page, of [pages], where something of a [type] that has none is told: the first. */
    fun pageOf(type: CollectionType, pages: List<CollectionType>): CollectionType? = if (type in pages) type else pages.firstOrNull()
}
