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
open class MhpWideSetBenchmark : MhpAbstractBenchmark() {
    @Param("10", "50", "100")
    private var launchCount: Int = 0

    @Benchmark
    fun compileAndAnalyze() {
        runCompilation()
    }

    override fun getTempDirectoryPrefix(): String = "mhp-wide-set-benchmark"

    override fun getFileName(): String = "WideSet.kt"

    override fun buildText(): String =
        buildString {
            appendLine("import kotlinx.coroutines.*")

            for (index in 1..launchCount) {
                val callee =
                    if (index == 1) {
                        "block()"
                    } else {
                        "layer${index - 1}(list, block)"
                    }
                appendLine(
                    "suspend fun CoroutineScope.layer$index(" +
                        "list: MutableList<String>, " +
                        "block: suspend CoroutineScope.() -> Unit" +
                        ") {",
                )
                appendLine("    $callee")
                appendLine("    launch { list.add(\"test\") }")
                appendLine("}")
                appendLine()
            }

            appendLine(
                "suspend fun test(" +
                    "list: MutableList<String>," +
                    ") {",
            )
            appendLine("    coroutineScope {")
            appendLine("        layer$launchCount(list) { launch { list.add(\"test\") } }")
            appendLine("    }")
            appendLine("}")
        }
}
