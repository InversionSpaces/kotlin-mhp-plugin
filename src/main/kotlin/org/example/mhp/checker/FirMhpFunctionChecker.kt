package org.example.mhp.checker

import org.example.mhp.MhpDiagnostics.POSSIBLE_DATA_RACE
import org.example.mhp.analysis.mhpAnalyze
import org.example.mhp.models.CoroutineContext
import org.example.mhp.visitor.UsageBuildingVisitor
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
        val visitor = UsageBuildingVisitor(context, messageCollector)

        val body = declaration.body ?: return messageCollector.report(
            CompilerMessageSeverity.INFO,
            "Function ${declaration.symbol.callableId} has no body, skipping"
        )

        val tree = visitor.getAccessTree(declaration.symbol, body)

        messageCollector.report(
            CompilerMessageSeverity.INFO,
            "${declaration.symbol.callableId} access tree:\n${tree?.render()}"
        )

        val mhp = tree?.mhpAnalyze()

        messageCollector.report(
            CompilerMessageSeverity.INFO,
            "${declaration.symbol.callableId} MHP:\n${mhp?.render()}"
        )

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
