package org.jetbrains.kotlin.mhp.models

data class LocatedValue(
    val value: ArgumentValue,
    val location: Location.Source? = null,
) {
    companion object {
        val unhandled: LocatedValue = LocatedValue(ArgumentValue.Unhandled)
    }
}
