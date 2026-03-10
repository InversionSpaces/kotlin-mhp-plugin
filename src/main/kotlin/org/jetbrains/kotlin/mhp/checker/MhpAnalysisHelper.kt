package org.jetbrains.kotlin.mhp.checker

import org.jetbrains.kotlin.mhp.MhpAnalysisException
import org.jetbrains.kotlin.mhp.MhpDiagnostics.MHP_ANALYSIS_FAILED
import org.jetbrains.kotlin.mhp.MhpDiagnostics.POSSIBLE_DATA_RACE
import org.jetbrains.kotlin.mhp.analysis.MHPAccess
import org.jetbrains.kotlin.mhp.analysis.mhpAnalyze
import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.report.AccessInfo
import org.jetbrains.kotlin.mhp.report.ContextInfo
import org.jetbrains.kotlin.mhp.report.LocationInfo
import org.jetbrains.kotlin.mhp.report.MhpFinding
import org.jetbrains.kotlin.mhp.report.ScopeInfo
import org.jetbrains.kotlin.mhp.report.TraceEntry
import org.jetbrains.kotlin.mhp.report.VariableInfo
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.services.mhpFindingsCollector
import org.jetbrains.kotlin.mhp.visitor.AccessBuildingVisitor
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.closestNonLocal
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.packageFqName
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.mhp.analysis.MHPState
import org.jetbrains.kotlin.mhp.report.MhpFindingsCollector

object MhpAnalysisHelper {
    context(
        context: CheckerContext,
        reporter: DiagnosticReporter,
        messageCollector: MessageCollector
    )
    fun checkFunction(
        symbol: FirFunctionSymbol<*>,
        body: FirBlock?,
        fqName: String,
    ) {
        val tree = getAccessTree(symbol, body, fqName) ?: return
        val mhp = tree.mhpAnalyze()

        reportFindings(mhp, fqName)
    }

    context(
        context: CheckerContext,
        reporter: DiagnosticReporter,
        messageCollector: MessageCollector
    )
    fun getAccessTree(
        symbol: FirFunctionSymbol<*>,
        body: FirBlock?,
        fqName: String,
    ): AccessTree? {
        val collector = context.session.mhpFindingsCollector

        if (body == null) {
            collector.addFunctionSkipped(fqName, "no body")
            messageCollector.report(
                CompilerMessageSeverity.LOGGING,
                "Function $fqName has no body, skipping"
            )

            return null
        }

        try {
            val visitor = AccessBuildingVisitor(context, messageCollector)
            val tree = visitor.getAccessTree(symbol, body)

            if (tree == null) {
                collector.addFunctionSkipped(fqName, "access tree construction returned null")
            } else {
                collector.addFunctionAnalyzed(fqName, tree.render())
            }

            return tree
        } catch (e: MhpAnalysisException) {
            collector.addFunctionFailed(fqName, e.key, e.detail)

            if (symbol.source != null) {
                reporter.reportOn(symbol.source, MHP_ANALYSIS_FAILED, e.message ?: e.key)
            } else {
                messageCollector.report(
                    CompilerMessageSeverity.WARNING,
                    "MHP analysis failed for $fqName: ${e.message}",
                )
            }

            return null
        }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    fun reportFindings(
        state: MHPState,
        fqName: String,
    ) {
        val results = state.mhp.filter { (left, right) ->
            left.scope == right.scope &&
                    left.symbol == right.symbol &&
                    contextsCanRace(left.context, right.context)
        }

        results.forEach { (left, right) ->
            reporter.reportOn(
                left.reportingSource().source,
                POSSIBLE_DATA_RACE,
                left.symbol.name,
                left.context.describe(),
            )
            reporter.reportOn(
                right.reportingSource().source,
                POSSIBLE_DATA_RACE,
                right.symbol.name,
                right.context.describe(),
            )

            collectFinding(fqName, left, right)
        }
    }

    @OptIn(SymbolInternals::class)
    context(context: CheckerContext)
    private fun collectFinding(functionFqName: String, left: MHPAccess, right: MHPAccess) {
        val finding = MhpFinding(
            ruleId = "POSSIBLE_DATA_RACE",
            severity = "warning",
            variable = VariableInfo(
                accessPath = left.symbol.render(),
                fqNames = left.symbol.fqNames(),
            ),
            functionFqName = functionFqName,
            first = buildAccessInfo(left),
            second = buildAccessInfo(right),
        )
        context.session.mhpFindingsCollector.addFinding(finding)
    }

    @OptIn(SymbolInternals::class)
    context(context: CheckerContext)
    private fun buildAccessInfo(access: MHPAccess): AccessInfo {
        val location = extractLocation(access.reportingSource())
        return AccessInfo(
            message = "Possible data race on '${access.symbol.name}': ${access.context.describe()}",
            location = location,
            trace = access.trace.map { TraceEntry(description = it.source.toString(), location = extractLocation(it)) },
            scope = buildScopeInfo(access.scope),
            context = buildContextInfo(access.context),
        )
    }

    private fun extractLocation(resolved: ResolvedSource): LocationInfo {
        val file = resolved.file
        val path = file.sourceFile?.path ?: file.sourceFile?.name ?: "<unknown>"
        val linesMapping = file.sourceFileLinesMapping
        val (startLine, startCol) = linesMapping?.getLineAndColumnByOffset(resolved.source.startOffset) ?: (0 to 0)
        val (endLine, endCol) = linesMapping?.getLineAndColumnByOffset(resolved.source.endOffset) ?: (0 to 0)
        return LocationInfo(
            file = path,
            startLine = startLine + 1,
            startColumn = startCol + 1,
            endLine = endLine + 1,
            endColumn = endCol + 1,
        )
    }

    private fun buildScopeInfo(scope: CoroutineScope): ScopeInfo {
        val kind = when (scope) {
            is CoroutineScope.Current -> "current"
            is CoroutineScope.Defined -> "defined"
            is CoroutineScope.Reference -> "reference"
            is CoroutineScope.Unknown -> "unknown"
        }
        return ScopeInfo(kind = kind, rendered = scope.render())
    }

    private fun buildContextInfo(ctx: CoroutineContext): ContextInfo {
        val kind = when (ctx) {
            is CoroutineContext.Current -> "current"
            is CoroutineContext.Reference -> "reference"
            is CoroutineContext.Unknown -> "unknown"
        }
        return ContextInfo(kind = kind, rendered = ctx.describe())
    }

    private fun contextsCanRace(
        left: CoroutineContext,
        right: CoroutineContext,
    ): Boolean = true // TODO
}
