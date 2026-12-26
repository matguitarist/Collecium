package io.github.matguitarist.collecium.backup

import io.github.matguitarist.collecium.data.Library
import io.github.matguitarist.collecium.data.Photos
import io.github.matguitarist.collecium.importing.Csv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

class BackupTest {
    private val base = mapOf("createdAt" to "2026-12-25T10:00:00Z", "updatedAt" to "2026-12-25T10:00:00Z")
    private val backup = Backup(
        Instant.parse("2026-12-25T23:55:00Z"), 2, mapOf(
            "item" to listOf(
                base + mapOf("id" to "i1", "kind" to "game", "title" to "The Lantern \"Keeper\", été", "platform" to "Nintendo Switch", "year" to 2024L, "catalogId" to 12L),
                base + mapOf("id" to "i2", "kind" to "console", "title" to "Gray Box"),
            ),
            "copy" to listOf(
                base + mapOf("id" to "c1", "itemId" to "i1", "status" to "owned", "completeness" to "new", "conditionBox" to 5L, "paidCents" to 4999L, "currency" to "CAD", "addedOn" to "2024-07-23", "notes" to "two\nlines"),
                base + mapOf("id" to "c2", "itemId" to "i2", "status" to "wanted", "currency" to "CAD"),
                base + mapOf("id" to "c3", "itemId" to "i2", "status" to "owned", "deletedAt" to "2026-12-25T11:00:00Z"),
            ),
            "value" to listOf(
                base + mapOf("id" to "v2", "itemId" to "i1", "completeness" to "new", "cents" to 7500L, "currency" to "CAD", "source" to "typed", "asOf" to "2026-12-26"),
                base + mapOf("id" to "v1", "itemId" to "i1", "completeness" to "new", "cents" to 7013L, "currency" to "CAD", "source" to "import", "asOf" to "2026-12-25"),
            ),
            "barcode" to listOf(base + mapOf("id" to "b1", "code" to "045496592172", "itemId" to "i1", "isRefused" to 0L)),
        )
    )

    @Test
    fun whatIsWrittenReadsBackTheSame() {
        assertEquals(Backup.Reading.Read(backup), Backup.read(backup.text(), version = 2))
        assertEquals(2, backup.copies)
    }

    @Test
    fun photosAreInIt() {
        val name = "photo-0f8fad5b-d9cb-469f-a165-70867728950e.webp"
        val with = backup.copy(photos = mapOf(name to "UklGRg=="))
        assertEquals(Backup.Reading.Read(with), Backup.read(with.text(), version = 2))
        // One made before there were photos.
        assertEquals(Backup.Reading.Read(backup), Backup.read(backup.text().replace(",\"photos\":{}", ""), version = 2))
        assertEquals(Backup.Reading.NotABackup, Backup.read(backup.text().replace("\"photos\":{}", "\"photos\":[1]"), version = 2))
    }

    /** A backup is a file from anywhere: its names can't reach another folder. */
    @Test
    fun onlyAPhotosNameIsOne() {
        assertTrue(Photos.isPhoto("photo-0f8fad5b-d9cb-469f-a165-70867728950e.webp"))
        for (bad in listOf("../databases/library.db", "photo-../../library.db.webp", "photo-0f8fad5b-d9cb-469f-a165-70867728950e.webp/..", "cover.png")) {
            assertEquals(bad, false, Photos.isPhoto(bad))
        }
    }

    /** The Mac restores this same file. */
    @Test
    fun theSharedBackupIsWhatAndroidWrites() {
        val text = File(System.getProperty("shared")!!, "library/backup.json").readText()
        val shared = (Backup.read(text, version = 3) as Backup.Reading.Read).backup
        assertEquals(6, shared.copies)
        assertEquals(text, shared.text())
    }

    /** The one the Mac saves, for the phone to restore: a deleted book is in it, and doesn't count. */
    @Test
    fun aBackupFromTheMacIsRead() {
        val mac = (Backup.read(File(System.getProperty("shared")!!, "library/backup-mac.json").readText(), Library.VERSION) as Backup.Reading.Read).backup
        assertEquals(2, mac.copies)
        assertEquals(setOf("Le Port de papier", "Tin Whistle", "Été de papier"), mac.rows("item").map { it["title"] }.toSet())
    }

    @Test
    fun aBackupFromALaterVersionIsRefused() =
        assertEquals(Backup.Reading.TooNew, Backup.read(backup.copy(version = 3).text(), version = 2))

    @Test
    fun anythingElseIsNotABackup() {
        val text = backup.text()
        for (bad in listOf("", "{}", "[]", "Platform,Title", text.dropLast(20), text.replace("collecium", "other"), text.replace("\"id\":\"i1\",", ""))) {
            assertEquals(bad.take(30), Backup.Reading.NotABackup, Backup.read(bad, version = 2))
        }
    }

    @Test
    fun theSpreadsheetHasALinePerCopy() {
        val text = CsvExport.text(backup)
        assertEquals(0xFEFF, text.first().code)
        val lines = Csv.rows(text)
        assertEquals(3, lines.size)
        val lantern = lines[0].zip(lines[2]).toMap()
        assertEquals("The Lantern \"Keeper\", été", lantern["Title"])
        assertEquals("49.99 CAD", lantern["PricePaid"] + " " + lantern["PricePaidCurrency"])
        assertEquals("75.00 CAD 2026-12-26", listOf("Value", "ValueCurrency", "ValueDate").joinToString(" ") { lantern.getValue(it) })
        assertEquals("045496592172", lantern["Barcodes"])
        assertEquals("two\nlines", lantern["Notes"])
        assertEquals("", lantern["PriceSold"] + lantern["PriceSoldCurrency"])
        val sold = backup.copy(tables = backup.tables + ("copy" to backup.rows("copy").map { if (it["id"] == "c1") it + mapOf("status" to "sold", "soldCents" to 3000L) else it }))
        val line = Csv.rows(CsvExport.text(sold)).let { (names, _, last) -> names.zip(last).toMap() }
        assertEquals("sold 30.00 CAD", listOf("Status", "PriceSold", "PriceSoldCurrency").joinToString(" ") { line.getValue(it) })
        // No price, no currency.
        assertTrue(lines[0].zip(lines[1]).toMap().let { it["Title"] == "Gray Box" && it["PricePaidCurrency"] == "" })
    }
}
