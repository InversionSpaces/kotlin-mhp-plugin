package org.jetbrains.kotlin.mhp.checker

import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirAnonymousFunctionChecker
import org.jetbrains.kotlin.fir.declarations.FirAnonymousFunction

class FirMhpAnonymousFunctionChecker(
    private val messageCollector: MessageCollector,
) : FirAnonymousFunctionChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirAnonymousFunction) {
        MhpAnalysisHelper.checkFunction(
            symbol = declaration.symbol,
            body = declaration.body,
            source = declaration.source,
            fqName = declaration.symbol.toString(),
            name = "anonymous",
            messageCollector = messageCollector,
        )
    }
}
