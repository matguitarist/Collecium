package io.github.matguitarist.collecium.data

import android.content.res.Resources
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

/** The phone's own region: the language chosen for Collecium alone may not have one. */
object Region {
    private val phone: Locale get() = Resources.getSystem().configuration.locales[0]

    /** In English, as the catalog and exports write it: "Canada". */
    val country: String? get() = phone.getDisplayCountry(Locale.ENGLISH).ifEmpty { null }

    /** The one chosen in the settings. Null follows the phone. */
    @Volatile var chosenCurrency: String? = null

    /** What a new price is in. */
    val currency: String
        get() = chosenCurrency ?: try {
            Currency.getInstance(phone)?.currencyCode ?: "USD"
        } catch (_: IllegalArgumentException) {
            "USD"
        }

    /** [language] as it's written here: "105,22 $" in Québec, not "105,22 $ CA". */
    private fun here(language: Locale): Locale =
        if (language.country.isEmpty() && phone.country.isNotEmpty()) Locale.Builder().setLocale(language).setRegion(phone.country).build() else language

    fun format(money: Money, language: Locale): String =
        NumberFormat.getCurrencyInstance(here(language)).apply { currency = Currency.getInstance(money.currency) }.format(BigDecimal.valueOf(money.cents, 2))

    fun format(moment: Instant, language: Locale): String {
        val local = moment.atZone(ZoneId.systemDefault())
        val time = local.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(here(language)))
        // "19 h 17" stays on one line.
        return local.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(here(language)))
            .replace(time, time.replace(' ', Typography.nbsp))
    }

    fun format(day: LocalDate, language: Locale): String = day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(here(language)))
}
