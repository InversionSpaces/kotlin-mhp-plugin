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

    fun render(): String = when (this) {
        is Current -> "Current"
        is Defined -> "Defined(${id.fileName}:${id.line}:${id.column})"
        is ReceiverScope -> "ReceiverScope"
        is ParameterScope -> "ParameterScope"
    }
}
