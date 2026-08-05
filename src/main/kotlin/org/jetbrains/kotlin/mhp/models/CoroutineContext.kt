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
    ) : CoroutineContext

    // TODO: Consider refactoring, this class is a marker that
    //       context is created anew each loop iteration.
    data class Fresh(
        val origin: CoroutineContext,
    ) : CoroutineContext

    object Unknown : CoroutineContext

    fun render(): String =
        when (this) {
            Current -> "<current context>"
            is Reference -> symbol.render()
            is Dynamic -> "<dynamic context $location>"
            is Fresh -> "<fresh context ${origin.render()}>"
            Unknown -> "<unknown context>"
        }
}
