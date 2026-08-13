package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.symbols.impl.FirThisOwnerSymbol

sealed interface ArgumentValue {
    class Value(
        val symbol: ValueSymbol,
    ) : ArgumentValue

    class Tree(
        val tree: AccessTree,
        val parameters: List<ParameterSymbol>,
    ) : ArgumentValue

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
        fun fromSymbol(symbol: FirThisOwnerSymbol<*>?): ArgumentValue? = symbol.toArgumentSymbol()?.let { Value(it) }
    }
}

internal fun ArgumentValue.isFunctionalArgument(session: FirSession): Boolean =
    when (this) {
        is ArgumentValue.Tree -> true
        is ArgumentValue.Value -> symbol.isFunctionalParameter(session)
        else -> false
    }
