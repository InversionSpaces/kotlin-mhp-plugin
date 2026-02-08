package org.example.mhp.analysis

import org.example.mhp.models.CoroutineContext
import org.example.mhp.models.CoroutineScope
import org.example.mhp.models.ScopeId
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol

data class MHPAccess(
    val symbol: FirCallableSymbol<*>,
    val scope: CoroutineScope,
    val context: CoroutineContext = CoroutineContext.Current,
) {
    fun render(): String = "(${symbol.callableId}, ${scope.render()}, ${context.render()})"

    fun isInScope(id: ScopeId) = when (scope) {
        is CoroutineScope.Defined -> scope.id == id
        else -> false
    }

    fun replaceCurrentScope(target: CoroutineScope): MHPAccess =
        if (scope == CoroutineScope.Current) copy(scope = target) else this

    fun replaceCurrentContext(target: CoroutineContext): MHPAccess =
        if (context == CoroutineContext.Current) copy(context = target) else this

    companion object {
        fun current(symbol: FirCallableSymbol<*>) =
            MHPAccess(symbol, CoroutineScope.Current, CoroutineContext.Current)
    }
}