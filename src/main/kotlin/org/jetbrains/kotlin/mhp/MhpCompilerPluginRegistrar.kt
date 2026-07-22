package org.jetbrains.kotlin.mhp

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.config.CommonConfigurationKeys
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrarAdapter
import org.jetbrains.kotlin.mhp.report.MhpFindingsCollector
import org.jetbrains.kotlin.mhp.report.MhpReportFlusher
import java.io.File

class MhpCompilerPluginRegistrar : CompilerPluginRegistrar() {
    override val pluginId: String
        get() = "org.jetbrains.kotlin-mhp-plugin"

    override val supportsK2: Boolean
        get() = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        val messageCollector =
            configuration.get(
                CommonConfigurationKeys.MESSAGE_COLLECTOR_KEY,
                MessageCollector.NONE,
            )

        val collector = MhpFindingsCollector()

        val reportFilePath = configuration.get(MhpConfigurationKeys.REPORT_FILE)
        if (reportFilePath != null) {
            IrGenerationExtension.registerExtension(
                MhpReportFlusher(collector, File(reportFilePath), messageCollector),
            )
        }

        FirExtensionRegistrarAdapter.registerExtension(
            FirMhpExtensionRegistrar(messageCollector, collector),
        )
    }
}
