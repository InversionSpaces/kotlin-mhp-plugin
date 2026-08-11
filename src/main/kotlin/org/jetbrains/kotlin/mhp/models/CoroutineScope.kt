package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.mhp.models.CoroutineScope.Reference

sealed interface CoroutineScope {
    object Current : CoroutineScope

    data class Reference(
        val instance: ValueInstance,
    ) : CoroutineScope {
        val symbol: ValueSymbol get() = instance.symbol
    }

    object Unknown : CoroutineScope

    fun render(): String =
        when (this) {
            is Current -> "<current>"
            is Reference -> "param (${symbol.render()})"
            is Unknown -> "<unknown scope>"
        }
}

inline fun CoroutineScope.mapInstance(f: (ValueInstance) -> ValueInstance): CoroutineScope =
    when (this) {
        is Reference -> copy(instance = f(instance))
        else -> this
    }
