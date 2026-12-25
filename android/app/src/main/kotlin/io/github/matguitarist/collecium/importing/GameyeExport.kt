package io.github.matguitarist.collecium.importing

import io.github.matguitarist.collecium.catalog.Platform
import io.github.matguitarist.collecium.catalog.TitleKey
import io.github.matguitarist.collecium.data.Completeness
import io.github.matguitarist.collecium.data.Conditions
import io.github.matguitarist.collecium.data.CopyStatus
import io.github.matguitarist.collecium.data.ItemKind
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** A copy as an export tells it. Money is in cents; null is not known. */
data class ImportedCopy(
    val kind: ItemKind,
    val title: String,
    /** LaunchBox's name when Collecium knows the platform, else the export's own. */
    val platform: String?,
    val country: String?,
    val publisher: String?,
    val developer: String?,
    val genres: String?,
    val addedOn: LocalDate?,
    val status: CopyStatus,
    val completeness: Completeness?,
    val conditions: Conditions,
    val paidCents: Long?,
    val soldCents: Long?,
    val values: Map<Completeness, Long>,
    val notes: String?,
    val tags: String?,
    /** The same row in a later export has the same key, so it's never added twice. */
    val key: String,
)

/** [unreadable] are the line numbers left out, never dropped in silence. */
data class GameyeExport(val copies: List<ImportedCopy>, val unreadable: List<Int>) {
    fun count(kind: ItemKind) = copies.count { it.kind == kind }
    val wanted: Int get() = copies.count { it.status == CopyStatus.Wanted }

    companion object {
        /** Null when [text] isn't a GAMEYE export. */
        fun read(text: String): GameyeExport? {
            val rows = Csv.rows(text)
            val columns = rows.firstOrNull().orEmpty().map { it.trim() }
            if (!columns.containsAll(listOf("Platform", "Category", "UserRecordType", "Title", "Ownership"))) return null
            val copies = mutableListOf<ImportedCopy>()
            val unreadable = mutableListOf<Int>()
            val seen = HashMap<String, Int>()
            rows.drop(1).forEachIndexed { index, row ->
                val copy = copy(columns.zip(row).toMap().mapValues { it.value.trim() })
                if (copy == null) {
                    unreadable += index + 2
                } else {
                    // Two copies alike in every way are the first and the second.
                    val nth = (seen[copy.key] ?: 0) + 1
                    seen[copy.key] = nth
                    copies += copy.copy(key = "${copy.key}|$nth")
                }
            }
            return GameyeExport(copies, unreadable)
        }

        private fun copy(fields: Map<String, String>): ImportedCopy? {
            fun text(name: String) = fields[name]?.takeUnless { it.isEmpty() || it == "?" || it == "Missing Field" }
            val title = text("Title") ?: return null
            val kind = when (text("Category")) {
                "Games" -> ItemKind.Game
                "Systems" -> ItemKind.Console
                null -> return null
                else -> ItemKind.Accessory
            }
            return ImportedCopy(
                kind = kind, title = title, platform = text("Platform")?.let(::platform), country = text("Country"),
                publisher = text("Publisher"), developer = text("Developer"), genres = text("Genre"),
                addedOn = text("CreatedAt")?.let(::date),
                status = if (text("UserRecordType") == "Wishlist") CopyStatus.Wanted else CopyStatus.Owned,
                completeness = text("Ownership")?.let(::completeness),
                conditions = Conditions(
                    item = condition(text("ItemCondition")), box = condition(text("BoxCondition")),
                    manual = condition(text("ManualCondition")), other = condition(text("OtherCondition")),
                ),
                paidCents = cents(text("PricePaid")), soldCents = cents(text("PriceSold")),
                values = listOf(
                    Completeness.Loose to "PriceLoose", Completeness.Complete to "PriceCIB", Completeness.New to "PriceNew",
                ).mapNotNull { (completeness, column) -> cents(text(column))?.let { completeness to it } }.toMap(),
                notes = text("Notes"), tags = text("Tags"),
                key = listOf("Platform", "Category", "Title", "Country", "ReleaseType", "CreatedAt")
                    .joinToString("|", prefix = "gameye|") { fields[it].orEmpty() },
            )
        }

        private val platforms = Platform.entries.associate { TitleKey.of(it.catalogName) to it.catalogName } +
            Platform.entries.associate { TitleKey.of(it.label) to it.catalogName } + mapOf(
                "nesandfamicom" to Platform.Nes.catalogName,
                "snesandsuperfamicom" to Platform.SuperNes.catalogName,
                "segagenesisandmegadrive" to Platform.Genesis.catalogName,
            )

        internal fun platform(name: String): String = platforms[TitleKey.of(name)] ?: name

        internal fun completeness(word: String): Completeness? = when (plain(word)) {
            "new" -> Completeness.New
            "cib", "cib+" -> Completeness.Complete
            "loose" -> Completeness.Loose
            "digital", "dematerialise", "numerique" -> Completeness.Digital
            else -> null
        }

        /** A comma or a point for the decimals, both in one file. Zero and less mean nothing was entered. */
        internal fun cents(text: String?): Long? {
            if (text == null) return null
            val last = maxOf(text.lastIndexOf(','), text.lastIndexOf('.'))
            val number = if (last < 0) text else text.take(last).replace(",", "").replace(".", "") + "." + text.drop(last + 1)
            return number.toBigDecimalOrNull()?.setScale(2, RoundingMode.HALF_UP)?.multiply(BigDecimal(100))?.toLong()?.takeIf { it > 0 }
        }

        /** GAMEYE's 0 to 1, as 1 to 5. */
        internal fun condition(text: String?): Int? =
            text?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it in 0.0..1.0 }?.let { (it * 5).roundToInt().coerceIn(1, 5) }

        /** "23 juill. 2024", "Jul 23, 2024". */
        internal fun date(text: String): LocalDate? {
            val words = plain(text).split(' ', ',', '.').filter { it.isNotEmpty() }
            val month = words.firstNotNullOfOrNull { word ->
                months.indexOfFirst { names -> names.any { word.startsWith(it) } }.takeIf { it >= 0 }
            }
            val numbers = words.mapNotNull { it.toIntOrNull() }
            val year = numbers.firstOrNull { it > 1900 }
            val day = numbers.firstOrNull { it in 1..31 }
            if (month == null || year == null || day == null) return null
            return try { LocalDate.of(year, month + 1, day) } catch (_: DateTimeException) { null }
        }

        private val months = listOf(
            listOf("jan"), listOf("fev", "feb"), listOf("mar"), listOf("avr", "apr"), listOf("mai", "may"), listOf("juin", "jun"),
            listOf("juil", "jul"), listOf("aou", "aug"), listOf("sep"), listOf("oct"), listOf("nov"), listOf("dec"),
        )

        private fun plain(text: String) =
            Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFKD).replace(Regex("\\p{M}+"), "").trim()
    }
}
