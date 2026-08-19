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

        messageCollector.report(
            CompilerMessageSeverity.INFO,
            "Analyzing function $fqName",
        )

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
        if (file == null) {
            messageCollector.report(
                CompilerMessageSeverity.WARNING,
                "Function $fqName has no containing file, skipping diagnostics",
            )
        }

        messageCollector.report(
            CompilerMessageSeverity.WARNING,
            "Function $fqName has ${analysisState.mhp.size} MHP facts to check",
        )

        val findings = analysisState.mhp
            .asSequence()
            .filter { fact -> fact.left.canRaceWith(fact.right, context.session) }
            .flatMap { fact ->
                fact.alternatives
                    .filter { (l, r) -> shouldReport(l, r) }
                    .map { (leftTrace, rightTrace) ->
                        TrackedAccess(fact.left, leftTrace) to TrackedAccess(fact.right, rightTrace)
                    }
            }.distinct()
            .map { (left, right) ->
                if (file != null) {
                    reportDiagnostic(left)
                    reportDiagnostic(right)
                }
                buildFinding(left, right)
            }.toList()

        collector.addFunction(
            FunctionInfo(
                fqName = fqName,
                location = locationInfo,
                status = "analyzed",
                findings = findings,
                accessTree = tree.render(),
            ),
        )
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
    private fun shouldReport(
        first: AccessTrace,
        second: AccessTrace,
    ): Boolean {
        val sharedPath = first.path
            .zip(second.path)
            .takeWhile { (left, right) -> left.execution == right.execution }

        if (sharedPath.size == first.path.size &&
            sharedPath.size == second.path.size
        ) {
            return true
        }

        for ((left, right) in sharedPath) {
            val call = left.execution as? Execution.FunctionCall ?: continue
            val leftExecutesClosure = first.executesClosurePassedAt(call)
            val rightExecutesClosure = second.executesClosurePassedAt(call)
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

    context(context: CheckerContext)
    private fun buildFinding(
        left: TrackedAccess<*>,
        right: TrackedAccess<*>,
    ): MhpFinding =
        MhpFinding(
            ruleId = "POSSIBLE_DATA_RACE",
            severity = "warning",
            variable =
                VariableInfo(
                    accessPath = left.symbol.render(),
                    fqNames = left.symbol.fqNames(),
                    type = left.symbol
                        .classId(context.session)
                        ?.asSingleFqName()
                        ?.asString()
                        ?: "<unknown>",
                ),
            first = buildAccessInfo(left),
            second = buildAccessInfo(right),
        )

    private fun buildAccessInfo(access: TrackedAccess<*>): AccessInfo =
        AccessInfo(
            accessType = access.type,
            location = access.reportingLocation().extractLocation(),
            trace = access.trace.renderTrace(),
            scope = access.scope.render(),
            context = access.context.render(),
        )

    private fun AccessTrace.renderTrace(): List<TraceEntry> =
        path.map { step ->
            TraceEntry(
                action = step.message(),
                location = (step.binding?.location ?: step.execution.location)?.extractLocation(),
            )
        } + TraceEntry(action = "access:shared", location = location?.extractLocation())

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
