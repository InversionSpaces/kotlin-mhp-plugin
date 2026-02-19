package org.jetbrains.kotlin.mhp.checker

import org.jetbrains.kotlin.mhp.MhpDiagnostics.MHP_ANALYSIS_FAILED
import org.jetbrains.kotlin.mhp.MhpDiagnostics.POSSIBLE_DATA_RACE
import org.jetbrains.kotlin.mhp.analysis.mhpAnalyze
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.visitor.UsageBuildingVisitor
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirSimpleFunctionChecker
import org.jetbrains.kotlin.fir.declarations.FirSimpleFunction

class FirMhpFunctionChecker(
    private val messageCollector: MessageCollector,
) : FirSimpleFunctionChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirSimpleFunction) {
        try {
            checkImpl(declaration)
        } catch (e: Exception) {
            val source = declaration.source
            if (source != null) {
                reporter.reportOn(source, MHP_ANALYSIS_FAILED, e.message ?: "Unknown error")
            } else {
                messageCollector.report(
                    CompilerMessageSeverity.WARNING,
                    "MHP analysis failed for ${declaration.symbol.callableId}: ${e.message}",
                )
            }
        }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkImpl(declaration: FirSimpleFunction) {
        val visitor = UsageBuildingVisitor(context, messageCollector)

        val body = declaration.body ?: return messageCollector.report(
            CompilerMessageSeverity.LOGGING,
            "Function ${declaration.symbol.callableId} has no body, skipping"
        )

        val tree = visitor.getAccessTree(declaration.symbol, body)

        val mhp = tree?.mhpAnalyze()

        if (mhp == null) return

        val results = mhp.mhp.filter { (left, right) ->
            left.scope == right.scope &&
                left.symbol == right.symbol &&
                contextsCanRace(left.context, right.context)
        }

        results.forEach { (left, right) ->
            reporter.reportOn(
                left.reportingSource(),
                POSSIBLE_DATA_RACE,
                left.symbol.name,
                left.context.describe()
            )
            reporter.reportOn(
                right.reportingSource(),
                POSSIBLE_DATA_RACE,
                right.symbol.name,
                right.context.describe()
            )
        }
    }

    private fun contextsCanRace(
        left: CoroutineContext,
        right: CoroutineContext,
    ): Boolean = true // TODO
}
