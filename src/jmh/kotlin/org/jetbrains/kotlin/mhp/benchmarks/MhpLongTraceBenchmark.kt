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
open class MhpLongTraceBenchmark : MhpAbstractBenchmark() {
    @Param("10", "50", "100")
    private var traceDepth: Int = 0

    @Benchmark
    fun compileAndAnalyze() {
        runCompilation()
    }

    override fun getTempDirectoryPrefix(): String = "mhp-long-trace-benchmark"

    override fun getFileName(): String = "LongTrace.kt"

    override fun buildText(): String =
        buildString {
            appendLine("import kotlinx.coroutines.*")
            appendLine()
            appendLine("interface Executor {")
            appendLine("    fun execute(f: () -> Unit)")
            appendLine("}")

            for (index in 1..traceDepth) {
                val callee =
                    if (index == 1) {
                        "block()"
                    } else {
                        "layer${index - 1}(list, executor, opaque, block)"
                    }
                appendLine(
                    "fun layer$index(" +
                        "list: MutableList<String>, " +
                        "executor: Executor," +
                        "opaque: () -> Unit," +
                        "block: () -> Unit" +
                        ") {",
                )
                appendLine("    list.add(\"test\")")
                appendLine("    opaque()")
                appendLine("    executor.execute(opaque)")
                appendLine("    $callee")
                appendLine("}")
                appendLine()
            }

            appendLine(
                "suspend fun test(" +
                    "list: MutableList<String>," +
                    "executor: Executor," +
                    "opaque: () -> Unit" +
                    ") {",
            )
            appendLine("    layer$traceDepth(list, executor, opaque) { list.add(\"test\") }")
            appendLine("}")
        }
}
