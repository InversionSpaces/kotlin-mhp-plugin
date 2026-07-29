package org.jetbrains.kotlin.mhp

import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar
import org.jetbrains.kotlin.mhp.report.MhpFindingsCollector
import org.jetbrains.kotlin.mhp.services.MhpFindingsStorage
import org.jetbrains.kotlin.mhp.services.MhpFunctionInfoStorage
import org.jetbrains.kotlin.mhp.services.MhpStateStorage

class FirMhpExtensionRegistrar(
    private val messageCollector: MessageCollector,
    private val collector: MhpFindingsCollector,
) : FirExtensionRegistrar() {
    override fun ExtensionRegistrarContext.configurePlugin() {
        +::MhpFunctionInfoStorage
        +::MhpStateStorage
        +MhpFindingsStorage.getFactory(collector)
        +FirMhpAdditionalCheckersExtension.getFactory(messageCollector)
    }
}
