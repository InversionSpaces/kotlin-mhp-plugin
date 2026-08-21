package org.jetbrains.kotlin.mhp.models

data class Instantiation(
    val tokens: List<Token>,
) {
    fun prependToken(token: Token): Instantiation = Instantiation(listOf(token) + tokens)

    companion object {
        val root: Instantiation = Instantiation(emptyList())
    }
}
