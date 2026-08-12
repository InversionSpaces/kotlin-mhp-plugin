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
                val root = symbol.rootSymbol ?: return null
                val rootBinding = bindingOrNull(root) ?: return null
                val rootInstance = rootBinding.instanceOrNull()
                    ?: return BoundResolution(Resolution.Opaque, rootBinding.bindings)
                val property = symbol.reroot(rootInstance.resolution.symbol)
                val instance = rootInstance.resolution.instance.withSymbol(property)

                BoundResolution(
                    Resolution.Instance(instance),
                    rootInstance.bindings,
                )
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
