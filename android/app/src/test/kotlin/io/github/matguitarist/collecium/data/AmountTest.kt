package io.github.matguitarist.collecium.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class AmountTest {
    @Test
    fun aCommaOrAPointIsTheSame() {
        for (text in listOf("49.99", "49,99", "49,99 $", "$49.99", " 49.99 ")) assertEquals(text, 4999L, Amount.cents(text))
        for (text in listOf("1234.5", "1 234,50", "1,234.50", "1.234,50", "1" + 0x202F.toChar() + "234,50")) assertEquals(text, 123450L, Amount.cents(text))
        assertEquals(5000L, Amount.cents("50"))
        assertEquals(5000L, Amount.cents("50."))
        assertEquals(0L, Amount.cents("0"))
        assertEquals(123400L, Amount.cents("1,234"))
    }

    @Test
    fun anythingElseIsRefused() {
        for (text in listOf("", "abc", "-5", ".", "4.9.9", "12,3456", "0,500", "1234567890", "1,23,456")) assertNull(text, Amount.cents(text))
    }

    @Test
    fun whatIsShownReadsBackTheSame() {
        assertEquals("49,99", Amount.text(4999, Locale.CANADA_FRENCH))
        assertEquals("49.90", Amount.text(4990, Locale.CANADA))
        assertEquals("50", Amount.text(5000, Locale.CANADA))
        for (cents in listOf(0L, 5L, 4999L, 123456789L)) assertEquals(cents, Amount.cents(Amount.text(cents, Locale.CANADA_FRENCH)))
    }
}
