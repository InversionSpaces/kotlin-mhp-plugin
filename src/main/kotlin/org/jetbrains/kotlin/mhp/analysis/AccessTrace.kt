package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.CallSiteId
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.ParameterSymbol

data class AccessTrace(
    val location: Location.Source?,
    val path: List<TraceStep>,
) {
    fun reportingLocation(): Location.Source =
        path.firstNotNullOfOrNull { it.binding?.location }
            ?: location
            ?: path.firstNotNullOfOrNull { it.execution.location }
            ?: error("Access has no reportable source")

    fun prepend(previous: List<TraceStep>) =
        copy(path = previous + path)

    fun traceLocations(): List<Location.Source> = path.mapNotNull { it.execution.location } + listOfNotNull(location)
}

sealed interface TraceStep {
    val execution: Execution
    val binding: BindingStep?

    data class Binding(
        override val execution: Execution,
        override val binding: BindingStep,
    ) : TraceStep

    sealed interface Execution : TraceStep {
        override val execution: Execution get() = this
        override val binding: BindingStep? get() = null
        val location: Location.Source?

        data class FunctionCall(
            val callSite: CallSiteId,
        ) : Execution {
            override val location: Location.Source get() = callSite.location
        }

        data class LambdaExpansion(
            val closurePath: List<TraceStep>,
            override val location: Location.Source?,
        ) : Execution

        data class ConservativelyExecutedClosure(
            val closurePath: List<TraceStep>,
            override val location: Location.Source?,
        ) : Execution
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
