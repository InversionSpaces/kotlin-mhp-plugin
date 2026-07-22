package org.jetbrains.kotlin.mhp

import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirAnonymousFunctionChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirSimpleFunctionChecker
import org.jetbrains.kotlin.fir.analysis.extensions.FirAdditionalCheckersExtension
import org.jetbrains.kotlin.mhp.checker.FirMhpAnonymousFunctionChecker
import org.jetbrains.kotlin.mhp.checker.FirMhpFunctionChecker

class FirMhpAdditionalCheckersExtension(
    session: FirSession,
    messageCollector: MessageCollector,
) : FirAdditionalCheckersExtension(session) {
    override val declarationCheckers =
        object : DeclarationCheckers() {
            override val simpleFunctionCheckers: Set<FirSimpleFunctionChecker>
                get() = setOf(FirMhpFunctionChecker(messageCollector))
            override val anonymousFunctionCheckers: Set<FirAnonymousFunctionChecker>
                get() = setOf(FirMhpAnonymousFunctionChecker(messageCollector))
        }

    companion object {
        fun getFactory(messageCollector: MessageCollector): Factory =
            Factory { session ->
                FirMhpAdditionalCheckersExtension(session, messageCollector)
            }
    }
}
