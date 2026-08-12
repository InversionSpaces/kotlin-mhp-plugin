package org.jetbrains.kotlin.mhp.models

class ClosureInvocationEnvironment private constructor(
    private val frame: ArgumentBindings,
    private val parent: ResolutionEnvironment,
) : ResolutionEnvironment {
    override val hasClosures: Boolean get() = frame.hasClosures || parent.hasClosures

    override fun referenceOrNull(symbol: ValueSymbol): Resolution.Value? =
        frame.referenceOrNull(symbol) ?: parent.referenceOrNull(symbol)

    override fun closureOrNull(symbol: ValueSymbol): Resolution.Closure? =
        frame.closureOrNull(symbol) ?: parent.closureOrNull(symbol)

    companion object {
        fun enter(
            bindings: ArgumentBindings,
            parent: ResolutionEnvironment,
        ): ClosureInvocationEnvironment = ClosureInvocationEnvironment(bindings, parent)
    }
}

fun ResolutionEnvironment.enter(bindings: ArgumentBindings): ClosureInvocationEnvironment =
    ClosureInvocationEnvironment.enter(bindings, this)
