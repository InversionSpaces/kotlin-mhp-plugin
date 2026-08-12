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
        fun bind(
            arguments: List<ArgumentValue>,
            sources: List<ResolvedSource?> = emptyList(),
        ): CallArgumentMapping {
            require(arguments.size <= parameters.size) {
                "Expected at most ${parameters.size} arguments, got ${arguments.size}"
            }
            require(sources.size <= arguments.size) {
                "Expected at most ${arguments.size} sources, got ${sources.size}"
            }
            return buildCallArgumentMapping {
                parameters.forEachIndexed { index, parameter ->
                    val value = arguments.getOrNull(index)
                    val argument = if (value == null) {
                        Argument.unhandled
                    } else {
                        Argument(value, sources.getOrNull(index))
                    }
                    put(parameter, argument)
                }
            }
        }
    }
}
