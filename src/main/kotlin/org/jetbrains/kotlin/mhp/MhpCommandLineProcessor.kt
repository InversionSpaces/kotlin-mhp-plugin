package org.jetbrains.kotlin.mhp

import org.jetbrains.kotlin.compiler.plugin.AbstractCliOption
import org.jetbrains.kotlin.compiler.plugin.CliOption
import org.jetbrains.kotlin.compiler.plugin.CommandLineProcessor
import org.jetbrains.kotlin.config.CompilerConfiguration

class MhpCommandLineProcessor : CommandLineProcessor {
    override val pluginId: String = "org.jetbrains.kotlin-mhp-plugin"

    override val pluginOptions: Collection<AbstractCliOption> =
        listOf(
            CliOption(
                optionName = "reportFile",
                valueDescription = "<path>",
                description = "Path to write the JSON diagnostic report file",
                required = false,
            ),
        )

    override fun processOption(
        option: AbstractCliOption,
        value: String,
        configuration: CompilerConfiguration,
    ) {
        when (option.optionName) {
            "reportFile" -> configuration.put(MhpConfigurationKeys.REPORT_FILE, value)
            else -> error("Unknown option: ${option.optionName}")
        }
    }
}
