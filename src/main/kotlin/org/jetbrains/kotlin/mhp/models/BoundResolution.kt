package org.jetbrains.kotlin.mhp.models

data class BoundResolution<out T : Resolution>(
    val resolution: T,
    val bindings: List<BindingStep> = emptyList(),
) {
    fun through(step: BindingStep): BoundResolution<T> = copy(bindings = bindings + step)

    @Suppress("UNCHECKED_CAST")
    fun valueOrNull(): BoundResolution<Resolution.Value>? =
        when (resolution) {
            is Resolution.Value -> this as BoundResolution<Resolution.Value>
            is Resolution.Closure -> null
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
