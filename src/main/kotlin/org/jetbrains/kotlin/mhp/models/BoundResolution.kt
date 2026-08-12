package org.jetbrains.kotlin.mhp.models

data class BoundResolution(
    val resolution: Resolution,
    val bindings: List<BindingStep> = emptyList(),
) {
    fun through(step: BindingStep): BoundResolution = copy(bindings = bindings + step)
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
