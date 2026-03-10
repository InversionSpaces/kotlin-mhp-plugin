package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.models.ScopeId
import org.jetbrains.kotlin.mhp.models.ValueSymbol

data class MHPAccess(
    val symbol: ValueSymbol,
    val scope: CoroutineScope,
    val context: CoroutineContext = CoroutineContext.Current,
    val trace: List<ResolvedSource> = emptyList(),
) {
    fun render(): String {
        val base = "(${symbol.render()}, ${scope.render()}, ${context.render()})"
        if (trace.isEmpty()) return base
        val traceStr = trace.joinToString(" <- ") { it.source.toString() }
        return "$base [$traceStr]"
    }

    fun isInScope(id: ScopeId) = when (scope) {
        is CoroutineScope.Defined -> scope.id == id
        else -> false
    }

    fun replaceCurrentScope(target: CoroutineScope): MHPAccess =
        if (scope == CoroutineScope.Current) copy(scope = target) else this

    fun replaceCurrentContext(target: CoroutineContext): MHPAccess =
        if (context == CoroutineContext.Current) copy(context = target) else this

    fun withInliningSources(sources: Map<ValueSymbol, ResolvedSource>, defaultSource: ResolvedSource): MHPAccess {
        var current: ValueSymbol = symbol
        while (true) {
            val source = sources[current]
            if (source != null) return copy(trace = listOf(source) + trace)
            if (current is ValueSymbol.Property && current.root != null) {
                current = current.root
            } else {
                // Only use defaultSource if no specific source has been recorded yet
                if (trace.isEmpty()) {
                    return copy(trace = listOf(defaultSource))
                }
                return this
            }
        }
    }

    fun reportingSource(): ResolvedSource {
        require(trace.isNotEmpty()) { "MHPAccess trace is empty for ${symbol.render()}" }
        return trace.first()
    }

    companion object {
        fun current(symbol: ValueSymbol) =
            MHPAccess(symbol, CoroutineScope.Current, CoroutineContext.Current)
    }
}
