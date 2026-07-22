package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirThisOwnerSymbol

sealed interface ArgumentValue {
    class Reference(
        val symbol: ValueSymbol,
    ) : ArgumentValue

    class Scope(
        val scope: ScopeId,
    ) : ArgumentValue

    class Tree(
        val tree: AccessTree,
        val args: List<ValueSymbol>,
    ) : ArgumentValue {
        fun substituteUnhandled(): AccessTree {
            val sub =
                Substitution(
                    valueParams =
                        args
                            .filterIsInstance<ValueSymbol.Value>()
                            .associate { it.symbol to Unhandled },
                    receiverParams =
                        args
                            .filterIsInstance<ValueSymbol.Receiver>()
                            .associate { it.symbol to Unhandled },
                )
            return tree.substituteParameters(sub)
        }
    }

    object Irrelevant : ArgumentValue

    object Unhandled : ArgumentValue

    fun prependScopeLocation(loc: Location): ArgumentValue =
        when (this) {
            is Scope -> Scope(scope.prepend(loc))
            else -> this
        }

    fun render(): String =
        when (this) {
            is Reference -> symbol.render()
            is Scope -> scope.render()
            is Tree -> tree.render()
            Irrelevant -> "(*)"
            Unhandled -> "(?)"
        }

    companion object {
        fun fromSymbol(symbol: FirThisOwnerSymbol<*>?): ArgumentValue? =
            ValueSymbol.fromSymbol(symbol)?.let { Reference(it) }
    }
}
