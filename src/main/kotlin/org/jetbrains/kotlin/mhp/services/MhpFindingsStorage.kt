package org.jetbrains.kotlin.mhp.services

import org.jetbrains.kotlin.mhp.report.MhpFindingsCollector
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionSessionComponent

class MhpFindingsStorage(
    session: FirSession,
    val collector: MhpFindingsCollector,
) : FirExtensionSessionComponent(session) {

    companion object {
        fun getFactory(
            collector: MhpFindingsCollector,
        ): (FirSession) -> FirExtensionSessionComponent = { session ->
            MhpFindingsStorage(session, collector)
        }
    }
}

val FirSession.mhpFindingsCollector: MhpFindingsCollector
    get() = mhpFindingsStorage.collector

private val FirSession.mhpFindingsStorage: MhpFindingsStorage
    by FirSession.sessionComponentAccessor()
