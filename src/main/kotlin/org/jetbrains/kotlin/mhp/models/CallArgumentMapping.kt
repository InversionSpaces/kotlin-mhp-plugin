package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

class CallArgumentMapping private constructor(
    val bindings: Map<ValueSymbol, ArgumentValue>,
) {
    fun pruneLocals(locals: Set<ValueSymbol>): CallArgumentMapping =
        mapValues { it.pruneLocals(locals) }

    private fun mapValues(transform: (ArgumentValue) -> ArgumentValue): CallArgumentMapping {
        val mappedBindings = bindings.mapValues { (_, value) -> transform(value) }
        if (bindings.all { (symbol, value) -> mappedBindings.getValue(symbol) === value }) return this

        return buildArgumentMapping {
            mappedBindings.forEach(::put)
        }
    }

    fun values(): List<ArgumentValue> = bindings.values.toList()

    fun render(): String {
        fun renderEntries(include: (ValueSymbol) -> Boolean): String =
            bindings.entries
                .filter { include(it.key) }
                .joinToString(", ") { (symbol, value) ->
                    "${symbol.render()} -> ${value.render()}"
                }

        return listOf(
            "values: [${renderEntries { it is ValueSymbol.Value }}]",
            "receivers: [${renderEntries { it is ValueSymbol.Receiver }}]",
            "classThis: [${renderEntries { it is ValueSymbol.ClassThis }}]",
        ).joinToString(", ", prefix = "{", postfix = "}")
    }

    class Builder {
        private val bindings = mutableMapOf<ValueSymbol, ArgumentValue>()

        fun put(
            symbol: ValueSymbol,
            value: ArgumentValue,
        ) {
            when (symbol) {
                is ValueSymbol.Value,
                is ValueSymbol.Receiver,
                is ValueSymbol.ClassThis,
                -> bindings[symbol] = value
                is ValueSymbol.Property -> error("Can't map property as a call argument")
                is ValueSymbol.ClassRef -> error("Can't map class reference as a call argument")
            }
        }

        fun put(
            symbol: FirValueParameterSymbol,
            value: ArgumentValue,
        ) {
            put(ValueSymbol.Value(symbol), value)
        }

        fun put(
            symbol: FirReceiverParameterSymbol,
            value: ArgumentValue,
        ) {
            put(ValueSymbol.Receiver(symbol), value)
        }

        fun put(
            symbol: FirClassLikeSymbol<*>,
            value: ArgumentValue,
        ) {
            put(ValueSymbol.ClassThis(symbol), value)
        }

        fun build(): CallArgumentMapping = CallArgumentMapping(bindings.toMap())
    }
}

fun buildArgumentMapping(configure: CallArgumentMapping.Builder.() -> Unit): CallArgumentMapping {
    val builder = CallArgumentMapping.Builder()
    builder.configure()
    return builder.build()
}
