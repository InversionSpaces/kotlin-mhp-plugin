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
import org.jetbrains.kotlin.mhp.analysis.AccessTrace
import org.jetbrains.kotlin.mhp.analysis.BindingStep
import org.jetbrains.kotlin.mhp.analysis.TraceStep
import org.jetbrains.kotlin.mhp.analysis.TraceStep.Execution
import org.jetbrains.kotlin.mhp.analysis.TrackedAccess
import org.jetbrains.kotlin.mhp.analysis.canRaceWith
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.report.AccessInfo
import org.jetbrains.kotlin.mhp.report.FunctionInfo
import org.jetbrains.kotlin.mhp.report.LocationInfo
import org.jetbrains.kotlin.mhp.report.MhpFinding
import org.jetbrains.kotlin.mhp.report.TraceEntry
import org.jetbrains.kotlin.mhp.report.VariableInfo
import org.jetbrains.kotlin.mhp.services.mhpFindingsCollector
import org.jetbrains.kotlin.mhp.visitor.AccessBuildingVisitor
import org.jetbrains.kotlin.mhp.visitor.AnalysisVisitor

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
        val locationInfo = if (file == null) {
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
        val analysisVisitor = AnalysisVisitor(context, accessBuildingVisitor)
        val (tree, analysisState) =
            try {
                val tree = accessBuildingVisitor.getAccessTree(symbol, body)
                tree to analysisVisitor.analyze(symbol, tree)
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
        val racePairs = analysisState.mhp.expand { left, right ->
            left.canRaceWith(right, context.session)
        }

        if (file != null) {
            reportDiagnostics(racePairs)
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
                findings = collectFindings(racePairs),
                accessTree = tree.render(),
            ),
        )
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun reportDiagnostics(racePairs: Set<Pair<TrackedAccess<*>, TrackedAccess<*>>>) {
        racePairs.filter { it.shouldReport() }.forEach { (left, right) ->
            reportDiagnostic(left)
            reportDiagnostic(right)
        }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun reportDiagnostic(access: TrackedAccess<*>) {
        reporter.reportOn(
            access.reportingLocation().source,
            POSSIBLE_DATA_RACE,
            access.symbol.name,
            "${access.type.name} access in ${access.context.render()}",
        )
    }

    // TODO: Understand if this predicate is right
    private fun Pair<TrackedAccess<*>, TrackedAccess<*>>.shouldReport(): Boolean {
        val sharedPath = first.trace.path
            .zip(second.trace.path)
            .takeWhile { (left, right) -> left.execution == right.execution }

        if (sharedPath.size == first.trace.path.size &&
            sharedPath.size == second.trace.path.size
        ) {
            return true
        }

        for ((left, right) in sharedPath) {
            val call = left.execution as? Execution.FunctionCall ?: continue
            val leftExecutesClosure = first.trace.executesClosurePassedAt(call)
            val rightExecutesClosure = second.trace.executesClosurePassedAt(call)
            if (leftExecutesClosure && rightExecutesClosure) continue

            val leftBinding = left.binding as? BindingStep.FunctionArgument ?: return true
            val rightBinding = right.binding as? BindingStep.FunctionArgument ?: return true
            return leftBinding.parameter != rightBinding.parameter ||
                leftExecutesClosure ||
                rightExecutesClosure
        }

        return true
    }

    private fun AccessTrace.executesClosurePassedAt(call: Execution.FunctionCall): Boolean =
        path.any { step ->
            val closurePath = when (val execution = step.execution) {
                is Execution.LambdaExpansion -> execution.closurePath
                is Execution.ConservativelyExecutedClosure -> execution.closurePath
                is Execution.FunctionCall -> return@any false
            }
            closurePath.any { closureStep ->
                closureStep.execution == call && closureStep.binding is BindingStep.FunctionArgument
            }
        }

    private fun collectFindings(racePairs: Set<Pair<TrackedAccess<*>, TrackedAccess<*>>>): List<MhpFinding> =
        racePairs.map { (left, right) ->
            MhpFinding(
                ruleId = "POSSIBLE_DATA_RACE",
                severity = "warning",
                variable =
                    VariableInfo(
                        accessPath = left.symbol.render(),
                        fqNames = left.symbol.fqNames(),
                    ),
                first = buildAccessInfo(left),
                second = buildAccessInfo(right),
            )
        }

    private fun buildAccessInfo(access: TrackedAccess<*>): AccessInfo =
        AccessInfo(
            type = access.type,
            message = "${access.type.name} access in ${access.context.render()}",
            location = access.reportingLocation().extractLocation(),
            trace = access.trace.renderTrace(),
            scope = access.scope.render(),
            context = access.context.render(),
        )

    private fun AccessTrace.renderTrace(): List<TraceEntry> =
        path.map { step ->
            TraceEntry(
                message = step.message(),
                location = (step.binding?.location ?: step.execution.location)?.extractLocation(),
            )
        } + TraceEntry(message = "access:shared", location = location?.extractLocation())

    private fun TraceStep.message(): String =
        when (val execution = execution) {
            is Execution.FunctionCall ->
                binding?.let { binding ->
                    "bind:${binding.parameter.render()}@${execution.callSite.callee.callableId}"
                } ?: "call:${execution.callSite.callee.callableId}"

            is Execution.LambdaExpansion ->
                binding?.let { binding -> "bind-lambda:${binding.parameter.render()}" }
                    ?: "invoke:lambda"

            is Execution.ConservativelyExecutedClosure -> "execute:lambda-conservative"
        }

    private fun Location.Source.extractLocation(): LocationInfo = extractLocation(file, source)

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
}
