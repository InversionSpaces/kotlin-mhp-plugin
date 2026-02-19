package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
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
    object Unhandled : ArgumentValue

    fun isUnknown(): Boolean = this is Irrelevant || this is Unhandled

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
        Unhandled -> "(?)"
    }

    companion object {
        fun fromSymbol(symbol: FirThisOwnerSymbol<*>?): ArgumentValue? =
            ValueSymbol.fromSymbol(symbol)?.let { Reference(it) }
    }
}
