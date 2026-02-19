package org.jetbrains.kotlin.mhp.runners

import org.jetbrains.kotlin.mhp.services.CoroutinesClasspathConfigurator
import org.jetbrains.kotlin.mhp.services.MhpExtensionRegistrarConfigurator
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives
import org.jetbrains.kotlin.test.runners.AbstractFirDiagnosticTestBase
import org.jetbrains.kotlin.test.services.EnvironmentBasedStandardLibrariesPathProvider
import org.jetbrains.kotlin.test.services.KotlinStandardLibrariesPathProvider

abstract class AbstractMhpDiagnosticTest : AbstractFirDiagnosticTestBase(FirParser.LightTree) {
    override fun createKotlinStandardLibrariesPathProvider(): KotlinStandardLibrariesPathProvider {
        return EnvironmentBasedStandardLibrariesPathProvider
    }

    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        with(builder) {
            defaultDirectives {
                +JvmEnvironmentConfigurationDirectives.FULL_JDK
            }
            useConfigurators(
                ::MhpExtensionRegistrarConfigurator,
                ::CoroutinesClasspathConfigurator,
            )
        }
    }
}
