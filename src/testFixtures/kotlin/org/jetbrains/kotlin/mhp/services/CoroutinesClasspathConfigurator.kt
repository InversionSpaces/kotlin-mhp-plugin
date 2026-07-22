package org.jetbrains.kotlin.mhp.services

import org.jetbrains.kotlin.cli.jvm.config.addJvmClasspathRoots
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.EnvironmentConfigurator
import org.jetbrains.kotlin.test.services.TestServices
import java.io.File

class CoroutinesClasspathConfigurator(
    testServices: TestServices,
) : EnvironmentConfigurator(testServices) {
    override fun configureCompilerConfiguration(
        configuration: CompilerConfiguration,
        module: TestModule,
    ) {
        val coroutinesJar = findCoroutinesJar()
        configuration.addJvmClasspathRoots(listOf(coroutinesJar))
    }

    private fun findCoroutinesJar(): File {
        val classpath = System.getProperty("java.class.path")
        val coroutinesJar =
            classpath
                .split(File.pathSeparator)
                .map { File(it) }
                .find { it.name.startsWith("kotlinx-coroutines-core") && it.extension == "jar" }
                ?: error("kotlinx-coroutines-core not found on classpath. Make sure it's added as a test dependency.")

        return coroutinesJar
    }
}
