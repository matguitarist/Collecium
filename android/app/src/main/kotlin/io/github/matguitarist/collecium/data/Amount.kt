package io.github.matguitarist.collecium.data

import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.util.Locale

/** An amount of money as people type it: "49.99", "49,99", "1 234,56 $", "1,234.56". */
object Amount {
    /** In cents. Null when it isn't an amount. */
    fun cents(text: String): Long? {
        val bare = text.filterNot { it.isWhitespace() || it == 0xA0.toChar() || it == 0x202F.toChar() || Character.getType(it) == Character.CURRENCY_SYMBOL.toInt() }
        if (bare.isEmpty() || bare.any { it !in '0'..'9' && it != '.' && it != ',' }) return null
        val last = bare.indexOfLast { it == '.' || it == ',' }
        val decimals = if (last < 0) "" else bare.substring(last + 1)
        // Three digits after it: it groups thousands.
        val isDecimal = last >= 0 && decimals.length <= 2
        val whole = if (isDecimal) bare.substring(0, last) else bare
        val groups = whole.split('.', ',')
        if (groups.size > 1 && (groups.first().length !in 1..3 || groups.first().startsWith("0") || groups.drop(1).any { it.length != 3 })) return null
        val digits = groups.joinToString("")
        if (digits.isEmpty() || digits.length > 9) return null
        return digits.toLong() * 100 + if (isDecimal) decimals.padEnd(2, '0').toLong() else 0
    }

    /** To start typing from: no currency, and no cents when there are none. */
    fun text(cents: Long, language: Locale): String {
        val amount = BigDecimal.valueOf(cents, 2)
        return if (cents % 100 == 0L) amount.toBigInteger().toString()
        else amount.toPlainString().replace('.', DecimalFormatSymbols.getInstance(language).decimalSeparator)
    }
}
