package io.github.matguitarist.collecium.scanning

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** What UPCitemdb says of a barcode. */
sealed interface BarcodeAnswer {
    data class Found(val name: String) : BarcodeAnswer
    data object Unknown : BarcodeAnswer
    data object TooFast : BarcodeAnswer

    /** The day's lookups are used up, until this time in milliseconds. */
    data class LimitReached(val until: Long) : BarcodeAnswer
}

/** UPCitemdb: free, no account, 100 lookups a day, a few a minute. Only the barcode is sent. */
object BarcodeService {
    private const val HOUR = 3_600_000L

    /** Throws [IOException] when it can't be reached or is out of order: ask again later. */
    fun find(barcode: String): BarcodeAnswer {
        val connection = URL(address(barcode)).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "Android")
            val status = connection.responseCode
            val body = (if (status < 400) connection.inputStream else connection.errorStream)?.use { it.readBytes().decodeToString() }
            return read(status, body.orEmpty(), connection.getHeaderField("X-RateLimit-Reset")?.toLongOrNull(), System.currentTimeMillis())
        } finally {
            connection.disconnect()
        }
    }

    internal fun address(barcode: String) = "https://api.upcitemdb.com/prod/trial/lookup?upc=$barcode"

    internal fun read(status: Int, body: String, resetSeconds: Long?, now: Long): BarcodeAnswer {
        val json = try {
            Json.parseToJsonElement(body) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        }
        if (status == 429) {
            if (json?.get("code")?.jsonPrimitive?.contentOrNull == "TOO_FAST") return BarcodeAnswer.TooFast
            return BarcodeAnswer.LimitReached((resetSeconds?.times(1000))?.takeIf { it > now && it < now + 48 * HOUR } ?: (now + HOUR))
        }
        // 400 and 404: a code it can't use, or doesn't have.
        if (status == 400 || status == 404) return BarcodeAnswer.Unknown
        if (status != 200 || json == null) throw IOException("The barcode service answered $status")
        val item = (json["items"] as? JsonArray)?.firstOrNull() as? JsonObject
        val name = item?.get("title")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        return if (name.isEmpty()) BarcodeAnswer.Unknown else BarcodeAnswer.Found(name)
    }
}

/** How long to wait before the next lookup, so the service never says "too fast": a few at once, then steadily. */
class LookupPace(private val most: Int = 5, private val withinMs: Long = 62_000) {
    private val times = ArrayDeque<Long>()

    fun waitBefore(now: Long): Long {
        while (times.isNotEmpty() && now - times.first() >= withinMs) times.removeFirst()
        return if (times.size < most) 0 else times.first() + withinMs - now
    }

    fun asked(now: Long) {
        times.addLast(now)
    }

    /** It said so all the same: a whole pause. */
    fun slowDown(now: Long) {
        times.clear()
        repeat(most) { times.addLast(now) }
    }
}
