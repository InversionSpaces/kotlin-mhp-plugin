package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.mhp.models.BindingStep
import org.jetbrains.kotlin.mhp.models.Location

data class AccessTrace(
    val location: Location.Source?,
    val execution: List<ExecutionStep>,
    val bindings: List<BindingStep>,
) {
    fun reportingLocation(): Location.Source =
        bindings.firstNotNullOfOrNull { it.location }
            ?: location
            ?: execution.firstNotNullOfOrNull { it.location }
            ?: error("Access has no reportable source")

    fun traceLocations(): List<Location.Source> = execution.mapNotNull { it.location } + listOfNotNull(location)
}

sealed interface ExecutionStep {
    val location: Location.Source?

    data class FunctionCall(
        val callee: FirFunctionSymbol<*>,
        override val location: Location.Source,
    ) : ExecutionStep

    data class LambdaExpansion(
        val closureBindings: List<BindingStep>,
        override val location: Location.Source?,
    ) : ExecutionStep

    data class ConservativelyExecutedClosure(
        val closureBindings: List<BindingStep>,
        override val location: Location.Source?,
    ) : ExecutionStep
}
