package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirThisOwnerSymbol

sealed interface ArgumentValue {
    class Reference(
        val symbol: ValueSymbol,
    ) : ArgumentValue

    class Scope(
        val scope: ScopeId,
    ) : ArgumentValue

    class Context(
        val context: CoroutineContext,
    ) : ArgumentValue

    class Tree(
        val tree: AccessTree,
        val parameters: List<ArgumentSymbol>,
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
            is Reference -> symbol.render()
            is Scope -> scope.render()
            is Context -> context.render()
            is Tree -> tree.render()
            Irrelevant -> "(*)"
            Unhandled -> "(?)"
        }

    companion object {
        fun fromSymbol(symbol: FirThisOwnerSymbol<*>?): ArgumentValue? =
            symbol.toArgumentSymbol()?.let { Reference(it) }
    }
}

