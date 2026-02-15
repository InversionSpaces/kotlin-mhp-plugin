package org.example.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirThisOwnerSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

sealed interface ArgumentValue {
    class Reference(val symbol: ValueSymbol) : ArgumentValue
    class Scope(val scope: ScopeId) : ArgumentValue
    class Tree(
        val tree: AccessTree,
        val args: List<ValueSymbol>,
    ) : ArgumentValue
    object Irrelevant : ArgumentValue

    fun prependScopeLocation(loc: Location): ArgumentValue =
        when (this) {
            is Scope -> Scope(scope.prepend(loc))
            else -> this
        }

    fun render(): String = when (this) {
        is Reference -> symbol.render()
        is Scope -> scope.render()
        is Tree -> tree.render()
        Irrelevant -> "(*)"
    }

    fun isLocal(): Boolean = when (this) {
        is Reference -> symbol.isLocalProperty()
        else -> false
    }

    fun isPropertyIn(properties: Set<FirPropertySymbol>): Boolean = when (this) {
        is Reference -> symbol.isPropertyIn(properties)
        else -> false
    }

    companion object {
        fun fromSymbol(symbol: FirReceiverParameterSymbol): ArgumentValue =
            Reference(ValueSymbol.Receiver(symbol))

        fun fromSymbol(symbol: FirPropertySymbol): ArgumentValue =
            Reference(ValueSymbol.Property(symbol))

        fun fromSymbol(symbol: FirThisOwnerSymbol<*>?): ArgumentValue? =
            if (symbol is FirReceiverParameterSymbol) fromSymbol(symbol) else null

        fun fromSymbol(symbol: FirCallableSymbol<*>?): ArgumentValue? =
            if (symbol is FirValueParameterSymbol) Reference(ValueSymbol.Value(symbol)) else null
    }
}
