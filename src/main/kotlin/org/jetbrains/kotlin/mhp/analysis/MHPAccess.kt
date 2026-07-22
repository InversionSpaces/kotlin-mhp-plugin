package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.declarations.FirFile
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
    var reportingSource: ResolvedSource? = null
        private set

    private fun setReportingSource(source: ResolvedSource?): MHPAccess = this.also { it.reportingSource = source }

    private fun preservingReportingSource(f: MHPAccess.() -> MHPAccess): MHPAccess =
        f().setReportingSource(reportingSource)

    fun render(): String {
        val base = "(${symbol.render()}, ${scope.render()}, ${context.render()})"
        if (trace.isEmpty()) return base
        val traceStr = trace.joinToString(" <- ") { it.source.toString() }
        return "$base [$traceStr]"
    }

    fun isInScope(id: ScopeId) =
        when (scope) {
            is CoroutineScope.Defined -> scope.id == id
            else -> false
        }

    fun replaceCurrentScope(target: CoroutineScope): MHPAccess {
        if (scope != CoroutineScope.Current) return this
        val saved = reportingSource
        return preservingReportingSource { copy(scope = target) }
    }

    fun replaceCurrentContext(target: CoroutineContext): MHPAccess {
        if (context != CoroutineContext.Current) return this
        val saved = reportingSource
        return preservingReportingSource { copy(context = target) }
    }

    fun withInliningSources(
        sources: Map<ValueSymbol, ResolvedSource>,
        defaultSource: ResolvedSource,
    ): MHPAccess {
        var current: ValueSymbol = symbol
        while (true) {
            val source = sources[current]
            if (source != null) {
                return copy(
                    trace = listOf(source) + trace,
                ).setReportingSource(source)
            }
            if (current is ValueSymbol.Property && current.root != null) {
                current = current.root
            } else {
                return preservingReportingSource {
                    copy(trace = listOf(defaultSource) + trace)
                }
            }
        }
    }

    fun resolveReportingSource(currentFile: FirFile): ResolvedSource {
        require(trace.isNotEmpty()) { "MHPAccess trace is empty for ${symbol.render()}" }
        if (reportingSource != null && reportingSource?.file == currentFile) {
            return reportingSource!!
        }
        return trace.firstOrNull { it.file == currentFile }
            ?: error("No source in current file ${currentFile.name} for ${symbol.render()}")
    }

    companion object {
        fun current(symbol: ValueSymbol) = MHPAccess(symbol, CoroutineScope.Current, CoroutineContext.Current)
    }
}
