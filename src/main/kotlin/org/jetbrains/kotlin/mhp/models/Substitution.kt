package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

class Substitution(
    val valueParams: Map<FirValueParameterSymbol, ArgumentValue>,
    val receiverParams: Map<FirReceiverParameterSymbol, ArgumentValue>,
    val classThisParams: Map<FirClassLikeSymbol<*>, ArgumentValue> = emptyMap(),
) {
    fun get(symbol: ValueSymbol): ArgumentValue? = when (symbol) {
        is ValueSymbol.Value -> valueParams[symbol.symbol]
        is ValueSymbol.Receiver -> receiverParams[symbol.symbol]
        is ValueSymbol.Property -> {
            val root = symbol.root ?: return null
            val rootSub = get(root) ?: return null
            val rootSubRef = rootSub as? ArgumentValue.Reference ?: return null
            val prop = ValueSymbol.Property(rootSubRef.symbol, symbol.symbol)

            ArgumentValue.Reference(prop)
        }
        is ValueSymbol.ClassRef -> null
        is ValueSymbol.ClassThis -> classThisParams[symbol.symbol]
    }

    fun get(symbol: FirCallableSymbol<*>): ArgumentValue? = when (symbol) {
        is FirValueParameterSymbol -> valueParams[symbol]
        else -> null
    }

    fun substitute(arg: ArgumentValue): ArgumentValue =
        (arg as? ArgumentValue.Reference)?.let { get(it.symbol) } ?: arg

    fun substituteOrNull(scope: CoroutineScope): CoroutineScope? {
        val paramScope = scope as? CoroutineScope.Reference ?: return null
        val subs = get(paramScope.symbol) ?: return null

        return when (subs) {
            is ArgumentValue.Reference -> CoroutineScope.Reference(subs.symbol)
            is ArgumentValue.Scope -> CoroutineScope.Defined(subs.scope)
            is ArgumentValue.Tree -> error("Can't substitute coroutine scope with tree")
            ArgumentValue.Irrelevant -> error("Can't substitute coroutine scope with irrelevant argument")
            ArgumentValue.Unhandled -> error("Can't substitute coroutine scope with unhandled argument")
        }
    }

    fun substituteOrNull(context: CoroutineContext): CoroutineContext? {
        val paramContext = context as? CoroutineContext.Reference ?: return null
        val subs = get(paramContext.symbol) ?: return null

        return when (subs) {
            is ArgumentValue.Reference -> CoroutineContext.Reference(subs.symbol)
            is ArgumentValue.Scope -> error("Can't substitute coroutine context with scope")
            is ArgumentValue.Tree -> error("Can't substitute coroutine context with tree")
            ArgumentValue.Irrelevant -> CoroutineContext.Unknown
            ArgumentValue.Unhandled -> CoroutineContext.Unknown
        }
    }

    override fun toString(): String =
        "Substitution(valueParams=$valueParams, receiverParams=$receiverParams, classThisParams=$classThisParams)"

    companion object {
        class Builder {
            private val valueParams = mutableMapOf<FirValueParameterSymbol, ArgumentValue>()
            private val receiverParams = mutableMapOf<FirReceiverParameterSymbol, ArgumentValue>()
            private val classThisParams = mutableMapOf<FirClassLikeSymbol<*>, ArgumentValue>()

            fun put(symbol: ValueSymbol, value: ArgumentValue) = when (symbol) {
                is ValueSymbol.Value -> valueParams[symbol.symbol] = value
                is ValueSymbol.Receiver -> receiverParams[symbol.symbol] = value
                is ValueSymbol.ClassThis -> classThisParams[symbol.symbol] = value
                is ValueSymbol.Property -> error("Can't add property to substitution")
                is ValueSymbol.ClassRef -> error("Can't add class reference to substitution")
            }

            fun putAll(other: Substitution) {
                valueParams += other.valueParams
                receiverParams += other.receiverParams
                classThisParams += other.classThisParams
            }

            fun build() = Substitution(valueParams, receiverParams, classThisParams)
        }

        fun Substitution.update(
            block: Builder.() -> Unit,
        ): Substitution = Builder().apply {
            putAll(this@update)
            block()
        }.build()
    }
}
