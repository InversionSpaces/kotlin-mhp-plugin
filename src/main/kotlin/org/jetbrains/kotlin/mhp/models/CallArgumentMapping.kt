package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

class CallArgumentMapping private constructor(
    val valueParams: Map<FirValueParameterSymbol, ArgumentValue>,
    val receiverParams: Map<FirReceiverParameterSymbol, ArgumentValue>,
    val classThisParams: Map<FirClassLikeSymbol<*>, ArgumentValue>,
) {
    fun pruneProperties(shouldPrune: (ValueSymbol) -> Boolean): CallArgumentMapping =
        buildArgumentMapping {
            valueParams.forEach { (symbol, value) ->
                put(symbol, value.pruneProperty(shouldPrune))
            }
            receiverParams.forEach { (symbol, value) ->
                put(symbol, value.pruneProperty(shouldPrune))
            }
            classThisParams.forEach { (symbol, value) ->
                put(symbol, value.pruneProperty(shouldPrune))
            }
        }

    fun values(): List<ArgumentValue> = valueParams.values + receiverParams.values + classThisParams.values

    fun render(): String {
        fun <K> renderEntries(
            entries: Map<K, ArgumentValue>,
            symbol: (K) -> ValueSymbol,
        ): String =
            entries.entries.joinToString(", ") { (key, value) ->
                "${symbol(key).render()} -> ${value.render()}"
            }

        return listOf(
            "values: [${renderEntries(valueParams) { ValueSymbol.Value(it) }}]",
            "receivers: [${renderEntries(receiverParams) { ValueSymbol.Receiver(it) }}]",
            "classThis: [${renderEntries(classThisParams) { ValueSymbol.ClassThis(it) }}]",
        ).joinToString(", ", prefix = "{", postfix = "}")
    }

    private fun ArgumentValue.pruneProperty(shouldPrune: (ValueSymbol) -> Boolean): ArgumentValue =
        if (this is ArgumentValue.Reference && shouldPrune(symbol)) ArgumentValue.Irrelevant else this

    class Builder {
        private val valueParams = mutableMapOf<FirValueParameterSymbol, ArgumentValue>()
        private val receiverParams = mutableMapOf<FirReceiverParameterSymbol, ArgumentValue>()
        private val classThisParams = mutableMapOf<FirClassLikeSymbol<*>, ArgumentValue>()

        fun put(
            symbol: ValueSymbol,
            value: ArgumentValue,
        ) {
            when (symbol) {
                is ValueSymbol.Value -> valueParams[symbol.symbol] = value
                is ValueSymbol.Receiver -> receiverParams[symbol.symbol] = value
                is ValueSymbol.ClassThis -> classThisParams[symbol.symbol] = value
                is ValueSymbol.Property -> error("Can't map property as a call argument")
                is ValueSymbol.ClassRef -> error("Can't map class reference as a call argument")
            }
        }

        fun put(
            symbol: FirValueParameterSymbol,
            value: ArgumentValue,
        ) {
            valueParams[symbol] = value
        }

        fun put(
            symbol: FirReceiverParameterSymbol,
            value: ArgumentValue,
        ) {
            receiverParams[symbol] = value
        }

        fun put(
            symbol: FirClassLikeSymbol<*>,
            value: ArgumentValue,
        ) {
            classThisParams[symbol] = value
        }

        fun putAll(other: CallArgumentMapping) {
            valueParams += other.valueParams
            receiverParams += other.receiverParams
            classThisParams += other.classThisParams
        }

        fun build(): CallArgumentMapping =
            CallArgumentMapping(
                valueParams = valueParams.toMap(),
                receiverParams = receiverParams.toMap(),
                classThisParams = classThisParams.toMap(),
            )
    }
}

fun buildArgumentMapping(configure: CallArgumentMapping.Builder.() -> Unit): CallArgumentMapping {
    val builder = CallArgumentMapping.Builder()
    builder.configure()
    return builder.build()
}
