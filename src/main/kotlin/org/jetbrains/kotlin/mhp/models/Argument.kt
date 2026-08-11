package org.jetbrains.kotlin.mhp.models

data class Argument(
    val value: ArgumentValue,
    val source: ResolvedSource? = null,
) {
    companion object {
        val unhandled: Argument = Argument(ArgumentValue.Unhandled)
    }
}
