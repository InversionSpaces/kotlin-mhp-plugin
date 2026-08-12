package org.jetbrains.kotlin.mhp.models

sealed interface ValueInstance {
    val symbol: ValueSymbol

    data class Uninstantiated(
        override val symbol: ValueSymbol,
    ) : ValueInstance

    data class Instantiated(
        override val symbol: ValueSymbol,
        val instantiation: Instantiation = Instantiation.root,
    ) : ValueInstance

    fun prependToken(token: Token): ValueInstance = mapInstantiation { it.prependToken(token) }

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): ValueInstance = mapInstantiation { it.renameIteration(loop, from, to) }

    private fun mapInstantiation(f: (Instantiation) -> Instantiation): ValueInstance =
        when (this) {
            is Uninstantiated -> this
            is Instantiated -> copy(instantiation = f(instantiation))
        }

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

inline fun ValueInstance.mapUninstantiated(transform: (ValueInstance.Uninstantiated) -> ValueInstance): ValueInstance =
    when (this) {
        is ValueInstance.Uninstantiated -> transform(this)
        is ValueInstance.Instantiated -> this
    }
