package org.jetbrains.kotlin.mhp.models

sealed interface CoroutineScope {
    object Current : CoroutineScope

    data class Reference(
        val symbol: ValueSymbol,
    ) : CoroutineScope

    object Unknown : CoroutineScope

    fun render(): String =
        when (this) {
            is Current -> "<current>"
            is Reference -> "param (${symbol.render()})"
            is Unknown -> "<unknown scope>"
        }

    fun mapReferenceOrSelf(f: (ValueSymbol) -> CoroutineScope): CoroutineScope =
        when (this) {
            is Reference -> f(symbol)
            else -> this
        }
}
