package io.github.matguitarist.collecium.catalog

enum class CatalogFailure { Network, Space, Unreadable }

/** What the catalog is doing now. The one already on the phone keeps working through all of it. */
sealed interface CatalogState {
    data object Idle : CatalogState

    /** For a network it may use. */
    data object Waiting : CatalogState
    data class Downloading(val received: Long, val total: Long) : CatalogState
    data class Reading(val fraction: Float) : CatalogState
    data class Failed(val reason: CatalogFailure) : CatalogState

    val isBusy: Boolean get() = this is Waiting || this is Downloading || this is Reading
}
