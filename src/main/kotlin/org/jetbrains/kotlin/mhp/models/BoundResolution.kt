package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.mhp.analysis.BindingStep
import org.jetbrains.kotlin.mhp.analysis.TraceStep

data class BoundResolution<out T : Resolution>(
    val resolution: T,
    val path: List<TraceStep> = emptyList(),
) {
    fun through(
        execution: TraceStep.Execution,
        binding: BindingStep,
    ): BoundResolution<T> = copy(path = path + TraceStep.Binding(execution, binding))

    fun continueAlong(currentExecution: List<TraceStep.Execution>): BoundResolution<T> {
        require(path.size <= currentExecution.size) { "Value path extends beyond its execution path" }
        require(path.zip(currentExecution).all { (bound, current) -> bound.execution == current }) {
            "Value path does not belong to the current execution path"
        }
        return if (path.size == currentExecution.size) {
            this
        } else {
            copy(path = path + currentExecution.drop(path.size))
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
