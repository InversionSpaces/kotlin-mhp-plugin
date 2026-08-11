package org.jetbrains.kotlin.mhp.models

class CallArgumentMapping private constructor(
    private val arguments: Map<ParameterSymbol, Binding>,
) {
    private data class Binding(
        val value: ArgumentValue,
        val source: ResolvedSource?,
    )

    operator fun get(symbol: ParameterSymbol): ArgumentValue? = arguments[symbol]?.value

    operator fun contains(symbol: ParameterSymbol): Boolean = symbol in arguments

    fun sourceOf(symbol: ParameterSymbol): ResolvedSource? = arguments[symbol]?.source

    fun <R> mapValues(transform: (ArgumentValue) -> R): Map<ParameterSymbol, R> =
        arguments.mapValues { (_, binding) -> transform(binding.value) }

    fun entries(): Sequence<Pair<ParameterSymbol, ArgumentValue>> =
        arguments.asSequence().map { (symbol, binding) -> symbol to binding.value }

    fun values(): List<ArgumentValue> = arguments.values.map { it.value }

    val symbols: Set<ParameterSymbol> get() = arguments.keys

    fun render(): String {
        fun renderEntries(include: (ParameterSymbol) -> Boolean): String =
            entries()
                .filter { (symbol) -> include(symbol) }
                .joinToString(", ") { (symbol, value) ->
                    "${symbol.render()} -> ${value.render()}"
                }

        return listOf(
            "values: [${renderEntries { it is ValueParameter }}]",
            "receivers: [${renderEntries { it is ReceiverParameter }}]",
            "classThis: [${renderEntries { it is ClassThis }}]",
        ).joinToString(", ", prefix = "{", postfix = "}")
    }

    class Builder {
        private val bindings = mutableMapOf<ParameterSymbol, Binding>()

        fun put(
            symbol: ParameterSymbol,
            value: ArgumentValue,
            source: ResolvedSource? = null,
        ) {
            bindings[symbol] = Binding(value, source)
        }

        fun build(): CallArgumentMapping = CallArgumentMapping(bindings.toMap())
    }
}

fun buildCallArgumentMapping(configure: CallArgumentMapping.Builder.() -> Unit): CallArgumentMapping {
    val builder = CallArgumentMapping.Builder()
    builder.configure()
    return builder.build()
}
