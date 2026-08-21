package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.LoopIteration
import org.jetbrains.kotlin.mhp.models.SyntheticValue
import org.jetbrains.kotlin.mhp.models.Token
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.services.toTruncatedAnalysisState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AnalysisStateTest {
    @Test
    fun repeatKeepsOneRepresentativeStateAndAddsCrossIterationMhp() {
        val loop = Location.Special("loop")
        val slot = IterationSlot.fresh()
        val access = InstanceAccess(
            ValueInstance.Instantiated(SyntheticValue.DefinedCoroutineScope),
            AccessType.UNKNOWN,
        )
        val trace = AccessTraceTemplate(
            location = null,
            trace = TraceTemplate(listOf(TraceStep.Execution.LoopIteration(loop, slot))),
        )
        val singleAccess = AnalysisState.acs(setOf(TemplateTrackedAccess(access, trace)))
        val body = singleAccess
            .launch(CoroutineScope.Unknown)
            .seq(singleAccess)

        val repeated = body.repeat(loop, slot)

        assertEquals(3, repeated.mhp.size)
        assertEquals(4, repeated.seq(singleAccess).mhp.size)

        val irrelevant = access.prependToken(Token.Iteration(loop, LoopIteration.IRRELEVANT))
        val one = access.prependToken(Token.Iteration(loop, LoopIteration.ONE))
        val another = access.prependToken(Token.Iteration(loop, LoopIteration.ANOTHER))
        val irrelevantLaunched = irrelevant.replaceCurrentScope(CoroutineScope.Unknown)
        val oneLaunched = one.replaceCurrentScope(CoroutineScope.Unknown)
        val anotherLaunched = another.replaceCurrentScope(CoroutineScope.Unknown)
        assertEquals(
            setOf(
                irrelevant to irrelevantLaunched,
                one to anotherLaunched,
                oneLaunched to anotherLaunched,
            ),
            repeated.mhp
                .asSequence()
                .map { it.pair.left to it.pair.right }
                .toSet(),
        )
        assertEquals(
            setOf(
                LoopIteration.IRRELEVANT to LoopIteration.IRRELEVANT,
                LoopIteration.ONE to LoopIteration.ANOTHER,
            ),
            repeated.mhp
                .asSequence()
                .flatMap { it.alternatives }
                .map { (left, right) ->
                    left.loopIteration() to right.loopIteration()
                }.toSet(),
        )
    }

    @Test
    fun consumerStreamsFactoredProvenanceWithoutMaterializingSet() {
        val access = InstanceAccess(
            ValueInstance.fromSymbol(SyntheticValue.DefinedCoroutineScope),
            AccessType.UNKNOWN,
        )
        val firstTrace = AccessTraceTemplate(
            location = null,
            trace = TraceTemplate(listOf(TraceStep.Execution.LambdaExpansion(TraceTemplate(), null))),
        )
        val secondTrace = AccessTraceTemplate(
            location = null,
            trace = TraceTemplate(
                listOf(TraceStep.Execution.ConservativelyExecutedClosure(TraceTemplate(), null)),
            ),
        )
        val nextTrace = AccessTraceTemplate(location = null, trace = TraceTemplate())
        val launched = AnalysisState
            .acs(
                linkedSetOf(
                    TemplateTrackedAccess(access, firstTrace),
                    TemplateTrackedAccess(access, secondTrace),
                ),
            ).launch(CoroutineScope.Unknown)
        val next = AnalysisState.acs(setOf(TemplateTrackedAccess(access, nextTrace)))
        val launchedAccess = access.replaceCurrentScope(CoroutineScope.Unknown)
        val materializedFirstTrace = AccessTrace(firstTrace.location, firstTrace.trace.materialize(emptyMap()))
        val materializedSecondTrace = AccessTrace(secondTrace.location, secondTrace.trace.materialize(emptyMap()))
        val materializedNextTrace = AccessTrace(nextTrace.location, nextTrace.trace.materialize(emptyMap()))

        val actual = launched
            .seq(next)
            .mhp
            .asSequence()
            .flatMap { fact ->
                fact.alternatives.map { (leftTrace, rightTrace) ->
                    TrackedAccess(fact.pair.left, leftTrace) to TrackedAccess(fact.pair.right, rightTrace)
                }
            }.toList()

        assertEquals(
            listOf(
                TrackedAccess(access, materializedNextTrace) to TrackedAccess(launchedAccess, materializedFirstTrace),
                TrackedAccess(access, materializedNextTrace) to TrackedAccess(launchedAccess, materializedSecondTrace),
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

    private fun AccessTrace.loopIteration(): LoopIteration =
        (trace.steps.single().execution as TraceStep.Execution.LoopIteration).iteration
}
