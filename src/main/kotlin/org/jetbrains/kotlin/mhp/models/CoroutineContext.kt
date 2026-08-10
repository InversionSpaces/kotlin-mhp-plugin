package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.expressions.FirExpression

sealed interface CoroutineContext {
    object Current : CoroutineContext

    data class Reference(
        val symbol: ValueSymbol,
    ) : CoroutineContext

    data class Dynamic(
        val expression: FirExpression,
        val location: Location,
        val instantiation: Instantiation = Instantiation.root,
    ) : CoroutineContext

    data object Unknown : CoroutineContext

    fun render(): String =
        when (this) {
            Current -> "<current context>"
            is Reference -> symbol.render()
            is Dynamic -> "<dynamic context $location>"
            Unknown -> "<unknown context>"
        }

    fun mapReferenceOrSelf(f: (ValueSymbol) -> CoroutineContext): CoroutineContext =
        when (this) {
            is Reference -> f(symbol)
            else -> this
        }
}
