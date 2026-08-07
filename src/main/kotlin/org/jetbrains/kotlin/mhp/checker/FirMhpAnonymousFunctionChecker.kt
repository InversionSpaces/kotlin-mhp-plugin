package org.jetbrains.kotlin.mhp.checker

import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirAnonymousFunctionChecker
import org.jetbrains.kotlin.fir.declarations.FirAnonymousFunction
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertyAccessorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol

class FirMhpAnonymousFunctionChecker(
    private val messageCollector: MessageCollector,
) : FirAnonymousFunctionChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirAnonymousFunction) {
        if (isNestedInAnalyzedDeclaration(context.containingDeclarations.lastOrNull())) return

        with(messageCollector) {
            MhpAnalysisHelper.checkFunction(
                symbol = declaration.symbol,
                body = declaration.body,
            )
        }
    }

    private fun isNestedInAnalyzedDeclaration(symbol: FirBasedSymbol<*>?): Boolean =
        when (symbol) {
            is FirPropertySymbol -> symbol.isLocal
            is FirFunctionSymbol<*>, is FirPropertyAccessorSymbol -> true
            else -> false
        }
}
