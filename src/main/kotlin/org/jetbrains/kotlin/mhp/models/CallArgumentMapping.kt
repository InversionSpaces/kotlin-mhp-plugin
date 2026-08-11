package org.jetbrains.kotlin.mhp.models

class CallArgumentMapping private constructor(
    private val arguments: Map<ParameterSymbol, Argument>,
) {
    fun entries(): Sequence<Pair<ParameterSymbol, Argument>> =
        arguments.asSequence().map { (symbol, argument) -> symbol to argument }

    fun values(): List<ArgumentValue> = arguments.values.map { it.value }

    val symbols: Set<ParameterSymbol> get() = arguments.keys

    fun render(): String {
        fun renderEntries(include: (ParameterSymbol) -> Boolean): String =
            entries()
                .filter { (symbol) -> include(symbol) }
                .joinToString(", ") { (symbol, argument) ->
                    "${symbol.render()} -> ${argument.value.render()}"
                }

        return listOf(
            "values: [${renderEntries { it is ValueParameter }}]",
            "receivers: [${renderEntries { it is ReceiverParameter }}]",
            "classThis: [${renderEntries { it is ClassThis }}]",
        ).joinToString(", ", prefix = "{", postfix = "}")
    }

    class Builder {
        private val arguments = mutableMapOf<ParameterSymbol, Argument>()

        fun put(
            parameter: ParameterSymbol,
            argument: Argument,
        ) {
            arguments[parameter] = argument
        }

        fun build(): CallArgumentMapping = CallArgumentMapping(arguments.toMap())
    }
}

fun buildCallArgumentMapping(configure: CallArgumentMapping.Builder.() -> Unit): CallArgumentMapping {
    val builder = CallArgumentMapping.Builder()
    builder.configure()
    return builder.build()
}
