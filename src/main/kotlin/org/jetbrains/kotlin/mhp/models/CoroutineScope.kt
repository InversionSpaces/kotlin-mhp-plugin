package org.jetbrains.kotlin.mhp.models

sealed interface CoroutineScope {
    object Current : CoroutineScope

    data class Defined(
        val id: ScopeId,
    ) : CoroutineScope

    data class Reference(
        val symbol: ValueSymbol,
    ) : CoroutineScope

    object Unknown : CoroutineScope

    fun prependScopeLocation(loc: Location): CoroutineScope =
        when (this) {
            is Defined -> Defined(id.prepend(loc))
            else -> this
        }

    fun render(): String =
        when (this) {
            is Current -> "<current>"
            is Defined -> "defined (${id.render()})"
            is Reference -> "param (${symbol.render()})"
            is Unknown -> "<unknown scope>"
        }
}
