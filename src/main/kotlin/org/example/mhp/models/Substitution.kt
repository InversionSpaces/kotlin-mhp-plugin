package org.example.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

class Substitution(
    val valueParams: Map<FirValueParameterSymbol, ArgumentValue>,
    val receiverParams: Map<FirReceiverParameterSymbol, ArgumentValue>,
) {
    fun get(symbol: ParameterSymbol): ArgumentValue? = when (symbol) {
        is ParameterSymbol.Value -> valueParams[symbol.symbol]
        is ParameterSymbol.Receiver -> receiverParams[symbol.symbol]
    }

    fun get(symbol: FirCallableSymbol<*>): ArgumentValue? = when (symbol) {
        is FirValueParameterSymbol -> valueParams[symbol]
        else -> null
    }

    fun substitute(arg: ArgumentValue): ArgumentValue = when (arg) {
        is ArgumentValue.Parameter -> get(arg.symbol) ?: arg
        is ArgumentValue.Scope -> arg
        is ArgumentValue.Tree -> arg
        ArgumentValue.Irrelevant -> ArgumentValue.Irrelevant
    }

    fun substituteOrNull(scope: CoroutineScope): CoroutineScope? {
        val paramScope = scope as? CoroutineScope.Parameter ?: return null
        val subs = get(paramScope.symbol) ?: return null

        return when (subs) {
            is ArgumentValue.Parameter -> CoroutineScope.Parameter(subs.symbol)
            is ArgumentValue.Scope -> CoroutineScope.Defined(subs.scope)
            is ArgumentValue.Tree -> error("Can't substitute coroutine scope with tree")
            ArgumentValue.Irrelevant -> error("Can't substitute coroutine scope with irrelevant argument")
        }
    }

    override fun toString(): String =
        "Substitution(valueParams=$valueParams, receiverParams=$receiverParams)"

    companion object {
        class Builder {
            private val valueParams = mutableMapOf<FirValueParameterSymbol, ArgumentValue>()
            private val receiverParams = mutableMapOf<FirReceiverParameterSymbol, ArgumentValue>()

            fun put(symbol: ParameterSymbol, value: ArgumentValue) = when (symbol) {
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
