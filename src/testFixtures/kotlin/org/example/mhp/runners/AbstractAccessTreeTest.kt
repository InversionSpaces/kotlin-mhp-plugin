package org.example.mhp.runners

import org.example.mhp.handlers.AccessTreeDumpHandler
import org.example.mhp.services.CoroutinesClasspathConfigurator
import org.example.mhp.services.MhpExtensionRegistrarConfigurator
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.firHandlersStep
import org.jetbrains.kotlin.test.configuration.baseFirDiagnosticTestConfiguration
import org.jetbrains.kotlin.test.directives.configureFirParser
import org.jetbrains.kotlin.test.runners.AbstractKotlinCompilerTest
import org.jetbrains.kotlin.test.services.EnvironmentBasedStandardLibrariesPathProvider
import org.jetbrains.kotlin.test.services.KotlinStandardLibrariesPathProvider

abstract class AbstractAccessTreeTest : AbstractKotlinCompilerTest() {
    override fun createKotlinStandardLibrariesPathProvider(): KotlinStandardLibrariesPathProvider {
        return EnvironmentBasedStandardLibrariesPathProvider
    }

    override fun configure(builder: TestConfigurationBuilder) {
        with(builder) {
            baseFirDiagnosticTestConfiguration()
            configureFirParser(FirParser.LightTree)

            useConfigurators(
                ::MhpExtensionRegistrarConfigurator,
                ::CoroutinesClasspathConfigurator,
            )

            firHandlersStep {
                useHandlers(::AccessTreeDumpHandler)
            }
        }
    }
}
