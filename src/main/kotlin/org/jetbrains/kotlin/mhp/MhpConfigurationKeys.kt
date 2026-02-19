package org.jetbrains.kotlin.mhp

import org.jetbrains.kotlin.config.CompilerConfigurationKey

object MhpConfigurationKeys {
    val REPORT_FILE: CompilerConfigurationKey<String> =
        CompilerConfigurationKey.create("mhp.reportFile")
}
