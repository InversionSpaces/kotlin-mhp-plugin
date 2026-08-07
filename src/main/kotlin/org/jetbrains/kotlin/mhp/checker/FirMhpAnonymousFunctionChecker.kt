package org.jetbrains.kotlin.mhp.checker

import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirAnonymousFunctionChecker
import org.jetbrains.kotlin.fir.declarations.FirAnonymousFunction
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirAnonymousFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirAnonymousInitializerSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertyAccessorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

class FirMhpAnonymousFunctionChecker(
    private val messageCollector: MessageCollector,
) : FirAnonymousFunctionChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirAnonymousFunction) {
        if (hasInliningAncestor(context.containingDeclarations.lastOrNull())) return

        with(messageCollector) {
            MhpAnalysisHelper.checkFunction(
                symbol = declaration.symbol,
                body = declaration.body,
            )
        }
    }

    private fun hasInliningAncestor(symbol: FirBasedSymbol<*>?): Boolean =
        when (symbol) {
            is FirNamedFunctionSymbol, is FirConstructorSymbol, is FirPropertyAccessorSymbol -> true
            is FirAnonymousFunctionSymbol -> true
            is FirPropertySymbol -> symbol.isLocal
            is FirValueParameterSymbol -> false
            is FirAnonymousInitializerSymbol -> false
            else -> false
        }
}
