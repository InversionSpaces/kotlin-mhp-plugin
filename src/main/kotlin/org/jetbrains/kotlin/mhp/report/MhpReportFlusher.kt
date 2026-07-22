package org.jetbrains.kotlin.mhp.report

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import java.io.File

class MhpReportFlusher(
    private val collector: MhpFindingsCollector,
    private val reportFile: File,
    private val messageCollector: MessageCollector,
) : IrGenerationExtension {
    override fun generate(
        moduleFragment: IrModuleFragment,
        pluginContext: IrPluginContext,
    ) {
        try {
            val report = collector.buildReport()
            MhpReportWriter.writeReport(reportFile, report)
            messageCollector.report(
                CompilerMessageSeverity.INFO,
                "MHP report written to ${reportFile.absolutePath} " +
                    "(${report.summary.totalFindings} findings, " +
                    "${report.summary.functionsAnalyzed} functions analyzed)",
            )
        } catch (e: Exception) {
            messageCollector.report(
                CompilerMessageSeverity.WARNING,
                "Failed to write MHP report to ${reportFile.absolutePath}: ${e.message}",
            )
        }
    }
}
