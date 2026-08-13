package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.services.toStoredAnalysisState
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AnalysisStateTest {
    @Test
    fun recursionApproximationPropagatesThroughComposition() {
        val complete = AnalysisState.empty<ValueInstance>()
        val approximated = AnalysisState.empty<ValueInstance>(wasApproximatedDueToRecursion = true)

        assertTrue(complete.seq(approximated).wasApproximatedDueToRecursion)
        assertTrue(approximated.seq(complete).wasApproximatedDueToRecursion)
        assertTrue(complete.branch(approximated).wasApproximatedDueToRecursion)
        assertTrue(approximated.branch(complete).wasApproximatedDueToRecursion)
        assertFalse(complete.seq(complete).wasApproximatedDueToRecursion)
    }

    @Test
    fun recursionApproximationSurvivesStoredStateConversion() {
        val approximated = AnalysisState.empty<ValueInstance>(wasApproximatedDueToRecursion = true)

        assertTrue(approximated.toStoredAnalysisState().wasApproximatedDueToRecursion)
    }
}
