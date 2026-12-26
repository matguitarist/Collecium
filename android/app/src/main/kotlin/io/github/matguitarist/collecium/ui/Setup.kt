package io.github.matguitarist.collecium.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.matguitarist.collecium.catalog.CatalogModel
import io.github.matguitarist.collecium.data.CollectionType
import io.github.matguitarist.collecium.data.LibraryModel

internal enum class SetupStep {
    Kinds, GameCatalog, Import;

    companion object {
        /** A type brings its own steps between what it is and what to import. */
        fun of(types: Set<CollectionType>) = buildList {
            add(Kinds)
            // The catalog and the imports there are today are for games. Books are looked up one by one.
            if (CollectionType.Games in types) { add(GameCatalog); add(Import) }
        }
    }
}

/** The first launch: what you collect, the catalog for it, and what you already have. Every step can be passed. */
@Composable
fun Setup(catalog: CatalogModel, library: LibraryModel, startsAt: Int = 0, onDone: () -> Unit) {
    var types by rememberSaveable { mutableStateOf(setOf(CollectionType.Games)) }
    fun finish() {
        library.start(types)
        onDone()
    }
    var index by rememberSaveable { mutableIntStateOf(startsAt) }
    val steps = SetupStep.of(types)
    val step = index + 1 to steps.size
    BackHandler(index > 0) { index-- }
    when (steps[index]) {
        SetupStep.Kinds -> KindsStep(step, types, { types = if (it in types) types - it else types + it }) { if (steps.size == 1) finish() else index++ }
        SetupStep.GameCatalog -> CatalogScreen(catalog, step, onBack = { index-- }, onNext = { index++ })
        SetupStep.Import -> ImportScreen(library, step, onBack = { index-- }, onDone = ::finish)
    }
}
