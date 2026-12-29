package io.github.matguitarist.collecium.books

import android.content.Context
import io.github.matguitarist.androidlib.store.SecretStore

/** Optional API keys for book lookups, kept encrypted in the Android Keystore. */
object BookKeys {
    private const val FILE = "books"
    private const val GOOGLE = "googleBooksKey"

    fun googleBooksKey(context: Context): String? =
        SecretStore(context, FILE).string(GOOGLE)?.trim()?.takeIf { it.isNotEmpty() }

    fun setGoogleBooksKey(context: Context, value: String?) {
        SecretStore(context, FILE).set(GOOGLE, value?.trim())
    }
}
