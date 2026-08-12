package org.jetbrains.kotlin.mhp.models

data class Instantiation(
    val tokens: List<Token>,
) {
    fun prependToken(token: Token): Instantiation = Instantiation(listOf(token) + tokens)

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): Instantiation {
        val target = Token.Iteration(loop, from)
        if (target !in tokens) return this
        return Instantiation(tokens.map { if (it == target) Token.Iteration(loop, to) else it })
    }

    companion object {
        val root: Instantiation = Instantiation(emptyList())
    }
}
