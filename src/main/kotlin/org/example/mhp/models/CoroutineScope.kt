package org.example.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

sealed interface CoroutineScope {
    object Current : CoroutineScope
    data class Defined(val id: ScopeId) : CoroutineScope
    data class ReceiverScope(val symbol: FirReceiverParameterSymbol) : CoroutineScope
    data class ParameterScope(val symbol: FirValueParameterSymbol) : CoroutineScope

    fun replaceReceiverScope(target: FirReceiverParameterSymbol, replacement: CoroutineScope): CoroutineScope =
        if (this is ReceiverScope && symbol == target) replacement else this

    fun prependScopeId(fileName: String, line: Int, column: Int): CoroutineScope = when (this) {
        is Defined -> Defined(id.prepend(fileName, line, column))
        else -> this
    }

    fun render(): String = when (this) {
        is Current -> "Current"
        is Defined -> "Defined(${renderScopeId(id)})"
        is ReceiverScope -> "ReceiverScope"
        is ParameterScope -> "ParameterScope"
    }
}

private fun renderScopeId(id: ScopeId): String {
    val current = "${id.fileName}:${id.line}:${id.column}"
    return if (id.child != null) "$current -> ${renderScopeId(id.child)}" else current
}
