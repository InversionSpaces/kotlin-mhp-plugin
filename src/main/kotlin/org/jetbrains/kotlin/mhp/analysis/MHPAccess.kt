package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.AnalysisScope
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.models.ScopeId
import org.jetbrains.kotlin.mhp.models.ValueSymbol

data class MHPAccess(
    val symbol: ValueSymbol,
    val type: AccessType,
    val scope: CoroutineScope,
    val context: CoroutineContext = CoroutineContext.Current,
    val trace: List<ResolvedSource> = emptyList(),
) {
    var reportingSource: ResolvedSource? = null
        private set

    fun isInScope(id: ScopeId) =
        when (scope) {
            is CoroutineScope.Defined -> scope.id == id
            else -> false
        }

    fun replaceCurrentScope(target: CoroutineScope): MHPAccess {
        if (scope != CoroutineScope.Current) return this
        return preserveReportingSource {
            copy(scope = target)
        }
    }

    fun replaceCurrentContext(target: CoroutineContext): MHPAccess {
        if (context != CoroutineContext.Current) return this
        return preserveReportingSource {
            copy(context = target)
        }
    }

    fun replaceContext(target: CoroutineContext): MHPAccess =
        preserveReportingSource {
            copy(context = target)
        }

    fun substitute(analysisScope: AnalysisScope): MHPAccess? {
        val resolvedSymbol = when (val value = analysisScope.resolve(symbol).value) {
            is ArgumentValue.Reference -> value.toMHPAccess(type)?.symbol ?: return null
            is ArgumentValue.Irrelevant,
            is ArgumentValue.Context,
            is ArgumentValue.Scope,
            is ArgumentValue.Unhandled,
            -> return null
            is ArgumentValue.Tree ->
                error("MHP access ${symbol.render()} resolved to a tree")
        }

        return preserveReportingSource {
            copy(
                symbol = resolvedSymbol,
                scope = analysisScope.resolve(scope),
                context = analysisScope.resolve(context),
            )
        }
    }

    fun withInliningSources(
        sources: Map<ValueSymbol, ResolvedSource>,
        defaultSource: ResolvedSource,
    ): MHPAccess {
        var current: ValueSymbol = symbol
        while (true) {
            val source = sources[current]
            if (source != null) {
                return copy(trace = listOf(source) + trace).also {
                    it.reportingSource = source
                }
            }
            if (current is ValueSymbol.Property && current.root != null) {
                current = current.root
            } else {
                return preserveReportingSource {
                    copy(trace = listOf(defaultSource) + trace)
                }
            }
        }
    }

    fun resolveReportingSource(currentFile: FirFile): ResolvedSource {
        require(trace.isNotEmpty()) { "MHPAccess trace is empty for ${symbol.render()}" }
        val reporting = reportingSource
        if (reporting?.file == currentFile) {
            return reporting
        }
        return trace.firstOrNull { it.file == currentFile }
            ?: error("No source in current file ${currentFile.name} for ${symbol.render()}")
    }

    private fun preserveReportingSource(f: MHPAccess.() -> MHPAccess): MHPAccess =
        f().also { it.reportingSource = reportingSource }

    companion object {
        fun current(
            symbol: ValueSymbol,
            type: AccessType,
        ) = MHPAccess(symbol, type, CoroutineScope.Current, CoroutineContext.Current)
    }
}
