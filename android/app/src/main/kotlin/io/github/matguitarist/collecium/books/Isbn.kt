package io.github.matguitarist.collecium.books

import io.github.matguitarist.androidlib.barcode.Gtin

/** A book's number. The barcode on its back is the number itself, in 13 digits. */
object Isbn {
    /** 9790 is for sheet music. */
    fun isBook(code: String) = code.length == 13 && (code.startsWith("978") || code.startsWith("979")) && !code.startsWith("9790")

    /** A number typed from a book or a box. The 10 digits of a book from before 2007 become the 13 of today. */
    fun codeIn(text: String): String? = Gtin.normalized(text) ?: fromTen(text)

    private fun fromTen(text: String): String? {
        val typed = text.uppercase().filter { it in '0'..'9' || it == 'X' }
        // Its last digit can be X, for ten, which a number keyboard doesn't have.
        val number = if (typed.length == 9 && 'X' !in typed) typed + "X" else typed
        if (number.length != 10 || 'X' in number.dropLast(1)) return null
        val sum = number.mapIndexed { index, char -> (10 - index) * if (char == 'X') 10 else char.digitToInt() }.sum()
        if (sum % 11 != 0) return null
        val digits = "978" + number.dropLast(1)
        val check = digits.mapIndexed { index, char -> char.digitToInt() * if (index % 2 == 0) 1 else 3 }.sum()
        return digits + (10 - check % 10) % 10
    }
}
