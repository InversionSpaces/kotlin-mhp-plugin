package org.jetbrains.kotlin.mhp.models

sealed interface Token {
    data class CallSite(val location: Location) : Token

    data class Iteration(val loop: Location, val index: Int) : Token

    fun render(): String =
        when (this) {
            is CallSite -> "$location"
            is Iteration -> "$loop[$index]"
        }
}
