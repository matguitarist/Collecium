package io.github.matguitarist.collecium.backup

import java.math.BigDecimal

/** The collection for a spreadsheet: a line per copy, points in decimals, ISO dates, currencies in their own columns. */
object CsvExport {
    private val header = listOf(
        "Kind", "Title", "Platform", "Country", "Year", "Developer", "Publisher", "Genres", "Author", "Series", "Status", "Completeness",
        "ItemCondition", "BoxCondition", "ManualCondition", "OtherCondition", "PricePaid", "PricePaidCurrency", "PriceSold", "PriceSoldCurrency",
        "Value", "ValueCurrency", "ValueDate", "Added", "Place", "Tags", "Notes", "Barcodes",
    )

    fun text(backup: Backup): String {
        fun alive(table: String) = backup.rows(table).filter { "deletedAt" !in it }
        val items = alive("item").associateBy { it["id"] }
        val values = alive("value").sortedWith(compareBy({ "${it["asOf"]}" }, { "${it["createdAt"]}" })).associateBy { it["itemId"] to it["completeness"] }
        val codes = alive("barcode").groupBy({ it["itemId"] }, { "${it["code"]}" })
        val lines = alive("copy").mapNotNull { copy ->
            val item = items[copy["itemId"]] ?: return@mapNotNull null
            val value = values[copy["itemId"] to copy["completeness"]]
            listOf(
                item["kind"], item["title"], item["platform"], item["country"], item["year"], item["developer"], item["publisher"], item["genres"], item["author"], item["series"],
                copy["status"], copy["completeness"], copy["conditionItem"], copy["conditionBox"], copy["conditionManual"], copy["conditionOther"],
                money(copy["paidCents"]), copy["currency"].takeIf { "paidCents" in copy },
                money(copy["soldCents"]), copy["currency"].takeIf { "soldCents" in copy }, money(value?.get("cents")), value?.get("currency"), value?.get("asOf"),
                copy["addedOn"], copy["place"], copy["tags"], copy["notes"], codes[copy["itemId"]]?.sorted()?.joinToString(" "),
            )
        }.sortedWith(compareBy({ "${it[1]}".lowercase() }, { "${it[2]}" }))
        // Spreadsheets take a file without this first character for one without accents.
        return 0xFEFF.toChar() + (listOf(header) + lines).joinToString("\r\n", postfix = "\r\n") { line -> line.joinToString(",") { field(it) } }
    }

    private fun money(cents: Any?): String? = (cents as? Number)?.let { BigDecimal.valueOf(it.toLong(), 2).toPlainString() }

    private fun field(value: Any?): String {
        val text = value?.toString().orEmpty()
        return if (text.any { it in ",\"\r\n" }) "\"" + text.replace("\"", "\"\"") + "\"" else text
    }
}
