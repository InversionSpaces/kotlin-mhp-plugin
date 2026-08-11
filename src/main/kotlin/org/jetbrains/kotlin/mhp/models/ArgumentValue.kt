package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirThisOwnerSymbol

sealed interface ArgumentValue {
    class Value(
        val instance: ValueInstance,
    ) : ArgumentValue {
        val symbol: ValueSymbol get() = instance.symbol

        constructor(symbol: ValueSymbol) : this(ValueInstance.fromSymbol(symbol))
    }

    class Tree(
        val tree: AccessTree,
        val parameters: List<ParameterSymbol>,
    ) : ArgumentValue {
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
                    put(
                        parameter,
                        arguments.getOrElse(index) { Unhandled },
                        sources.getOrNull(index),
                    )
                }
            }
        }
    }

    object Irrelevant : ArgumentValue

    object Unhandled : ArgumentValue

    fun render(): String =
        when (this) {
            is Value -> symbol.render()
            is Tree -> tree.render()
            Irrelevant -> "(*)"
            Unhandled -> "(?)"
        }

    companion object {
        fun fromSymbol(symbol: FirThisOwnerSymbol<*>?): ArgumentValue? =
            symbol.toArgumentSymbol()?.let { Value(it) }
    }
}
