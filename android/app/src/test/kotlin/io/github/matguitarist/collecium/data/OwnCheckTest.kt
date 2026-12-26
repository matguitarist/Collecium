package io.github.matguitarist.collecium.data

import io.github.matguitarist.collecium.data.OwnCheck.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class OwnCheckTest {
    private fun shelf(title: String, item: String, platform: String = "Nintendo Switch", status: CopyStatus = CopyStatus.Owned) =
        ShelfCopy("c-$item", item, ItemKind.Game, title, platform, status, null, true)

    private fun item(title: String, id: String, vararg copies: CopyStatus) = ItemDetail(
        id, ItemKind.Game, title, "Nintendo Switch 2", null, null, null, null, null, null,
        copies.mapIndexed { index, status -> CopyDetail("$id-$index", status, null, Conditions(), null, null, null, null, null) }, emptyMap(),
    )

    private val shelf = listOf(shelf("Paper Harbor", "i1"), shelf("Tin Lantern", "i2", status = CopyStatus.Wanted))

    @Test
    fun saysHowItIsOwned() {
        assertEquals(State.Owned, OwnCheck.of("1", item("Paper Harbor", "i1", CopyStatus.Owned), shelf).state)
        assertEquals(emptyList<ShelfCopy>(), OwnCheck.of("1", item("Paper Harbor", "i1", CopyStatus.Owned), shelf).others)
        assertEquals(State.Wanted, OwnCheck.of("1", item("Tin Lantern", "i2", CopyStatus.Wanted), shelf).state)
        assertEquals(State.NotOwned, OwnCheck.of("1", item("Gray Box", "i3"), shelf).state)
        // Sold: neither yours nor wanted, and not another version of anything.
        assertEquals(State.NotOwned, OwnCheck.of("1", item("Gray Box", "i3", CopyStatus.Sold), shelf + shelf("Gray Box", "i4", status = CopyStatus.Sold)).state)
    }

    @Test
    fun anotherPlatformOrEditionIsAnotherVersion() {
        for (title in listOf("Paper Harbor", "Paper Harbor: Gold Edition", "Paper Harbor - Game of the Year Edition", "Paper Harbor Deluxe Edition", "Paper Harbor [Limited Edition]")) {
            val check = OwnCheck.of("1", item(title, "i9"), shelf)
            assertEquals(title, State.OtherVersion, check.state)
            assertEquals(listOf("i1"), check.others.map { it.itemId })
        }
        // Wanted isn't owned, and a sequel is another game.
        assertEquals(State.NotOwned, OwnCheck.of("1", item("Tin Lantern", "i9"), shelf).state)
        assertEquals(State.NotOwned, OwnCheck.of("1", item("Paper Harbor 2", "i9"), shelf).state)
    }

    @Test
    fun aShopsNameIsEnoughToFindIt() {
        assertEquals(State.OtherVersion, OwnCheck.unknown("1", "Paper Harbor - PS5", "Paper Harbor", shelf).state)
        assertEquals(State.Unknown, OwnCheck.unknown("1", null, null, shelf).state)
    }

    @Test
    fun aBookIsNotTheGameMadeFromIt() {
        val book = ShelfCopy("b", "b1", ItemKind.Book, "Tin Tides", null, CopyStatus.Owned, null, false, author = "Ana Blé")
        fun ids(kind: ItemKind, author: String?) = OwnCheck.others("Tin Tides", listOf(book, shelf("Tin Tides", "g1")), kind, author).map { it.itemId }
        assertEquals(listOf("g1"), ids(ItemKind.Game, null))
        assertEquals(listOf("b1"), ids(ItemKind.Book, "Ana Ble"))
        assertEquals(emptyList<String>(), ids(ItemKind.Book, "Tom Quai"))
    }

    @Test
    fun onlyTheEditionIsLeftOut() {
        assertEquals(OwnCheck.editionless("Skyward Tin"), OwnCheck.editionless("Skyward Tin Standard Edition"))
        assertNotEquals("", OwnCheck.editionless("Gold Edition"))
        assertNotEquals(OwnCheck.editionless("Day of the Lantern"), OwnCheck.editionless("Lantern"))
    }
}
