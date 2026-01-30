package org.example.mhp.models

sealed interface CoroutineScope {
    object Current : CoroutineScope
    data class Defined(val id: ScopeId) : CoroutineScope
    data class Parameter(val symbol: ParameterSymbol) : CoroutineScope

    fun prependScopeId(fileName: String, line: Int, column: Int): CoroutineScope = when (this) {
        is Defined -> Defined(id.prepend(fileName, line, column))
        else -> this
    }

    fun render(): String = when (this) {
        is Current -> "Current"
        is Defined -> "Defined(${id.render()})"
        is Parameter -> "Parameter(${symbol.render()})"
    }
}
