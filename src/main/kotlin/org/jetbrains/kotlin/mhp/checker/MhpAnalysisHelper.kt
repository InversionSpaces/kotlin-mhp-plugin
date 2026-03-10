package org.jetbrains.kotlin.mhp.checker

import org.jetbrains.kotlin.mhp.MhpAnalysisException
import org.jetbrains.kotlin.mhp.MhpDiagnostics.MHP_ANALYSIS_FAILED
import org.jetbrains.kotlin.mhp.MhpDiagnostics.POSSIBLE_DATA_RACE
import org.jetbrains.kotlin.mhp.analysis.MHPAccess
import org.jetbrains.kotlin.mhp.analysis.MHPState
import org.jetbrains.kotlin.mhp.analysis.mhpAnalyze
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.report.AccessInfo
import org.jetbrains.kotlin.mhp.report.FunctionInfo
import org.jetbrains.kotlin.mhp.report.LocationInfo
import org.jetbrains.kotlin.mhp.report.MhpFinding
import org.jetbrains.kotlin.mhp.report.TraceEntry
import org.jetbrains.kotlin.mhp.report.VariableInfo
import org.jetbrains.kotlin.mhp.services.mhpFindingsCollector
import org.jetbrains.kotlin.mhp.visitor.AccessBuildingVisitor
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol

object MhpAnalysisHelper {
    context(
        context: CheckerContext,
        reporter: DiagnosticReporter,
        messageCollector: MessageCollector
    )
    fun checkFunction(
        symbol: FirFunctionSymbol<*>,
        body: FirBlock?,
    ) {
        val fqName = symbol.callableId.toString()
        val collector = context.session.mhpFindingsCollector

        if (body == null) {
            collector.addFunction(FunctionInfo(fqName = fqName, status = "skipped", skipReason = "no body"))

            return messageCollector.report(
                CompilerMessageSeverity.LOGGING,
                "Function $fqName has no body, skipping",
            )
        }

        val tree = try {
            val visitor = AccessBuildingVisitor(context, messageCollector)
            visitor.getAccessTree(symbol, body)
        } catch (e: MhpAnalysisException) {
            collector.addFunction(FunctionInfo(fqName = fqName, status = "failed", errorKey = e.key, errorDetail = e.detail))

            reporter.reportOn(symbol.source, MHP_ANALYSIS_FAILED, e.message ?: e.key)
            return messageCollector.report(
                CompilerMessageSeverity.WARNING,
                "MHP analysis failed for $fqName: ${e.message}",
            )
        }

        if (tree == null) {
            collector.addFunction(FunctionInfo(
                fqName = fqName,
                status = "skipped",
                skipReason = "access tree construction returned null")
            )
            return messageCollector.report(
                CompilerMessageSeverity.LOGGING,
                "Function $fqName produced null access tree, skipping",
            )
        }

        val mhp = tree.mhpAnalyze()
        val racePairs = filterRacePairs(mhp)

        reportDiagnostics(racePairs)

        collector.addFunction(
            FunctionInfo(
                fqName = fqName,
                status = "analyzed",
                findings = collectFindings(racePairs),
                accessTree = tree.render(),
            ),
        )
    }

    private fun filterRacePairs(state: MHPState): List<Pair<MHPAccess, MHPAccess>> {
        return state.mhp.filter { (left, right) ->
            left.scope == right.scope &&
                    left.symbol == right.symbol &&
                    contextsCanRace(left.context, right.context)
        }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun reportDiagnostics(racePairs: List<Pair<MHPAccess, MHPAccess>>) {
        racePairs.forEach { (left, right) ->
            reporter.reportOn(
                left.reportingSource().source,
                POSSIBLE_DATA_RACE,
                left.symbol.name,
                "accessed in ${left.context.render()}",
            )
            reporter.reportOn(
                right.reportingSource().source,
                POSSIBLE_DATA_RACE,
                right.symbol.name,
                "accessed in ${right.context.render()}",
            )
        }
    }

    private fun collectFindings(racePairs: List<Pair<MHPAccess, MHPAccess>>): List<MhpFinding> {
        return racePairs.map { (left, right) ->
                MhpFinding(
                    ruleId = "POSSIBLE_DATA_RACE",
                    severity = "warning",
                    variable = VariableInfo(
                        accessPath = left.symbol.render(),
                        fqNames = left.symbol.fqNames(),
                    ),
                    first = buildAccessInfo(left),
                    second = buildAccessInfo(right),
                )
            }
    }

    private fun buildAccessInfo(access: MHPAccess): AccessInfo {
        val location = extractLocation(access.reportingSource())
        return AccessInfo(
            message = access.context.render(),
            location = location,
            trace = access.trace.map { TraceEntry(description = it.source.toString(), location = extractLocation(it)) },
            scope = access.scope.render(),
            context = access.context.render(),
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


    private fun contextsCanRace(
        left: CoroutineContext,
        right: CoroutineContext,
    ): Boolean = true // TODO
}
