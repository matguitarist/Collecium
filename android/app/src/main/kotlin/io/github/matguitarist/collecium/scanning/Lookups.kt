package io.github.matguitarist.collecium.scanning

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Every lookup goes through here, one at a time: the service counts them for the whole phone. */
object Lookups {
    private const val UNTIL = "lookupsPausedUntil"
    private val pace = LookupPace()
    private val oneAtATime = Mutex()

    private fun settings(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** When lookups go on after the day's limit, in milliseconds. Null when they aren't stopped. */
    fun pausedUntil(context: Context): Long? = settings(context).getLong(UNTIL, 0).takeIf { it > System.currentTimeMillis() }

    /** Found, Unknown or LimitReached, after the wait the service asks for. Throws [java.io.IOException] when it can't be reached. */
    suspend fun find(context: Context, code: String): BarcodeAnswer = oneAtATime.withLock {
        var answer: BarcodeAnswer
        do answer = pausedUntil(context)?.let { BarcodeAnswer.LimitReached(it) } ?: ask(context, code)
        while (answer == BarcodeAnswer.TooFast)
        answer
    }

    private suspend fun ask(context: Context, code: String): BarcodeAnswer {
        delay(pace.waitBefore(System.currentTimeMillis()))
        pace.asked(System.currentTimeMillis())
        val answer = withContext(Dispatchers.IO) { BarcodeService.find(code) }
        if (answer == BarcodeAnswer.TooFast) pace.slowDown(System.currentTimeMillis())
        if (answer is BarcodeAnswer.LimitReached) settings(context).edit { putLong(UNTIL, answer.until) }
        return answer
    }
}
