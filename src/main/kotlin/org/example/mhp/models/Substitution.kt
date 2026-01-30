package org.example.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

class Substitution(
    val valueParams: Map<FirValueParameterSymbol, SubstitutionValue>,
    val receiverParams: Map<FirReceiverParameterSymbol, SubstitutionValue>,
) {
    fun get(symbol: ParameterSymbol): SubstitutionValue? = when (symbol) {
        is ParameterSymbol.Value -> valueParams[symbol.symbol]
        is ParameterSymbol.Receiver -> receiverParams[symbol.symbol]
    }

    fun get(symbol: FirCallableSymbol<*>): SubstitutionValue? = when (symbol) {
        is FirValueParameterSymbol -> valueParams[symbol]
        else -> null
    }

    fun substitute(arg: ArgumentValue): SubstitutionValue = when (arg) {
        is ArgumentValue.Parameter -> get(arg.symbol) ?: SubstitutionValue.ToParameter(arg.symbol)
        is ArgumentValue.Scope -> SubstitutionValue.ToScope(arg.scope)
    }

    fun substituteOrNull(scope: CoroutineScope): SubstitutionValue? =
        if (scope is CoroutineScope.Parameter) get(scope.symbol) else null

    override fun toString(): String =
        "Substitution(valueParams=$valueParams, receiverParams=$receiverParams)"

    companion object {
        class Builder {
            private val valueParams = mutableMapOf<FirValueParameterSymbol, SubstitutionValue>()
            private val receiverParams = mutableMapOf<FirReceiverParameterSymbol, SubstitutionValue>()

            fun put(symbol: ParameterSymbol, value: SubstitutionValue) = when (symbol) {
                is ParameterSymbol.Value -> valueParams[symbol.symbol] = value
                is ParameterSymbol.Receiver -> receiverParams[symbol.symbol] = value
            }

            fun putAll(other: Substitution) {
                valueParams += other.valueParams
                receiverParams += other.receiverParams
            }

            fun build() = Substitution(valueParams, receiverParams)
        }

        fun Substitution.update(
            block: Builder.() -> Unit,
        ): Substitution = Builder().apply {
            putAll(this@update)
            block()
        }.build()
    }
}
