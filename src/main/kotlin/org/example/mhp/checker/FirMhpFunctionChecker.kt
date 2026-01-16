package org.example.mhp.checker

import org.example.mhp.MhpDiagnostics
import org.example.mhp.services.mhpUsageTreeStorage
import org.example.mhp.visitor.UsageBuildingVisitor
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirSimpleFunctionChecker
import org.jetbrains.kotlin.fir.declarations.FirSimpleFunction
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.fir.types.isSomeFunctionType

class FirMhpFunctionChecker(
    private val messageCollector: MessageCollector,
) : FirSimpleFunctionChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirSimpleFunction) {
        val visitor = UsageBuildingVisitor(context, messageCollector)

        declaration.valueParameters.forEach {
            if (it.returnTypeRef.coneType.isSomeFunctionType(context.session)) {
                messageCollector.report(CompilerMessageSeverity.INFO, "param ${it.name}")
            }
        }

        val result = visitor.getUsageTree(declaration)

        messageCollector.report(
            CompilerMessageSeverity.INFO,
            "${declaration.symbol.callableId} result:\n${result?.render()}"
        )
    }
}
