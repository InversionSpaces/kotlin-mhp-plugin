package org.example.mhp

import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirFunctionChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirSimpleFunctionChecker
import org.jetbrains.kotlin.fir.analysis.extensions.FirAdditionalCheckersExtension

class FirMhpAdditionalCheckersExtension(
    session: FirSession,
    messageCollector: MessageCollector,
) : FirAdditionalCheckersExtension(session) {
    override val declarationCheckers = object : DeclarationCheckers() {
        override val simpleFunctionCheckers: Set<FirSimpleFunctionChecker>
            get() = setOf(FirMhpFunctionChecker(messageCollector))
    }

    companion object {
        fun getFactory(messageCollector: MessageCollector): Factory {
            return Factory { session -> FirMhpAdditionalCheckersExtension(session, messageCollector) }
        }
    }
}