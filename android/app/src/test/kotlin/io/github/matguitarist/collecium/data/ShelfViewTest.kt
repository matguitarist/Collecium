package io.github.matguitarist.collecium.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ShelfViewTest {
    private fun copy(title: String, platform: String = "Nintendo Switch", added: String? = null, paid: Money? = null, value: Money? = null, tags: String? = null, codes: List<String> = emptyList()) =
        ShelfCopy(title, title, ItemKind.Game, title, platform, CopyStatus.Owned, null, true, null, added?.let(LocalDate::parse), paid, value, tags, null, codes)

    private val shelf = listOf(
        copy("Café Lantern", added = "2024-07-23", paid = Money(4999, "CAD"), tags = "cozy, gift"),
        copy("Spider-Harbor", platform = "Sony Playstation 4", added = "2025-05-03", value = Money(9000, "CAD")),
        copy("The Smart Keeper's Tale", paid = Money(100000, "JPY"), value = Money(1000, "CAD"), codes = listOf("045496592172")),
        copy("Zebra Box", added = "2023-08-09", paid = Money(0, "CAD")),
    )

    private fun found(text: String) = ShelfSearch(shelf).find(text).map { it.title }

    @Test
    fun accentsCapitalsAndTheDontMatter() {
        assertEquals(listOf("Café Lantern"), found("CAFE"))
        assertEquals(listOf("Café Lantern"), found("lant caf"))
        assertEquals(listOf("The Smart Keeper's Tale"), found("the smart"))
        assertEquals(listOf("The Smart Keeper's Tale"), found("keepers"))
        assertEquals(listOf("Spider-Harbor"), found("spiderharb"))
        assertEquals(shelf.map { it.title }, found("  "))
    }

    @Test
    fun aWordIsFoundByItsStart() {
        assertEquals(emptyList<String>(), found("art"))
        assertEquals(emptyList<String>(), found("lantern zebra"))
    }

    @Test
    fun platformsTagsAndBarcodesCount() {
        assertEquals(listOf("Spider-Harbor"), found("spider playstation"))
        assertEquals(listOf("Café Lantern"), found("cozy"))
        for (code in listOf("045496592172", "0045496592172", "0454965")) assertEquals(code, listOf("The Smart Keeper's Tale"), found(code))
    }

    @Test
    fun theLatestAndTheHighestComeFirstAndTheUnknownLast() {
        fun by(sort: ShelfSort) = sort.of(shelf).map { it.title.substringBefore(' ') }
        assertEquals(listOf("Café", "Spider-Harbor", "The", "Zebra"), by(ShelfSort.Title))
        assertEquals(listOf("Spider-Harbor", "Café", "Zebra", "The"), by(ShelfSort.Added))
        assertEquals(listOf("Spider-Harbor", "The", "Café", "Zebra"), by(ShelfSort.Value))
        // Dollars first, as most are: 1,000 yen isn't more than 49.99 dollars.
        assertEquals(listOf("Café", "Zebra", "The", "Spider-Harbor"), by(ShelfSort.Paid))
    }
}
