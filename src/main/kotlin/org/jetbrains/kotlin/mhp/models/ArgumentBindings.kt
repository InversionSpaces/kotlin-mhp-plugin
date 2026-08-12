package org.jetbrains.kotlin.mhp.models

class ArgumentBindings private constructor(
    private val bindings: Map<ParameterSymbol, BoundResolution<Resolution>>,
) : ResolutionEnvironment {
    override fun bindingOrNull(symbol: ValueSymbol): BoundResolution<Resolution>? =
        when (symbol) {
            is ValueParameter,
            is ReceiverParameter,
            is ClassThis,
            -> bindings[symbol]

            is PropertyReference -> {
                val root = symbol.root ?: return null
                val rootBinding = bindingOrNull(root) ?: return null
                when (val rootResolution = rootBinding.resolution) {
                    is Resolution.Instance -> {
                        val property = PropertyReference(rootResolution.symbol, symbol.symbol)
                        BoundResolution(
                            Resolution.Instance(rootResolution.instance.withSymbol(property)),
                            rootBinding.bindings,
                        )
                    }

                    is Resolution.Closure -> BoundResolution(Resolution.Opaque, rootBinding.bindings)
                    is Resolution.Opaque -> rootBinding
                }
            }

            is SyntheticValue,
            is ExpressionValue,
            is ClassReference,
            -> null
        }

    fun withDefault(
        parameter: ParameterSymbol,
        value: BoundResolution<Resolution>,
    ): ArgumentBindings =
        if (parameter in bindings) {
            this
        } else {
            ArgumentBindings(bindings + (parameter to value))
        }

    class Builder {
        private val bindings = mutableMapOf<ParameterSymbol, BoundResolution<Resolution>>()

        fun put(
            parameter: ParameterSymbol,
            value: BoundResolution<Resolution>,
        ) {
            bindings[parameter] = value
        }

        fun build(): ArgumentBindings = ArgumentBindings(bindings.toMap())
    }

    companion object {
        val empty: ArgumentBindings = ArgumentBindings(emptyMap())
    }
}

fun buildArgumentBindings(configure: ArgumentBindings.Builder.() -> Unit): ArgumentBindings {
    val builder = ArgumentBindings.Builder()
    builder.configure()
    return builder.build()
}
