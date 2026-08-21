package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.mhp.models.ValueInstance.Instantiated
import org.jetbrains.kotlin.mhp.models.ValueInstance.Uninstantiated

sealed interface ValueInstance {
    val symbol: ValueSymbol

    data class Uninstantiated(
        override val symbol: ValueSymbol,
    ) : ValueInstance

    data class Instantiated(
        override val symbol: ValueSymbol,
        val instantiation: Instantiation = Instantiation.root,
    ) : ValueInstance

    fun withSymbol(symbol: ValueSymbol): ValueInstance =
        when (this) {
            is Uninstantiated -> Uninstantiated(symbol)
            is Instantiated -> Instantiated(symbol, instantiation)
        }

    fun instantiateIf(predicate: (ValueSymbol) -> Boolean): ValueInstance =
        when (this) {
            is Uninstantiated -> if (predicate(symbol)) Instantiated(symbol) else this
            is Instantiated -> this
        }

    companion object {
        fun fromSymbol(symbol: ValueSymbol): Uninstantiated = Uninstantiated(symbol)
    }
}

fun <Inst : ValueInstance> Inst.prependToken(token: Token): Inst = mapInstantiation { it.prependToken(token) }

@Suppress("UNCHECKED_CAST") // Weak type system =(
private fun <Inst : ValueInstance> Inst.mapInstantiation(f: (Instantiation) -> Instantiation): Inst =
    when (this) {
        is Uninstantiated -> this
        is Instantiated -> copy(instantiation = f(instantiation))
    } as Inst
