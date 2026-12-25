package io.github.matguitarist.collecium.importing

import io.github.matguitarist.collecium.data.Completeness
import io.github.matguitarist.collecium.data.Conditions
import io.github.matguitarist.collecium.data.CopyStatus
import io.github.matguitarist.collecium.data.ItemKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.time.LocalDate

class GameyeExportTest {
    private val text = File(System.getProperty("shared")!!, "import/gameye.csv").readText()
    private val export = GameyeExport.read(text)!!

    @Test
    fun readsEachRow() {
        assertEquals(6, export.copies.size)
        assertEquals(listOf(8), export.unreadable)
        assertEquals(4, export.count(ItemKind.Game))
        assertEquals(1, export.count(ItemKind.Console))
        assertEquals(1, export.count(ItemKind.Accessory))
        assertEquals(1, export.wanted)
        assertEquals("Yellowed, but \"works\"", export.copies[2].notes)
    }

    @Test
    fun decimalsHaveACommaOrAPoint() {
        assertEquals(mapOf(Completeness.Loose to 5050L, Completeness.Complete to 5464L, Completeness.New to 7013L), export.copies[0].values)
        assertEquals(mapOf(Completeness.Loose to 10522L), export.copies[2].values)
        assertEquals(123456L, export.copies[3].values[Completeness.Complete])
        assertEquals(4999L, export.copies[0].paidCents)
    }

    @Test
    fun whatWasNeverEnteredIsNotKnown() {
        assertEquals(emptyMap<Completeness, Long>(), export.copies[1].values)
        assertNull(export.copies[2].paidCents)
        assertNull(export.copies[0].soldCents)
        assertNull(export.copies[2].country)
        assertEquals(Conditions(box = 5), export.copies[0].conditions)
        assertEquals(Conditions(item = 4), export.copies[2].conditions)
    }

    @Test
    fun datesAreFrenchOrEnglish() {
        assertEquals(
            listOf("2024-07-23", "2025-05-03", "2023-08-09", "2022-02-14", "2021-12-01", "2025-05-03").map(LocalDate::parse),
            export.copies.map { it.addedOn },
        )
        assertEquals(LocalDate.of(2024, 6, 2), GameyeExport.date("2 juin 2024"))
        assertNull(GameyeExport.date("31 févr. 2024"))
    }

    @Test
    fun wordsBecomeCollecium() {
        assertEquals(
            listOf(Completeness.New, Completeness.Digital, Completeness.Loose, Completeness.Complete, Completeness.Complete, Completeness.Digital),
            export.copies.map { it.completeness },
        )
        assertEquals(CopyStatus.Wanted, export.copies[3].status)
        assertEquals("Nintendo Entertainment System", export.copies[2].platform)
        assertEquals("Sony Playstation", export.copies[3].platform)
        assertEquals("Nintendo Game & Watch", GameyeExport.platform("Nintendo Game & Watch"))
        assertEquals("Vectrex", GameyeExport.platform("Vectrex"))
    }

    @Test
    fun aRowKeepsItsKeyAndTwoAlikeAreTwoCopies() {
        assertEquals(export.copies.map { it.key }, GameyeExport.read(text)!!.copies.map { it.key })
        assertNotEquals(export.copies[1].key, export.copies[5].key)
        assertEquals(6, export.copies.map { it.key }.toSet().size)
    }

    @Test
    fun anotherFileIsRefused() {
        assertNull(GameyeExport.read("Name,Price\nTea,4"))
        assertNull(GameyeExport.read(""))
    }
}
