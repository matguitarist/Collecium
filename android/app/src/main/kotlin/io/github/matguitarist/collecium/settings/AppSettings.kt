package io.github.matguitarist.collecium.settings

import android.app.UiModeManager
import android.content.Context
import androidx.core.content.edit
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.backup.Backups
import io.github.matguitarist.collecium.data.Region
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Light or dark. [id] is what's remembered. */
enum class ThemeChoice(val id: String, val label: Int, val mode: Int) {
    System("system", R.string.theme_system, UiModeManager.MODE_NIGHT_AUTO),
    Light("light", R.string.theme_light, UiModeManager.MODE_NIGHT_NO),
    Dark("dark", R.string.theme_dark, UiModeManager.MODE_NIGHT_YES),
}

/**
 * The color of buttons and links. Orange is Collecium's own; the others are Slipway's, on every system.
 * [wash] is behind what's chosen. The price sticker stays orange.
 */
enum class Accent(val id: String, val label: Int, val light: Long, val dark: Long, val wash: Long, val washDark: Long) {
    Orange("orange", R.string.accent_orange, 0xFFB83A00, 0xFFFFB59A, 0xFFFFDBCD, 0xFF6B2A0C),
    Blue("blue", R.string.accent_blue, 0xFF1F6FB2, 0xFF6CB2EE, 0xFFDCEBF8, 0xFF23405A),
    Teal("teal", R.string.accent_teal, 0xFF0F7A74, 0xFF58C4BB, 0xFFD6EFEC, 0xFF1F4744),
    Green("green", R.string.accent_green, 0xFF3B7D3E, 0xFF86C98A, 0xFFE0F0E0, 0xFF2B4A2D),
    Plum("plum", R.string.accent_plum, 0xFF7B4FA6, 0xFFB99BE0, 0xFFECE3F6, 0xFF43345C),
    Rose("rose", R.string.accent_rose, 0xFFB83E66, 0xFFEE8DAB, 0xFFF9E0E8, 0xFF5B2C3D),
    Graphite("graphite", R.string.accent_graphite, 0xFF55585E, 0xFFB4B8BF, 0xFFE7E8EA, 0xFF45474C),

    /** Android's own colors, from the wallpaper: its values here are never used. */
    Wallpaper("wallpaper", R.string.accent_wallpaper, 0, 0, 0, 0),
}

/** What the person chose for this phone. It's not in the backups: another phone has its own. */
class AppSettings(context: Context, store: String) {
    private val kept = context.getSharedPreferences(Backups.settingsName(store), Context.MODE_PRIVATE)
    private val night = context.getSystemService(UiModeManager::class.java)

    private val themeNow = MutableStateFlow(kept.getString(THEME, null).let { id -> ThemeChoice.entries.firstOrNull { it.id == id } ?: ThemeChoice.System })
    val theme: StateFlow<ThemeChoice> = themeNow.asStateFlow()
    private val accentNow = MutableStateFlow(kept.getString(ACCENT, null).let { id -> Accent.entries.firstOrNull { it.id == id } ?: Accent.Orange })
    val accent: StateFlow<Accent> = accentNow.asStateFlow()

    /** Null follows the phone. */
    private val currencyNow = MutableStateFlow(kept.getString(CURRENCY, null))
    val currency: StateFlow<String?> = currencyNow.asStateFlow()

    init {
        Region.chosenCurrency = currencyNow.value
    }

    /** Android keeps it for the app, and starts the page again when it changes. */
    fun choose(theme: ThemeChoice) {
        themeNow.value = theme
        kept.edit { putString(THEME, theme.id) }
        night.setApplicationNightMode(theme.mode)
    }

    fun choose(accent: Accent) {
        accentNow.value = accent
        kept.edit { putString(ACCENT, accent.id) }
    }

    fun chooseCurrency(code: String?) {
        currencyNow.value = code
        Region.chosenCurrency = code
        kept.edit { putString(CURRENCY, code) }
    }

    private companion object {
        const val THEME = "theme"
        const val ACCENT = "accent"
        const val CURRENCY = "currency"
    }
}
