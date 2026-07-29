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
    ) : ArgumentValue

    object Irrelevant : ArgumentValue

    object Unhandled : ArgumentValue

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
