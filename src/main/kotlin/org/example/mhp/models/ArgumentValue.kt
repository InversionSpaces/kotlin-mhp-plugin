package org.example.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirThisOwnerSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

sealed interface ArgumentValue {
    class Parameter(val symbol: ParameterSymbol) : ArgumentValue
    class Scope(val scope: ScopeId) : ArgumentValue
    class Tree(
        val tree: AccessTree,
        val args: List<ParameterSymbol>,
    ) : ArgumentValue
    object Irrelevant : ArgumentValue

    fun prependScopeLocation(loc: Location): ArgumentValue =
        when (this) {
            is Scope -> Scope(scope.prepend(loc))
            else -> this
        }

    fun render(): String = when (this) {
        is Parameter -> symbol.render()
        is Scope -> scope.render()
        is Tree -> tree.render()
        Irrelevant -> "(*)"
    }

    companion object {
        fun fromSymbol(symbol: FirReceiverParameterSymbol): ArgumentValue =
            Parameter(ParameterSymbol.Receiver(symbol))

        fun fromSymbol(symbol: FirThisOwnerSymbol<*>?): ArgumentValue? =
            if (symbol is FirReceiverParameterSymbol) fromSymbol(symbol) else null

        fun fromSymbol(symbol: FirCallableSymbol<*>?): ArgumentValue? =
            if (symbol is FirValueParameterSymbol) Parameter(ParameterSymbol.Value(symbol)) else null
    }
}
