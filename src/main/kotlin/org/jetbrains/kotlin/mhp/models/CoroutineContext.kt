package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.mhp.models.CoroutineContext.Reference

sealed interface CoroutineContext {
    object Current : CoroutineContext

    data class Reference(
        val instance: ValueInstance,
    ) : CoroutineContext {
        val symbol: ValueSymbol get() = instance.symbol
    }

    data object Unknown : CoroutineContext

    fun render(): String =
        when (this) {
            Current -> "<current context>"
            is Reference -> symbol.render()
            Unknown -> "<unknown context>"
        }
}

inline fun CoroutineContext.mapInstance(f: (ValueInstance) -> ValueInstance): CoroutineContext =
    when (this) {
        is Reference -> copy(instance = f(instance))
        else -> this
    }
