package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.SyntheticValue
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.services.toTruncatedAnalysisState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AnalysisStateTest {
    @Test
    fun consumerStreamsFactoredProvenanceWithoutMaterializingSet() {
        val access = InstanceAccess(
            ValueInstance.fromSymbol(SyntheticValue.DefinedCoroutineScope),
            AccessType.UNKNOWN,
        )
        val firstTrace = AccessTrace(
            location = null,
            path = listOf(TraceStep.Execution.LambdaExpansion(emptyList(), null)),
        )
        val secondTrace = AccessTrace(
            location = null,
            path = listOf(TraceStep.Execution.ConservativelyExecutedClosure(emptyList(), null)),
        )
        val nextTrace = AccessTrace(location = null, path = emptyList())
        val launched = AnalysisState
            .acs(
                linkedSetOf(
                    TrackedAccess(access, firstTrace),
                    TrackedAccess(access, secondTrace),
                ),
            ).launch(CoroutineScope.Unknown)
        val next = AnalysisState.acs(setOf(TrackedAccess(access, nextTrace)))
        val launchedAccess = access.replaceCurrentScope(CoroutineScope.Unknown)

        val actual = launched
            .seq(next)
            .mhp
            .asSequence()
            .flatMap { fact ->
                fact.alternatives.map { (leftTrace, rightTrace) ->
                    TrackedAccess(fact.left, leftTrace) to TrackedAccess(fact.right, rightTrace)
                }
            }.toList()

        assertEquals(
            listOf(
                TrackedAccess(access, nextTrace) to TrackedAccess(launchedAccess, firstTrace),
                TrackedAccess(access, nextTrace) to TrackedAccess(launchedAccess, secondTrace),
            ),
            actual,
        )
    }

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
    fun recursionApproximationSurvivesTruncatedStateConversion() {
        val approximated = AnalysisState.empty<ValueInstance>(wasApproximatedDueToRecursion = true)

        assertTrue(approximated.toTruncatedAnalysisState().wasApproximatedDueToRecursion)
    }
}
