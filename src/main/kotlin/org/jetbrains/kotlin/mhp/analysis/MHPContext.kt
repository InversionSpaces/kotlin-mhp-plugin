package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.ValueSymbol

sealed interface MHPContext {
    val origin: CoroutineContext?

    data class Stable(
        override val origin: CoroutineContext,
    ) : MHPContext

    data object Unknown : MHPContext {
        override val origin: CoroutineContext? = null
    }

    fun mapOriginOrUnknown(transform: (CoroutineContext) -> CoroutineContext?): MHPContext =
        when (this) {
            is Stable -> stableOrUnknown(transform(origin))
            Unknown -> Unknown
        }

    fun render(): String =
        when (this) {
            is Stable -> origin.render()
            Unknown -> "<unknown context>"
        }

    companion object {
        val current: Stable = Stable(CoroutineContext.Current)

        fun stable(origin: CoroutineContext): Stable =
            if (origin == CoroutineContext.Current) current else Stable(origin)

        fun stableReference(symbol: ValueSymbol): Stable = stable(CoroutineContext.Reference(symbol))

        fun stableOrUnknown(origin: CoroutineContext?): MHPContext = origin?.let(::stable) ?: Unknown
    }
}
