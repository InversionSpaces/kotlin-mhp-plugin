package org.jetbrains.kotlin.mhp.models

sealed interface Resolution {
    sealed interface Value : Resolution

    data class Instance(
        val instance: ValueInstance,
    ) : Value {
        val symbol: ValueSymbol get() = instance.symbol
    }

    data object Opaque : Value

    data class Closure(
        val tree: AccessTree,
        val parameters: List<ParameterSymbol>,
        val definitionEnvironment: ResolutionEnvironment,
    ) : Resolution {
        fun bind(arguments: List<LocatedValue>): CallArgumentMapping {
            require(arguments.size <= parameters.size) {
                "Expected at most ${parameters.size} arguments, got ${arguments.size}"
            }
            return buildCallArgumentMapping {
                parameters.forEachIndexed { index, parameter ->
                    val argument = arguments.getOrNull(index) ?: LocatedValue.unhandled
                    put(parameter, argument)
                }
            }
        }
    }
}
