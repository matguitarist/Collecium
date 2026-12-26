package io.github.matguitarist.collecium.data

import io.github.matguitarist.androidlib.barcode.Gtin
import io.github.matguitarist.collecium.catalog.Platform
import io.github.matguitarist.collecium.catalog.TitleKey
import java.text.Normalizer

/** What the collection is ordered by. [id] is what's remembered. */
enum class ShelfSort(val id: String) {
    Title("title"), Added("added"), Value("value"), Paid("paid");

    /** By title, or from the latest or highest down. What isn't known comes last. [copies] are by title already. */
    fun of(copies: List<ShelfCopy>): List<ShelfCopy> = when (this) {
        Title -> copies
        Added -> copies.sortedWith(compareByDescending(nullsFirst()) { it.addedOn })
        Value -> byMoney(copies) { it.value }
        Paid -> byMoney(copies) { it.paid }
    }

    /** Amounts in two currencies can't be compared: the one used most comes first, then the next. */
    private fun byMoney(copies: List<ShelfCopy>, money: (ShelfCopy) -> Money?): List<ShelfCopy> {
        val uses = copies.mapNotNull { money(it)?.currency }.groupingBy { it }.eachCount()
        return copies.sortedWith(
            compareBy<ShelfCopy> { money(it) == null }.thenByDescending { uses[money(it)?.currency] ?: 0 }
                .thenBy { money(it)?.currency.orEmpty() }.thenByDescending { money(it)?.cents ?: 0 }
        )
    }
}

/** Finds copies by a few letters of anything on them, whatever the accents, capitals and punctuation, or by barcode. */
class ShelfSearch(copies: List<ShelfCopy>) {
    private class Entry(val copy: ShelfCopy, val key: String, val words: List<String>)

    private val entries = copies.map { copy ->
        val platform = copy.platform?.let { "$it ${Platform.named(it)?.label.orEmpty()}" }
        Entry(copy, TitleKey.of(copy.title), words(listOfNotNull(copy.title, platform, copy.author, copy.tags, copy.place).joinToString(" ")))
    }

    fun find(text: String): List<ShelfCopy> {
        val asked = words(text).let { all -> all.filter { it != "the" }.ifEmpty { all } }
        if (asked.isEmpty()) return entries.map { it.copy }
        // "spiderman" is Spider-Man. A few letters only count at the start: "art" isn't in Smart.
        val key = TitleKey.of(text)
        val code = Gtin.normalized(text) ?: text.filter { it.isDigit() }.takeIf { it.length >= 6 && text.none(Char::isLetter) }
        return entries.filter { entry ->
            asked.all { word -> entry.words.any { it.startsWith(word) } } ||
                (key.length >= 2 && entry.key.startsWith(key)) || (key.length >= 5 && key in entry.key) ||
                (code != null && entry.copy.codes.any { it.startsWith(code) })
        }.map { it.copy }
    }

    private fun words(text: String): List<String> {
        val plain = StringBuilder()
        for (char in Normalizer.normalize(text, Normalizer.Form.NFD).lowercase()) when {
            char.isLetterOrDigit() -> plain.append(char)
            // The accent a letter had, and the apostrophe inside a word.
            Character.getType(char) == Character.NON_SPACING_MARK.toInt() || char == '\'' || char == 0x2019.toChar() -> Unit
            else -> plain.append(' ')
        }
        return plain.split(' ').filter { it.isNotEmpty() }
    }
}
