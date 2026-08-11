package org.jetbrains.kotlin.mhp.models

/**
 * A stack of [ArgumentBindings] frames. References and closures form two independent
 * namespaces: a lookup skips frames binding the symbol to the other kind rather than
 * stopping there.
 */
class AnalysisScope private constructor(
    private val frame: ArgumentBindings,
    private val parent: AnalysisScope?,
) : ReferenceResolver {
    override fun referenceOrNull(symbol: ValueSymbol): Resolution.Value? =
        frame.referenceOrNull(symbol) ?: parent?.referenceOrNull(symbol)

    fun closureOrNull(symbol: ValueSymbol): Resolution.Closure? =
        frame.closureOrNull(symbol) ?: parent?.closureOrNull(symbol)

    fun closureOrNull(value: ArgumentValue): Resolution.Closure? =
        when (value) {
            is ArgumentValue.Tree -> Resolution.Closure(value.tree, value.parameters, this)

            is ArgumentValue.Value -> when (val instance = value.instance) {
                is ValueInstance.Uninstantiated -> closureOrNull(instance.symbol)
                is ValueInstance.Instantiated -> null
            }

            is ArgumentValue.Irrelevant,
            is ArgumentValue.Unhandled,
                -> null
        }

    fun resolve(value: ArgumentValue): Resolution = closureOrNull(value) ?: dereference(value)

    fun resolve(arguments: CallArgumentMapping): ArgumentBindings =
        buildArgumentBindings {
            arguments.entries().forEach { (parameter, argument) ->
                put(parameter, resolve(argument.value), argument.source)
            }
        }

    val hasClosures: Boolean
        get() = frame.hasClosures || parent?.hasClosures == true

    fun enter(bindings: ArgumentBindings): AnalysisScope = AnalysisScope(bindings, this)

    companion object {
        fun root(): AnalysisScope = AnalysisScope(ArgumentBindings.empty, null)
    }
}
