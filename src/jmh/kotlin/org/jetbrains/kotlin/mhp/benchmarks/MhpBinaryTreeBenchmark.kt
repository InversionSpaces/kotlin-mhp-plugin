package org.jetbrains.kotlin.mhp.benchmarks

import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.BenchmarkMode
import org.openjdk.jmh.annotations.Measurement
import org.openjdk.jmh.annotations.Mode
import org.openjdk.jmh.annotations.OutputTimeUnit
import org.openjdk.jmh.annotations.Param
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.State
import org.openjdk.jmh.annotations.Warmup
import java.util.concurrent.TimeUnit

@BenchmarkMode(Mode.AverageTime)
@Measurement(iterations = 5, time = 3, timeUnit = TimeUnit.SECONDS)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@State(Scope.Benchmark)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
open class MhpBinaryTreeBenchmark : MhpAbstractBenchmark() {
    @Param("2", "5", "10", "15", "20")
    private var treeDepth: Int = 0

    @Benchmark
    fun compileAndAnalyze() {
        runCompilation()
    }

    override fun getTempDirectoryPrefix(): String = "mhp-binary-tree-benchmark"

    override fun getFileName(): String = "BinaryTree.kt"

    override fun buildText(): String =
        buildString {
            appendLine("import kotlinx.coroutines.*")

            for (index in 1..treeDepth) {
                appendLine(
                    "suspend fun CoroutineScope.tree$index(" +
                        "list: MutableList<String>, " +
                        "block: (MutableList<String>) -> Unit" +
                        ") {",
                )
                if (index > 1) appendLine("    tree${index - 1}(list, null!!)")
                appendLine("    block(list)")
                if (index > 1) appendLine("    tree${index - 1}(list, null!!)")
                appendLine("}")
                appendLine()
            }

            appendLine(
                "suspend fun test(" +
                    "list: MutableList<String>," +
                    ") {",
            )
            appendLine("    coroutineScope {")
            appendLine("        tree$treeDepth(list, null!!)")
            appendLine("    }")
            appendLine("}")
        }
}
