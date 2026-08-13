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

fun CoroutineContext.normalize(): CoroutineContext =
    if (this is Reference && instance.symbol == SyntheticValue.InheritedCoroutineContext) {
        CoroutineContext.Current
    } else {
        this
    }

inline fun CoroutineContext.mapInstance(f: (ValueInstance) -> ValueInstance): CoroutineContext =
    when (this) {
        is Reference -> copy(instance = f(instance))
        else -> this
    }

inline fun CoroutineContext.mapInstanceOrUnknown(f: (ValueInstance) -> ValueInstance?): CoroutineContext =
    when (this) {
        is Reference -> f(instance)?.let { copy(instance = it) } ?: CoroutineContext.Unknown
        else -> this
    }
