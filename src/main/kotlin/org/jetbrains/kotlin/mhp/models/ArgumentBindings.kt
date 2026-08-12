package org.jetbrains.kotlin.mhp.models

class ArgumentBindings private constructor(
    private val bindings: Map<ParameterSymbol, BoundResolution>,
) : ResolutionEnvironment {
    override fun bindingOrNull(symbol: ValueSymbol): BoundResolution? =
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
                        rootBinding.copy(
                            resolution = Resolution.Instance(rootResolution.instance.withSymbol(property)),
                        )
                    }

                    is Resolution.Closure -> rootBinding.copy(resolution = Resolution.Opaque)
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
        value: BoundResolution,
    ): ArgumentBindings =
        if (parameter in bindings) {
            this
        } else {
            ArgumentBindings(bindings + (parameter to value))
        }

    class Builder {
        private val bindings = mutableMapOf<ParameterSymbol, BoundResolution>()

        fun put(
            parameter: ParameterSymbol,
            value: BoundResolution,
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
