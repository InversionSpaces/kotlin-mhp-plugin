package org.jetbrains.kotlin.mhp.models

sealed interface Token {
    data class CallSite(
        val call: Location,
    ) : Token

    data class Iteration(
        val loop: Location,
        val index: Int,
    ) : Token
}
