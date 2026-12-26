package io.github.matguitarist.collecium.data

import org.junit.Assert.assertEquals
import org.junit.Test

class StartedTest {
    private fun copy(kind: ItemKind, status: CopyStatus = CopyStatus.Owned) = ShelfCopy("${kind.id}-${status.id}", kind.id, kind, "Paper Harbor", null, status, null, true)

    @Test
    fun whatIsStartedOrOwnedIsACollection() {
        // A library from before collections could be started, and a console, which is games'.
        assertEquals(setOf(CollectionType.Games), Started.all(emptySet(), listOf(copy(ItemKind.Console), copy(ItemKind.Movie, CopyStatus.Wanted))))
        assertEquals(setOf(CollectionType.Games, CollectionType.Books), Started.all(setOf(CollectionType.Books), listOf(copy(ItemKind.Game))))
        assertEquals(emptySet<CollectionType>(), Started.all(emptySet(), emptyList()))
    }

    @Test
    fun whatHasNoPageIsToldOnTheFirst() {
        val pages = listOf(CollectionType.Games, CollectionType.Books)
        assertEquals(CollectionType.Books, Started.pageOf(CollectionType.Books, pages))
        assertEquals(CollectionType.Games, Started.pageOf(CollectionType.Movies, pages))
        assertEquals(null, Started.pageOf(CollectionType.Movies, emptyList()))
    }

    @Test
    fun everyReadyTypeSearchesItsOwnKind() {
        for (type in CollectionType.entries.filter { it.isReady }) assertEquals(type, type.mainKind.type)
    }
}
