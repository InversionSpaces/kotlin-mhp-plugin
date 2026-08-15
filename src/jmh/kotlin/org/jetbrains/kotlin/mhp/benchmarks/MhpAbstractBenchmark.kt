package org.jetbrains.kotlin.mhp.benchmarks

import kotlinx.coroutines.CoroutineScope
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.mhp.MhpCompilerPluginRegistrar
import org.openjdk.jmh.annotations.Level
import org.openjdk.jmh.annotations.Setup
import org.openjdk.jmh.annotations.TearDown
import java.io.File
import java.io.OutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

abstract class MhpAbstractBenchmark {
    private lateinit var temporaryDirectory: Path
    private lateinit var sourceFile: Path
    private lateinit var outputDirectory: Path
    private lateinit var compilerArguments: Array<String>
    private val compilerOutput = PrintStream(OutputStream.nullOutputStream())

    protected abstract fun getTempDirectoryPrefix(): String

    protected abstract fun getFileName(): String

    protected abstract fun buildText(): String

    @Setup(Level.Trial)
    fun setUp() {
        temporaryDirectory = Files.createTempDirectory(getTempDirectoryPrefix())
        sourceFile = temporaryDirectory.resolve(getFileName())
        outputDirectory = temporaryDirectory.resolve("classes")
        Files.writeString(sourceFile, buildText())
        compilerArguments = buildList {
            add("-classpath")
            add(
                listOf(classpathRootOf(Unit::class.java), classpathRootOf(CoroutineScope::class.java))
                    .joinToString(File.pathSeparator),
            )
            pluginClasspath().forEach { add("-Xplugin=$it") }
            add("-d")
            add(outputDirectory.toString())
            add(sourceFile.toString())
        }.toTypedArray()
    }

    @TearDown(Level.Trial)
    fun tearDown() {
        temporaryDirectory.toFile().deleteRecursively()
    }

    protected fun runCompilation() {
        val exitCode = K2JVMCompiler().exec(compilerOutput, *compilerArguments)
        check(exitCode == ExitCode.OK) { "Compilation failed with $exitCode" }
    }

    private fun classpathRootOf(clazz: Class<*>): String =
        File(
            clazz.protectionDomain.codeSource.location
                .toURI(),
        ).path

    private fun pluginClasspath(): List<String> {
        val pluginClassesRoot = classpathRootOf(MhpCompilerPluginRegistrar::class.java)
        val resource = requireNotNull(
            MhpCompilerPluginRegistrar::class.java.classLoader.getResource(
                "META-INF/services/org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar",
            ),
        )
        return when (resource.protocol) {
            "jar" -> listOf(pluginClassesRoot)
            "file" -> {
                val pluginResourcesRoot = findMetaInfParent(Path.of(resource.toURI()))
                    ?: error("META-INF not found in path: ${resource.toURI()}")
                listOf(pluginClassesRoot, pluginResourcesRoot.toString())
            }
            else -> error("Unsupported resource protocol: ${resource.protocol}")
        }
    }

    private fun findMetaInfParent(path: Path): Path? {
        for (component in path) {
            if (component.fileName?.toString() == "META-INF") {
                return component.parent
            }
        }
        return null
    }
}
