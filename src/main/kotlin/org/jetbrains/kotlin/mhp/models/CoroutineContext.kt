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

    fun mapOrUnknown(transform: (CoroutineContext) -> CoroutineContext?): CoroutineContext =
        when (this) {
            Unknown -> Unknown
            else -> transform(this) ?: Unknown
        }

    companion object {
        fun stableReference(symbol: ValueSymbol): CoroutineContext = Reference(symbol)

        fun stableOrUnknown(context: CoroutineContext?): CoroutineContext =
            context ?: Unknown
    }
}
