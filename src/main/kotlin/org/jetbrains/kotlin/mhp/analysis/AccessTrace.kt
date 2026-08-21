package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.CallSiteId
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.LoopIteration
import org.jetbrains.kotlin.mhp.models.ParameterSymbol

data class AccessTraceF<out Iter>(
    val location: Location.Source?,
    val trace: TraceF<Iter>,
) {
    fun reportingLocation(): Location.Source =
        trace.steps.firstNotNullOfOrNull { it.binding?.location }
            ?: location
            ?: trace.steps.firstNotNullOfOrNull { it.execution.location }
            ?: error("Access has no reportable source")
}

internal typealias AccessTraceTemplate = AccessTraceF<IterationSlot>

typealias AccessTrace = AccessTraceF<LoopIteration>

data class TraceF<out Iter>(
    val steps: List<TraceStep<Iter>> = emptyList(),
)

typealias TraceTemplate = TraceF<IterationSlot>

typealias Trace = TraceF<LoopIteration>

class IterationSlot private constructor() {
    companion object {
        fun fresh(): IterationSlot = IterationSlot()
    }
}

internal data class TraceMaterialization(
    private val iterations: Map<IterationSlot, LoopIteration> = emptyMap(),
    private val prefix: TraceTemplate = TraceF(),
) {
    fun prepend(previous: TraceTemplate): TraceMaterialization = copy(prefix = TraceF(prefix.steps + previous.steps))

    fun iteration(
        slot: IterationSlot,
        iteration: LoopIteration,
    ): TraceMaterialization = copy(iterations = iterations + (slot to iteration))

    fun materialize(trace: AccessTraceTemplate): AccessTrace =
        AccessTrace(
            location = trace.location,
            trace = TraceF(prefix.steps + trace.trace.steps).materialize(iterations),
        )
}

sealed interface TraceStep<out Iter> {
    val execution: Execution<Iter>
    val binding: BindingStep?

    data class Binding<Iter>(
        override val execution: Execution<Iter>,
        override val binding: BindingStep,
    ) : TraceStep<Iter>

    sealed interface Execution<out Iter> : TraceStep<Iter> {
        override val execution: Execution<Iter> get() = this
        override val binding: BindingStep? get() = null
        val location: Location.Source?

        data class FunctionCall(
            val callSite: CallSiteId,
        ) : Execution<Nothing> {
            override val location: Location.Source get() = callSite.location
        }

        data class LoopIteration<Iter>(
            val loop: Location,
            val iteration: Iter,
        ) : Execution<Iter> {
            override val location: Location.Source? get() = loop as? Location.Source
        }

        data class LambdaExpansion<Iter>(
            val closureTrace: TraceF<Iter>,
            override val location: Location.Source?,
        ) : Execution<Iter>

        data class ConservativelyExecutedClosure<Iter>(
            val closureTrace: TraceF<Iter>,
            override val location: Location.Source?,
        ) : Execution<Iter>
    }
}

sealed interface BindingStep {
    val parameter: ParameterSymbol
    val location: Location.Source?

    data class FunctionArgument(
        override val parameter: ParameterSymbol,
        override val location: Location.Source?,
    ) : BindingStep

    data class LambdaArgument(
        override val parameter: ParameterSymbol,
        override val location: Location.Source?,
    ) : BindingStep
}

internal fun TraceTemplate.materialize(iterations: Map<IterationSlot, LoopIteration>): Trace =
    TraceF(steps.map { it.materialize(iterations) })

private fun TraceStep<IterationSlot>.materialize(
    iterations: Map<IterationSlot, LoopIteration>,
): TraceStep<LoopIteration> =
    when (this) {
        is TraceStep.Binding -> TraceStep.Binding(execution.materialize(iterations), binding)
        is TraceStep.Execution -> materialize(iterations)
    }

private fun TraceStep.Execution<IterationSlot>.materialize(
    iterations: Map<IterationSlot, LoopIteration>,
): TraceStep.Execution<LoopIteration> =
    when (this) {
        is TraceStep.Execution.FunctionCall -> this
        is TraceStep.Execution.LoopIteration ->
            TraceStep.Execution.LoopIteration(
                loop = loop,
                iteration = iterations[iteration] ?: error("Loop iteration was not materialized"),
            )

        is TraceStep.Execution.LambdaExpansion ->
            TraceStep.Execution.LambdaExpansion(
                closureTrace = closureTrace.materialize(iterations),
                location = location,
            )

        is TraceStep.Execution.ConservativelyExecutedClosure ->
            TraceStep.Execution.ConservativelyExecutedClosure(
                closureTrace = closureTrace.materialize(iterations),
                location = location,
            )
    }
