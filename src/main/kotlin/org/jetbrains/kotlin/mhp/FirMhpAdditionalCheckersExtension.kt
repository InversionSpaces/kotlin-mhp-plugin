package org.jetbrains.kotlin.mhp

import org.jetbrains.kotlin.mhp.checker.FirMhpFunctionChecker
import org.jetbrains.kotlin.mhp.report.MhpFindingsCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirSimpleFunctionChecker
import org.jetbrains.kotlin.fir.analysis.extensions.FirAdditionalCheckersExtension

class FirMhpAdditionalCheckersExtension(
    session: FirSession,
    messageCollector: MessageCollector,
    collector: MhpFindingsCollector?,
) : FirAdditionalCheckersExtension(session) {
    override val declarationCheckers = object : DeclarationCheckers() {
        override val simpleFunctionCheckers: Set<FirSimpleFunctionChecker>
            get() = setOf(FirMhpFunctionChecker(messageCollector, collector))
    }

    companion object {
        fun getFactory(messageCollector: MessageCollector, collector: MhpFindingsCollector?): Factory {
            return Factory { session ->
                FirMhpAdditionalCheckersExtension(session, messageCollector, collector)
            }
        }
    }
}
