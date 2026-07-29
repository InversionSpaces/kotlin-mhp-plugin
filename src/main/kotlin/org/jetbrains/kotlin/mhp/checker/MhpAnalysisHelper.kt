package org.jetbrains.kotlin.mhp.checker

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.mhp.MhpAnalysisException
import org.jetbrains.kotlin.mhp.MhpDiagnostics.MHP_ANALYSIS_FAILED
import org.jetbrains.kotlin.mhp.MhpDiagnostics.POSSIBLE_DATA_RACE
import org.jetbrains.kotlin.mhp.analysis.MHPAccess
import org.jetbrains.kotlin.mhp.analysis.MHPState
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
import org.jetbrains.kotlin.mhp.visitor.MhpAnalysisVisitor

object MhpAnalysisHelper {
    @OptIn(SymbolInternals::class)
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

        val file = context.containingFileSymbol?.fir
        val source = symbol.source
        val locationInfo =
            if (file == null) {
                null.also {
                    messageCollector.report(
                        CompilerMessageSeverity.LOGGING,
                        "Function $fqName has no containing file",
                    )
                }
            } else if (source == null) {
                null.also {
                    messageCollector.report(
                        CompilerMessageSeverity.LOGGING,
                        "Function $fqName has no source",
                    )
                }
            } else {
                extractLocation(file, source)
            }

        if (body == null) {
            collector.addFunction(
                FunctionInfo(
                    fqName = fqName,
                    location = locationInfo,
                    status = "skipped",
                    skipReason = "no body",
                ),
            )

            return messageCollector.report(
                CompilerMessageSeverity.LOGGING,
                "Function $fqName has no body, skipping",
            )
        }

        val accessBuildingVisitor = AccessBuildingVisitor(context, messageCollector)
        val tree =
            try {
                accessBuildingVisitor.getAccessTree(symbol, body)
            } catch (e: MhpAnalysisException) {
                collector.addFunction(
                    FunctionInfo(
                        fqName = fqName,
                        location = locationInfo,
                        status = "failed",
                        errorKey = e.key,
                        errorDetail = e.detail,
                    ),
                )

                reporter.reportOn(symbol.source, MHP_ANALYSIS_FAILED, e.message ?: e.key)
                return messageCollector.report(
                    CompilerMessageSeverity.WARNING,
                    "MHP analysis failed for $fqName: ${e.message}",
                )
            }

        if (tree == null) {
            collector.addFunction(
                FunctionInfo(
                    fqName = fqName,
                    location = locationInfo,
                    status = "skipped",
                    skipReason = "access tree construction returned null",
                ),
            )
            return messageCollector.report(
                CompilerMessageSeverity.LOGGING,
                "Function $fqName produced null access tree, skipping",
            )
        }

        val mhp =
            try {
                MhpAnalysisVisitor(accessBuildingVisitor).analyze(symbol, tree)
            } catch (e: MhpAnalysisException) {
                collector.addFunction(
                    FunctionInfo(
                        fqName = fqName,
                        location = locationInfo,
                        status = "failed",
                        errorKey = e.key,
                        errorDetail = e.detail,
                    ),
                )

                reporter.reportOn(symbol.source, MHP_ANALYSIS_FAILED, e.message ?: e.key)
                return messageCollector.report(
                    CompilerMessageSeverity.WARNING,
                    "MHP analysis failed for $fqName: ${e.message}",
                )
            }
        val racePairs = filterRacePairs(mhp)

        if (file != null) {
            reportDiagnostics(racePairs, file)
        } else {
            messageCollector.report(
                CompilerMessageSeverity.WARNING,
                "Function $fqName has no containing file, skipping diagnostics",
            )
        }

        collector.addFunction(
            FunctionInfo(
                fqName = fqName,
                location = locationInfo,
                status = "analyzed",
                findings = collectFindings(racePairs, file),
                accessTree = tree.render(),
            ),
        )
    }

    private fun filterRacePairs(state: MHPState): List<Pair<MHPAccess, MHPAccess>> =
        state.mhp.filter { (left, right) ->
            // left.scope == right.scope &&
            left.symbol == right.symbol &&
                contextsCanRace(left.context, right.context)
        }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun reportDiagnostics(
        racePairs: List<Pair<MHPAccess, MHPAccess>>,
        currentFile: FirFile,
    ) {
        racePairs.forEach { (left, right) ->
            reporter.reportOn(
                left.resolveReportingSource(currentFile).source,
                POSSIBLE_DATA_RACE,
                left.symbol.name,
                "accessed in ${left.context.render()}",
            )
            reporter.reportOn(
                right.resolveReportingSource(currentFile).source,
                POSSIBLE_DATA_RACE,
                right.symbol.name,
                "accessed in ${right.context.render()}",
            )
        }
    }

    private fun collectFindings(
        racePairs: List<Pair<MHPAccess, MHPAccess>>,
        currentFile: FirFile?,
    ): List<MhpFinding> =
        racePairs.map { (left, right) ->
            MhpFinding(
                ruleId = "POSSIBLE_DATA_RACE",
                severity = "warning",
                variable =
                    VariableInfo(
                        accessPath = left.symbol.render(),
                        fqNames = left.symbol.fqNames(),
                    ),
                first = buildAccessInfo(left, currentFile),
                second = buildAccessInfo(right, currentFile),
            )
        }

    private fun buildAccessInfo(
        access: MHPAccess,
        currentFile: FirFile?,
    ): AccessInfo {
        val location =
            if (currentFile != null) {
                access.resolveReportingSource(currentFile).extractLocation()
            } else {
                access.trace.first().extractLocation()
            }
        return AccessInfo(
            message = access.context.render(),
            location = location,
            trace = access.trace.map { TraceEntry(location = it.extractLocation()) },
            scope = access.scope.render(),
            context = access.context.render(),
        )
    }

    private fun ResolvedSource.extractLocation(): LocationInfo = extractLocation(file, source)

    private fun extractLocation(
        file: FirFile,
        source: KtSourceElement,
    ): LocationInfo {
        val path = file.sourceFile?.path ?: file.sourceFile?.name ?: "<unknown>"
        val linesMapping = file.sourceFileLinesMapping
        val (startLine, startCol) = linesMapping?.getLineAndColumnByOffset(source.startOffset) ?: (0 to 0)
        val (endLine, endCol) = linesMapping?.getLineAndColumnByOffset(source.endOffset) ?: (0 to 0)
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
