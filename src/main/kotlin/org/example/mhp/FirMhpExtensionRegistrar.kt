package org.example.mhp

import org.example.mhp.services.MhpAccessTreeStorage
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar

class FirMhpExtensionRegistrar(
    private val messageCollector: MessageCollector,
) : FirExtensionRegistrar() {
    override fun ExtensionRegistrarContext.configurePlugin() {
        +::MhpAccessTreeStorage
        +FirMhpAdditionalCheckersExtension.getFactory(messageCollector)
    }
}