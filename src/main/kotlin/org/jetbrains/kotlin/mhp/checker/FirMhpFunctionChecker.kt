package org.jetbrains.kotlin.mhp.checker

import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirSimpleFunctionChecker
import org.jetbrains.kotlin.fir.declarations.FirSimpleFunction

class FirMhpFunctionChecker(
    private val messageCollector: MessageCollector,
) : FirSimpleFunctionChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirSimpleFunction) {
        MhpAnalysisHelper.checkFunction(
            symbol = declaration.symbol,
            body = declaration.body,
            source = declaration.source,
            fqName = declaration.symbol.callableId.toString(),
            name = declaration.symbol.callableId.callableName.asString(),
            messageCollector = messageCollector,
        )
    }
}
