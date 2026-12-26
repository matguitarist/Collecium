package io.github.matguitarist.collecium.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WishTest {
    private fun copy(title: String, item: String, status: CopyStatus, platform: String = "Nintendo Switch") =
        ShelfCopy("$item-${status.id}", item, ItemKind.Game, title, platform, status, null, true)

    @Test
    fun saysWhatIsAlreadyOwned() {
        val shelf = listOf(
            copy("Gray Box", "i1", CopyStatus.Wanted), copy("Paper Harbor", "i2", CopyStatus.Owned), copy("Paper Harbor", "i2", CopyStatus.Wanted),
            copy("Paper Harbor: Gold Edition", "i3", CopyStatus.Wanted, "Sony Playstation 5"),
        )
        val wishes = Wish.of(shelf)
        assertEquals(listOf("i1", "i2", "i3"), wishes.map { it.copy.itemId })
        assertEquals(listOf(false, true, false), wishes.map { it.isOwned })
        assertEquals(listOf(null, null, "i2"), wishes.map { it.other?.itemId })
    }

    @Test
    fun aWantedCopyIsNotAnotherVersion() =
        assertEquals(null, Wish.of(listOf(copy("Gray Box", "i1", CopyStatus.Wanted), copy("Gray Box", "i2", CopyStatus.Wanted))).first().other)
}
