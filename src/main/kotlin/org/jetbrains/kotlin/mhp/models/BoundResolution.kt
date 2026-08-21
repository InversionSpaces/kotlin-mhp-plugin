package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.mhp.analysis.BindingStep
import org.jetbrains.kotlin.mhp.analysis.IterationSlot
import org.jetbrains.kotlin.mhp.analysis.TraceF
import org.jetbrains.kotlin.mhp.analysis.TraceStep
import org.jetbrains.kotlin.mhp.analysis.TraceTemplate

data class BoundResolution<out Resolved : Resolution>(
    val resolution: Resolved,
    val trace: TraceTemplate = TraceTemplate(),
) {
    fun through(
        execution: TraceStep.Execution<IterationSlot>,
        binding: BindingStep,
    ): BoundResolution<Resolved> = copy(trace = TraceF(trace.steps + TraceStep.Binding(execution, binding)))

    fun continueAlong(currentExecution: TraceTemplate): BoundResolution<Resolved> {
        require(trace.steps.size <= currentExecution.steps.size) { "Value trace extends beyond its execution trace" }
        require(
            trace.steps.zip(currentExecution.steps).all { (bound, current) ->
                bound.execution == current.execution
            },
        ) {
            "Value trace does not belong to the current execution trace"
        }
        return if (trace.steps.size == currentExecution.steps.size) {
            this
        } else {
            copy(trace = TraceF(trace.steps + currentExecution.steps.drop(trace.steps.size)))
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun instanceOrNull(): BoundResolution<Resolution.Instance>? =
        when (resolution) {
            is Resolution.Instance -> this as BoundResolution<Resolution.Instance>
            is Resolution.Closure,
            is Resolution.Opaque,
            -> null
        }

    @Suppress("UNCHECKED_CAST")
    fun closureOrNull(): BoundResolution<Resolution.Closure>? =
        when (resolution) {
            is Resolution.Closure -> this as BoundResolution<Resolution.Closure>
            is Resolution.Value -> null
        }
}
