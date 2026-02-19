package org.jetbrains.kotlin.mhp.models

sealed interface CoroutineContext {
    object Current : CoroutineContext

    data class Reference(val symbol: ValueSymbol) : CoroutineContext

    object Unknown : CoroutineContext

    fun render(): String = when (this) {
        Current -> "<current context>"
        is Reference -> symbol.render()
        Unknown -> "<unknown context>"
    }

    fun describe(): String = when (this) {
        Current -> "accessed in the current coroutine context"
        is Reference -> "accessed in context '${symbol.name}'"
        Unknown -> "accessed in an unknown coroutine context"
    }
}
