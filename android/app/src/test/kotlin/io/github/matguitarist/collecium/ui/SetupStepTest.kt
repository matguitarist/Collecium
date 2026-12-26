package io.github.matguitarist.collecium.ui

import io.github.matguitarist.collecium.data.CollectionType
import org.junit.Assert.assertEquals
import org.junit.Test

class SetupStepTest {
    @Test
    fun eachTypeBringsItsOwnSteps() {
        assertEquals(listOf(SetupStep.Kinds, SetupStep.GameCatalog, SetupStep.Import), SetupStep.of(setOf(CollectionType.Games)))
        assertEquals(listOf(SetupStep.Kinds), SetupStep.of(setOf(CollectionType.Books)))
        assertEquals(listOf(SetupStep.Kinds), SetupStep.of(setOf(CollectionType.Movies)))
        assertEquals(listOf(SetupStep.Kinds), SetupStep.of(emptySet()))
    }

    /** Whatever is chosen with it, a type keeps its steps, in their order, each once. */
    @Test
    fun aTypeDoesNotChangeTheStepsOfTheOthers() {
        val ready = CollectionType.entries.filter { it.isReady }
        for (one in ready) for (other in ready) {
            val both = SetupStep.of(setOf(one, other))
            assertEquals("$one and $other", (SetupStep.of(setOf(one)) + SetupStep.of(setOf(other))).distinct().sorted(), both)
        }
    }
}
