package io.github.matguitarist.collecium.catalog

/** How much of LaunchBox the catalog keeps. The download is the same size either way. */
sealed interface CatalogScope {
    data object Everything : CatalogScope
    data class Only(val platforms: Set<Platform>) : CatalogScope
}
