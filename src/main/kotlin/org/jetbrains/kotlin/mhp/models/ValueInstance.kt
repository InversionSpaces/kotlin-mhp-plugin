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

    fun instantiate(predicate: (ValueSymbol) -> Boolean): ValueInstance =
        when (this) {
            is Uninstantiated -> if (predicate(symbol)) Instantiated(symbol) else this
            is Instantiated -> this
        }

    companion object {
        fun fromSymbol(symbol: ValueSymbol): Uninstantiated = Uninstantiated(symbol)
    }
}

@Suppress("UNCHECKED_CAST") // Weak type system =(
private fun <I : ValueInstance> I.mapInstantiation(f: (Instantiation) -> Instantiation): I =
    when (this) {
        is Uninstantiated -> this
        is Instantiated -> Instantiated(symbol = symbol, instantiation = f(instantiation))
    } as I

fun <I : ValueInstance> I.prependToken(token: Token): I = mapInstantiation { it.prependToken(token) }

fun <I : ValueInstance> I.renameIteration(
    loop: Location,
    from: Int,
    to: Int,
): I = mapInstantiation { it.renameIteration(loop, from, to) }
