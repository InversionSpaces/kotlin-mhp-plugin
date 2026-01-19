package org.example.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

data class UsageTreeTemplate(
    val tree: UsageTree,
    val receiverScopes: Map<FirValueParameterSymbol, CoroutineScope>,
) {
    fun replaceReceiverScope(
        symbol: FirReceiverParameterSymbol,
        replacement: CoroutineScope
    ): UsageTreeTemplate = copy(
        tree = tree.replaceReceiverScope(symbol, replacement),
        receiverScopes = receiverScopes.mapValues { (_, scope) ->
            scope.replaceReceiverScope(symbol, replacement)
        }
    )
}
