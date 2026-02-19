package org.jetbrains.kotlin.mhp.runners

import org.jetbrains.kotlin.mhp.handlers.AccessTreeDumpHandler
import org.jetbrains.kotlin.mhp.services.CoroutinesClasspathConfigurator
import org.jetbrains.kotlin.mhp.services.MhpExtensionRegistrarConfigurator
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.firHandlersStep
import org.jetbrains.kotlin.test.directives.configureFirParser
import org.jetbrains.kotlin.test.frontend.fir.FirFrontendFacade
import org.jetbrains.kotlin.test.frontend.fir.handlers.FirDiagnosticsHandler
import org.jetbrains.kotlin.test.model.DependencyKind
import org.jetbrains.kotlin.test.model.FrontendKinds
import org.jetbrains.kotlin.test.runners.AbstractKotlinCompilerTest
import org.jetbrains.kotlin.test.services.EnvironmentBasedStandardLibrariesPathProvider
import org.jetbrains.kotlin.test.services.KotlinStandardLibrariesPathProvider
import org.jetbrains.kotlin.test.services.configuration.CommonEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.configuration.JvmEnvironmentConfigurator

abstract class AbstractAccessTreeTest : AbstractKotlinCompilerTest() {
    override fun createKotlinStandardLibrariesPathProvider(): KotlinStandardLibrariesPathProvider {
        return EnvironmentBasedStandardLibrariesPathProvider
    }

    override fun configure(builder: TestConfigurationBuilder) {
        with(builder) {
            globalDefaults {
                frontend = FrontendKinds.FIR
                targetPlatform = JvmPlatforms.defaultJvmPlatform
                dependencyKind = DependencyKind.Source
            }

            useConfigurators(
                ::CommonEnvironmentConfigurator,
                ::JvmEnvironmentConfigurator,
            )

            facadeStep(::FirFrontendFacade)
            configureFirParser(FirParser.LightTree)

            useConfigurators(
                ::MhpExtensionRegistrarConfigurator,
                ::CoroutinesClasspathConfigurator,
            )

            firHandlersStep {
                useHandlers(
                    ::FirDiagnosticsHandler,
                    ::AccessTreeDumpHandler,
                )
            }
        }
    }
}
