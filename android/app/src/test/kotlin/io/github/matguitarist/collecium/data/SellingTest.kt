package io.github.matguitarist.collecium.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SellingTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val library by lazy { Library.open(context, "selling-${UUID.randomUUID()}.db") }
    private val game = ItemEdit("Paper Harbor", ItemKind.Game, "Nintendo Switch", null)
    private val item by lazy { library.addByHand(game, "Canada") }
    private val copy get() = library.item(item)!!.copies.first()

    private fun edit(paid: Money?, sold: Money? = null, isSold: Boolean = false) =
        CopyEdit(Completeness.New, Conditions(), paid, LocalDate.of(2026, 12, 25), "", "", "", sold, isSold)

    @Test
    fun aSoldCopyKeepsBothPricesAndComesBack() {
        library.save(item, copy.id, edit(Money(4999, "EUR")), null, isValueChanged = false)
        val before = library.sell(copy.id, Money(3000, "EUR"))!!
        assertEquals(CopyStatus.Sold, library.shelf().single().status)
        assertEquals(Money(4999, "EUR") to Money(3000, "EUR"), copy.paid to copy.sold)
        library.putBack(before)
        assertEquals(CopyStatus.Owned, copy.status)
        assertNull(copy.sold)
        library.sell(copy.id, null)
        library.keep(copy.id)
        assertEquals(CopyStatus.Owned to Money(4999, "EUR"), copy.status to copy.paid)
    }

    @Test
    fun whatWasSoldCanBeCorrected() {
        library.sell(copy.id, Money(3000, "CAD"))
        library.save(item, copy.id, edit(null, Money(3500, "USD"), isSold = true), null, isValueChanged = false)
        assertEquals(Money(3500, "USD"), copy.sold)
        assertEquals(CopyStatus.Sold, copy.status)
    }

    @Test
    fun aGameSoldThenFoundAgainIsAnotherCopy() {
        val sold = copy.id
        library.sell(sold, null)
        assertEquals(item, library.addByHand(game, "Canada"))
        val copies = library.item(item)!!.copies
        assertEquals(setOf(CopyStatus.Owned, CopyStatus.Sold), copies.map { it.status }.toSet())
        assertNotEquals(sold, copies.first { it.status == CopyStatus.Owned }.id)
        // Once: the one that's here isn't added again.
        library.addByHand(game, "Canada")
        assertEquals(2, library.item(item)!!.copies.size)
    }

    @Test
    fun aStatusFromALaterVersionReadsAsOwned() = assertEquals(CopyStatus.Owned, CopyStatus.of("lent"))
}
