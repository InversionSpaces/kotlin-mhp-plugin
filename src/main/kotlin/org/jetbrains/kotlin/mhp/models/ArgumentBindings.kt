package org.jetbrains.kotlin.mhp.models

/**
 * Formal parameters of one call bound to the [Resolution]s of its actual arguments.
 *
 * Doubles as the substitution applied to the callee's accesses once they come back:
 * a symbol that is not a parameter of this call, or is bound to a [Resolution.Closure],
 * resolves to itself.
 */
class ArgumentBindings private constructor(
    private val bindings: Map<ParameterSymbol, Binding>,
) : ReferenceResolver {
    private data class Binding(
        val value: Resolution,
        val source: ResolvedSource?,
    )

    val hasClosures: Boolean get() = bindings.values.any { it.value is Resolution.Closure }

    fun onlyClosures(): ArgumentBindings =
        ArgumentBindings(bindings.filterValues { it.value is Resolution.Closure })

    fun sourceOf(parameter: ParameterSymbol): ResolvedSource? = bindings[parameter]?.source

    fun closureOrNull(symbol: ValueSymbol): Resolution.Closure? =
        (symbol as? ParameterSymbol)?.let { bindings[it]?.value as? Resolution.Closure }

    override fun referenceOrNull(symbol: ValueSymbol): Resolution.Value? =
        when (symbol) {
            is ValueParameter,
            is ReceiverParameter,
            is ClassThis,
                -> bindings[symbol]?.value as? Resolution.Value

            is PropertyReference -> {
                val root = symbol.root ?: return null
                val rootReference = referenceOrNull(root) as? Resolution.Instance ?: return null
                val property = PropertyReference(rootReference.symbol, symbol.symbol)
                Resolution.Instance(rootReference.instance.withSymbol(property))
            }

            is SyntheticValue,
            is ExpressionValue,
            is ClassReference,
                -> null
        }

    fun withDefault(
        parameter: ParameterSymbol,
        value: Resolution,
    ): ArgumentBindings =
        if (parameter in bindings) {
            this
        } else {
            ArgumentBindings(bindings + (parameter to Binding(value, null)))
        }

    class Builder {
        private val bindings = mutableMapOf<ParameterSymbol, Binding>()

        fun put(
            parameter: ParameterSymbol,
            value: Resolution,
            source: ResolvedSource? = null,
        ) {
            bindings[parameter] = Binding(value, source)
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
