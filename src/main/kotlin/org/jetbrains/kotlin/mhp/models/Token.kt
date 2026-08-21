package org.jetbrains.kotlin.mhp.models

sealed interface LoopIteration {
    data object IRRELEVANT : LoopIteration

    data object ONE : LoopIteration

    data object ANOTHER : LoopIteration
}

sealed interface Token {
    data class CallSite(
        val call: Location,
    ) : Token

    data class Iteration(
        val loop: Location,
        val iteration: LoopIteration,
    ) : Token
}
