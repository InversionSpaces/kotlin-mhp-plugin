package org.jetbrains.kotlin.mhp.models

sealed interface CoroutineContext {
    object Current : CoroutineContext

    data class Reference(
        val symbol: ValueSymbol,
    ) : CoroutineContext

    data object Unknown : CoroutineContext

    fun render(): String =
        when (this) {
            Current -> "<current context>"
            is Reference -> symbol.render()
            Unknown -> "<unknown context>"
        }

    fun mapReferenceOrSelf(f: (ValueSymbol) -> CoroutineContext): CoroutineContext =
        when (this) {
            is Reference -> f(symbol)
            else -> this
        }
}
