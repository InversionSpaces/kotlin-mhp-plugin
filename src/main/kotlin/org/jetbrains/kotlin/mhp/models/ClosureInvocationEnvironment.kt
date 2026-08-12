package org.jetbrains.kotlin.mhp.models

class ClosureInvocationEnvironment private constructor(
    private val frame: ArgumentBindings,
    private val parent: ResolutionEnvironment,
) : ResolutionEnvironment {
    override fun bindingOrNull(symbol: ValueSymbol): BoundResolution<Resolution>? =
        frame.bindingOrNull(symbol) ?: parent.bindingOrNull(symbol)

    companion object {
        fun enter(
            bindings: ArgumentBindings,
            parent: ResolutionEnvironment,
        ): ClosureInvocationEnvironment = ClosureInvocationEnvironment(bindings, parent)
    }
}

fun ResolutionEnvironment.enter(bindings: ArgumentBindings): ClosureInvocationEnvironment =
    ClosureInvocationEnvironment.enter(bindings, this)
