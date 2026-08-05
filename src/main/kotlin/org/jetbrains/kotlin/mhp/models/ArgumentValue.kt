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
        val parameters: List<ValueSymbol>,
    ) : ArgumentValue {
        fun bind(arguments: List<ArgumentValue>): CallArgumentMapping {
            require(arguments.size <= parameters.size) {
                "Expected at most ${parameters.size} arguments, got ${arguments.size}"
            }

            return buildArgumentMapping {
                parameters.forEachIndexed { index, parameter ->
                    put(parameter, arguments.getOrElse(index) { Unhandled })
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
            ValueSymbol.fromSymbol(symbol)?.let { Reference(it) }
    }
}
