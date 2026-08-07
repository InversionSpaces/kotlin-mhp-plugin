package org.jetbrains.kotlin.mhp.models

data class Instantiation(val tokens: List<Token>) {
    fun prepend(token: Token): Instantiation = Instantiation(listOf(token) + tokens)

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): Instantiation {
        val target = Token.Iteration(loop, from)
        val index = tokens.indexOf(target)
        if (index < 0) return this
        return Instantiation(tokens.toMutableList().apply { set(index, Token.Iteration(loop, to)) })
    }

    companion object {
        val root: Instantiation = Instantiation(emptyList())
    }
}
