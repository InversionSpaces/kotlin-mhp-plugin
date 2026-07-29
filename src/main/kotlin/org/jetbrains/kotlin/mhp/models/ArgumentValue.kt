package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirThisOwnerSymbol

sealed interface ArgumentValue {
    val isTree: Boolean

    class Reference(
        val symbol: ValueSymbol,
    ) : ArgumentValue {
        override val isTree: Boolean get() = false
    }

    class Scope(
        val scope: ScopeId,
    ) : ArgumentValue {
        override val isTree: Boolean get() = false
    }

    class Tree(
        val tree: AccessTree,
        val args: List<ValueSymbol>,
    ) : ArgumentValue {
        override val isTree: Boolean get() = true
    }

    object Irrelevant : ArgumentValue {
        override val isTree: Boolean get() = false
    }

    object Unhandled : ArgumentValue {
        override val isTree: Boolean get() = false
    }

    fun render(): String =
        when (this) {
            is Reference -> symbol.render()
            is Scope -> scope.render()
            is Tree -> tree.render()
            Irrelevant -> "(*)"
            Unhandled -> "(?)"
        }

    companion object {
        fun fromSymbol(symbol: FirThisOwnerSymbol<*>?): ArgumentValue? =
            ValueSymbol.fromSymbol(symbol)?.let { Reference(it) }
    }
}
