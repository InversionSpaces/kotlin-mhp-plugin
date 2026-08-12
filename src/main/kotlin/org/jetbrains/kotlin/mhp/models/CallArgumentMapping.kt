package org.jetbrains.kotlin.mhp.models

class CallArgumentMapping private constructor(
    private val arguments: Map<ParameterSymbol, LocatedValue>,
) {
    fun entries(): Sequence<Pair<ParameterSymbol, LocatedValue>> =
        arguments.asSequence().map { (symbol, argument) -> symbol to argument }

    fun values(): List<LocatedValue> = arguments.values.toList()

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
        private val arguments = mutableMapOf<ParameterSymbol, LocatedValue>()

        fun put(
            parameter: ParameterSymbol,
            argument: LocatedValue,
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
