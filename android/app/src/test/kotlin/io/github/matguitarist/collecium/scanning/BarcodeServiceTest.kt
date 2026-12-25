package io.github.matguitarist.collecium.scanning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class BarcodeServiceTest {
    private val now = 1_800_000_000_000

    @Test
    fun readsWhatTheServiceSays() {
        val found = """{"code":"OK","total":1,"items":[{"ean":"0045496592172","title":" Bayonetta 3 - Nintendo Switch "}]}"""
        assertEquals(BarcodeAnswer.Found("Bayonetta 3 - Nintendo Switch"), BarcodeService.read(200, found, null, now))
        assertEquals(BarcodeAnswer.Unknown, BarcodeService.read(200, """{"code":"OK","total":0,"items":[]}""", null, now))
        assertEquals(BarcodeAnswer.Unknown, BarcodeService.read(404, "", null, now))
        assertEquals(BarcodeAnswer.TooFast, BarcodeService.read(429, """{"code":"TOO_FAST","message":"slow down"}""", null, now))
        assertThrows(IOException::class.java) { BarcodeService.read(502, "<html>", null, now) }
    }

    @Test
    fun theDaysLimitSaysWhenItEnds() {
        val over = """{"code":"EXCEED_LIMIT"}"""
        assertEquals(BarcodeAnswer.LimitReached(now + 5_000_000), BarcodeService.read(429, over, (now + 5_000_000) / 1000, now))
        assertEquals(BarcodeAnswer.LimitReached(now + 3_600_000), BarcodeService.read(429, over, null, now))
    }

    @Test
    fun onlyTheBarcodeIsSent() {
        assertEquals("https://api.upcitemdb.com/prod/trial/lookup?upc=045496592172", BarcodeService.address("045496592172"))
    }

    @Test
    fun lookupsKeepAPace() {
        val pace = LookupPace(most = 2, withinMs = 1_000)
        assertEquals(0L, pace.waitBefore(0)); pace.asked(0)
        assertEquals(0L, pace.waitBefore(100)); pace.asked(100)
        assertEquals(800L, pace.waitBefore(200))
        assertEquals(0L, pace.waitBefore(1_000)); pace.asked(1_000)
        assertEquals(50L, pace.waitBefore(1_050))
        pace.slowDown(2_000)
        assertEquals(1_000L, pace.waitBefore(2_000))
    }
}
