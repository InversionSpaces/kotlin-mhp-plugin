package org.jetbrains.kotlin.mhp.models

class CallArgumentMapping private constructor(
    private val arguments: Map<ArgumentSymbol, Binding>,
) {
    private data class Binding(
        val value: ArgumentValue,
        val source: ResolvedSource?,
    )

    operator fun get(symbol: ArgumentSymbol): ArgumentValue? = arguments[symbol]?.value

    operator fun contains(symbol: ArgumentSymbol): Boolean = symbol in arguments

    fun sourceOf(symbol: ArgumentSymbol): ResolvedSource? = arguments[symbol]?.source

    fun <R> mapValues(transform: (ArgumentValue) -> R): Map<ArgumentSymbol, R> =
        arguments.mapValues { (_, binding) -> transform(binding.value) }

    fun entries(): Sequence<Pair<ArgumentSymbol, ArgumentValue>> =
        arguments.asSequence().map { (symbol, binding) -> symbol to binding.value }

    fun values(): List<ArgumentValue> = arguments.values.map { it.value }

    val symbols: Set<ArgumentSymbol> get() = arguments.keys

    fun render(): String {
        fun renderEntries(include: (ArgumentSymbol) -> Boolean): String =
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
        private val bindings = mutableMapOf<ArgumentSymbol, Binding>()

        fun put(
            symbol: ArgumentSymbol,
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
